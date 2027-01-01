package io.github.seenings.address.admindivision;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.seenings.common.model.AdminDivisionNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 民政部国家地名信息库直连客户端：
 * 1) 直连 XzqhVersionPublish.html 解析当前发布的 tableName（兜底 getVersionList / 配置锁表）；
 * 2) 调用 POST xzqh/getCodeList（type=2 直属子级）逐级抓取省/地/县三层；
 * 3) 内置失败熔断冷却与短超时，源站异常时快速失败，保障用户侧只消费 Redis 缓存（池老师出品）。
 *
 * @author 池老师
 * @since 2027-01-01
 */
@Slf4j
@Component
public class McaAdminDivisionClient {

    /**
     * 页码上限保护：防止单父级异常翻页导致死循环
     */
    private static final int MAX_PAGES = 50;

    /**
     * 发布页表名匹配：let tableName = 'Xzqh20251231'
     */
    private static final Pattern TABLE_NAME_PATTERN = Pattern.compile("tableName\\s*=\\s*['\"](Xzqh\\d{8})['\"]");

    /**
     * 行政区划配置
     */
    private final AdminDivisionProperties properties;

    /**
     * 显式构造函数：避免 Lombok 将原始类型字段纳入构造参数（池老师出品）
     */
    public McaAdminDivisionClient(AdminDivisionProperties properties) {
        this.properties = properties;
    }

    /**
     * Jackson 2 解析器：项目内自建，与容器 Jackson 3 隔离
     */
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 使用 HttpURLConnection 直连：实测官方前置节点会拒绝 java.net.http.HttpClient 的 POST（502/超时），
     * 而传统 HttpURLConnection 可稳定获得 200（池老师出品）
     */

    /**
     * 上次直连失败的纪元毫秒；冷却期内不再外联
     */
    private volatile long lastFailureMillis = 0L;

    /**
     * 直连当前发布的全国省/地/县三层代码（不含乡级；乡级由省级增量流程另行合并）
     *
     * @return 发布表名与归一化后的全部节点
     * @throws IOException 接口不可用或返回非 200 时抛出，调用方保留旧缓存
     */
    public McaSnapshot fetchLatestNationalLevels() throws IOException, InterruptedException {
        // 先解析发布页上的最新表名
        String tableName = fetchPublishedTableName();
        return new McaSnapshot(tableName, fetchNationalLevels(tableName));
    }

    /**
     * 从发布页解析当前发布表名；解析失败时依次兜底版本列表接口与运维锁表配置
     */
    public String fetchPublishedTableName() throws IOException, InterruptedException {
        // 运维手工锁定表名时优先使用，避免自动跟踪到未确认的新版本
        if (properties.getSourceTable() != null && !properties.getSourceTable().isBlank()) {
            return properties.getSourceTable().strip();
        }
        // 熔断冷却：防止源站异常时被用户请求反复击穿
        if (isCoolingDown()) {
            throw new IOException("民政部站点处于失败冷却期，暂不直连");
        }
        try {
            // 直连版本发布页读取 tableName 常量（官方页面每年 1 月更新该值）
            String page = browserRequest(properties.getPublishPageUrl(), null);
            if (page != null) {
                Matcher matcher = TABLE_NAME_PATTERN.matcher(page);
                if (matcher.find()) {
                    recordSuccess();
                    return matcher.group(1);
                }
                log.warn("行政区划发布页未找到 tableName 常量，尝试版本列表接口");
            }
            // 兜底：版本列表接口取第一条
            String versionJson = browserRequest(properties.getVersionListUrl(), "placeCode=&title=");
            if (versionJson != null) {
                JsonNode root = objectMapper.readTree(versionJson);
                JsonNode data = root.path("data");
                if (data.isArray() && !data.isEmpty() && data.get(0).hasNonNull("tableName")) {
                    recordSuccess();
                    return data.get(0).path("tableName").asText();
                }
            }
            throw new IOException("无法从民政部发布页识别当前版本表名");
        } catch (IOException error) {
            recordFailure();
            throw error;
        }
    }

    /**
     * 抓取指定表名的全国省/地/县三层代码：省级 1 次 + 每省 type=3 子树 1 次，共约 35 次请求，
     * 相比逐级 370+ 次请求显著缩短耗时并降低触发源站限流的概率（池老师出品）
     */
    public List<AdminDivisionNode> fetchNationalLevels(String tableName) throws IOException, InterruptedException {
        // 结果容器：按代码去重保持首次出现顺序（父级必先于子级写入）
        Map<String, AdminDivisionNode> collected = new LinkedHashMap<>();
        // 第一层：省级列表（parentCode 为空）
        List<AdminDivisionNode> provinces = fetchChildren(tableName, null);
        provinces.forEach(node -> collected.putIfAbsent(node.code(), node));
        // 已收录父码的补零形式，用于校验子树父子引用完整性
        java.util.Set<String> knownParents = new java.util.HashSet<>();
        collected.keySet().forEach(code -> knownParents.add(AdminDivisionCodeUtil.toPaddedParent(code)));
        // 按省抓取全子树（type=3 返回该省下所有地/县，按层级顺序）
        for (AdminDivisionNode province : provinces) {
            // 限速，避免触发源站风控
            sleepInterval();
            for (AdminDivisionNode node : fetchSubtree(tableName, province.code(), knownParents)) {
                if (collected.putIfAbsent(node.code(), node) == null) {
                    // 新节点可作为后续子节点的父级
                    knownParents.add(AdminDivisionCodeUtil.toPaddedParent(node.code()));
                }
            }
        }
        return List.copyOf(collected.values());
    }

    /**
     * 按省抓取全子树并校验父子引用；单省失败最多重试 2 次
     */
    private List<AdminDivisionNode> fetchSubtree(String tableName, String provinceCode, java.util.Set<String> knownParents)
            throws IOException, InterruptedException {
        IOException lastError = null;
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                Map<String, AdminDivisionNode> nodes = new LinkedHashMap<>();
                for (int pageNum = 1; pageNum <= MAX_PAGES; pageNum++) {
                    JsonNode data = fetchPage(tableName, provinceCode, pageNum, "3");
                    if (data == null || !data.isArray() || data.isEmpty()) {
                        break;
                    }
                    for (JsonNode item : data) {
                        AdminDivisionNode node = normalizeSubtreeItem(item, knownParents);
                        if (node != null) {
                            nodes.putIfAbsent(node.code(), node);
                        }
                    }
                    if (data.size() < properties.getPageSize()) {
                        break;
                    }
                }
                return List.copyOf(nodes.values());
            } catch (IOException error) {
                // 记录单省失败，重试一次；仍失败则整体失败保留旧缓存
                lastError = error;
                log.warn("行政区划省份子树抓取失败，第 {} 次尝试：province={}", attempt, provinceCode);
            }
        }
        throw lastError == null ? new IOException("省份子树抓取失败：" + provinceCode) : lastError;
    }

    /**
     * 子树节点归一化：父码必须已在前序结果中，防止接口混入孤立节点
     */
    private AdminDivisionNode normalizeSubtreeItem(JsonNode item, java.util.Set<String> knownParents) {
        Integer level = item.path("level").asInt(0);
        String normalized = AdminDivisionCodeUtil.normalize(item.path("code").asText(), level);
        if (normalized == null || level < 2 || level > 3) {
            return null;
        }
        String itemParent = item.path("parentCode").asText("");
        String name = item.path("name").asText();
        if (name.isBlank() || !knownParents.contains(itemParent)) {
            return null;
        }
        // 由 12 位补零父码还原父级归一化 6 位代码（省/地/县均为 6 位）
        String parentCode = itemParent.length() >= 6 ? itemParent.substring(0, 6) : itemParent;
        if (!AdminDivisionCodeUtil.isValidSixDigitCode(parentCode)) {
            return null;
        }
        return new AdminDivisionNode(normalized, name, level, parentCode);
    }

    /**
     * 查询某父级下的直属子级（parentCode 为空表示省级根节点）
     */
    public List<AdminDivisionNode> fetchChildren(String tableName, String parentCode) throws IOException, InterruptedException {
        // 容器内代码去重，接口偶发把父级节点混入结果
        Map<String, AdminDivisionNode> children = new LinkedHashMap<>();
        // 翻页循环直到取完或超过保护上限
        for (int pageNum = 1; pageNum <= MAX_PAGES; pageNum++) {
            JsonNode data = fetchPage(tableName, parentCode, pageNum, "2");
            if (data == null || !data.isArray() || data.isEmpty()) {
                break;
            }
            for (JsonNode item : data) {
                // 只保留真正属于该父级的节点
                AdminDivisionNode node = normalizeItem(item, parentCode);
                if (node != null) {
                    children.putIfAbsent(node.code(), node);
                }
            }
            // 少于一页说明已取完
            if (data.size() < properties.getPageSize()) {
                break;
            }
        }
        return List.copyOf(children.values());
    }

    /**
     * 当前是否处于失败冷却期
     */
    public boolean isCoolingDown() {
        // 未配置冷却时按 5 分钟保护源站
        long cooldown = Math.max(0L, properties.getFailureCooldownSeconds()) * 1000L;
        return cooldown > 0 && System.currentTimeMillis() - lastFailureMillis < cooldown;
    }

    private void recordFailure() {
        lastFailureMillis = System.currentTimeMillis();
    }

    private void recordSuccess() {
        lastFailureMillis = 0L;
    }

    /**
     * 构造带官方页面校验头的请求；form 为 null 时发 GET，响应非 200 返回 null
     */
    private String browserRequest(String url, String form) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(Math.max(3, properties.getTimeoutSeconds()) * 1000);
        connection.setInstanceFollowRedirects(true);
        // 官方页面校验 Referer 与 XHR 头，缺失返回 403
        connection.setRequestProperty("User-Agent", "Mozilla/5.0");
        connection.setRequestProperty("Referer", properties.getPublishPageUrl());
        connection.setRequestProperty("X-Requested-With", "XMLHttpRequest");
        if (form == null) {
            connection.setRequestMethod("GET");
        } else {
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
            try (var output = connection.getOutputStream()) {
                output.write(form.getBytes(StandardCharsets.UTF_8));
            }
        }
        int status = connection.getResponseCode();
        if (status != 200) {
            connection.disconnect();
            return null;
        }
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder body = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                body.append(line);
            }
            return body.toString();
        } finally {
            connection.disconnect();
        }
    }

    /**
     * 调用一页接口并解析 data 数组
     */
    private JsonNode fetchPage(String tableName, String parentCode, int pageNum, String type) throws IOException, InterruptedException {
        // 表单参数：type=2 直属子级 / type=3 全子树；parentCode 补零到 12 位
        String form = "tableName=" + URLEncoder.encode(tableName, StandardCharsets.UTF_8)
                + "&type=" + type
                + "&parentCode=" + URLEncoder.encode(AdminDivisionCodeUtil.toPaddedParent(parentCode), StandardCharsets.UTF_8)
                + "&placeCode=&title="
                + "&pageNum=" + pageNum
                + "&pageSize=" + properties.getPageSize();
        // 短重试：最多 2 次，失败立即进入冷却，避免放大源站压力
        for (int attempt = 1; attempt <= 2; attempt++) {
            String body = browserRequest(properties.getSourceUrl(), form);
            if (body != null) {
                JsonNode root = objectMapper.readTree(body);
                if (root.path("status").asInt() == 200) {
                    recordSuccess();
                    return root.path("data");
                }
                // 业务非 200 视为失败重试
                log.warn("行政区划接口业务失败：status={}", root.path("status").asInt());
            } else {
                log.warn("行政区划接口非 200 响应，第 {} 次尝试", attempt);
            }
            if (attempt < 2) {
                Thread.sleep(500L);
            }
        }
        recordFailure();
        throw new IOException("民政部行政区划接口连续失败：" + tableName);
    }

    /**
     * 单条记录归一化：按 level 校验父子关系后转为法定码节点
     */
    private AdminDivisionNode normalizeItem(JsonNode item, String parentCode) {
        // 层级与官方代码
        Integer level = item.path("level").asInt(0);
        String normalized = AdminDivisionCodeUtil.normalize(item.path("code").asText(), level);
        if (normalized == null) {
            return null;
        }
        // 父子一致性：请求省级时收 level=1；否则父码必须等于请求父级
        String itemParent = item.path("parentCode").asText("");
        String expectedParent = AdminDivisionCodeUtil.toPaddedParent(parentCode);
        boolean parentMatched = parentCode == null
                ? level == 1 && ("000000000000".equals(itemParent) || itemParent.isBlank())
                : expectedParent.equals(itemParent);
        return parentMatched ? new AdminDivisionNode(normalized, item.path("name").asText(),
                level, parentCode == null ? null : parentCode) : null;
    }

    /**
     * 限速等待
     */
    private void sleepInterval() {
        try {
            Thread.sleep(properties.getRequestIntervalMillis());
        } catch (InterruptedException error) {
            // 恢复中断标记
            Thread.currentThread().interrupt();
            throw new IllegalStateException("行政区划抓取被中断", error);
        }
    }

    /**
     * 一次直连抓取结果：发布表名 + 节点快照
     */
    public record McaSnapshot(String tableName, List<AdminDivisionNode> nodes) {}
}
