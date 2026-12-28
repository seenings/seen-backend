package io.github.seenings.chat.interpret.service.impl;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.seenings.chat.interpret.client.ArkAiClient;
import io.github.seenings.chat.interpret.config.ArkAiProperties;
import io.github.seenings.chat.interpret.model.ChatInterpretItem;
import io.github.seenings.chat.interpret.model.ChatInterpretRequest;
import io.github.seenings.chat.interpret.model.ChatInterpretResult;
import io.github.seenings.chat.interpret.model.DialogueLine;
import io.github.seenings.chat.interpret.service.ChatInterpretService;
import io.github.seenings.chat.interpret.util.ModelJsonRepair;
import lombok.extern.slf4j.Slf4j;

/**
 * 聊天对话古文解读服务实现。
 * 只把最近的有限条文字对话交给大模型，要求其引用真实古文并标明篇段出处。
 *
 * @author 池老师
 */
@Slf4j
@Service
public class ChatInterpretServiceImpl implements ChatInterpretService {

    /**
     * 最多解读的最近对话条数。
     */
    static final int MAX_RECENT_LINES = 12;

    /**
     * 单条对话最大保留字数。
     */
    static final int MAX_CONTENT_LENGTH = 300;

    /**
     * 所有对话合计最大字数，从最近往前保留。
     */
    static final int MAX_TOTAL_LENGTH = 2400;

    /**
     * 古文原句最大保留字数。
     */
    private static final int MAX_QUOTE_LENGTH = 120;

    /**
     * 释义类字段最大保留字数。
     */
    private static final int MAX_FIELD_LENGTH = 400;

    /**
     * 系统提示词：约束模型必须引真实古文、标明篇段出处、输出严格 JSON。
     */
    static final String SYSTEM_PROMPT = """
            你是一位贯通经史子集、兼通人情心理的古典解读老师。用户会给出两个人最近的聊天文字（「我」与「对方」，按时间从早到晚），请你用古文（引用真实存在的古代典籍原句）来解读这段对话背后的真实含义、情绪与潜台词，帮助另一方真正听懂说话人的意思。

            铁律（必须全部遵守）：
            1. 只解读给出的最近对话，不得虚构对话中没有的内容，也不要揣测更早的聊天记录。
            2. 引用的古文必须真实存在，一字不改地照录原句（一般不超过 40 字），宁缺毋滥；严禁编造原文、篇名、章节或出处。
            3. 每一条引用都必须标明来处，精确到「哪一篇、哪一段（章/则）」，固定格式为《书名·篇名》第X章（或第X段、第X则），章节序号用中文数字。示例：《论语·学而》第一则、《孟子·公孙丑上》第二章、《庄子·齐物论》第一段、《诗经·卫风·淇奥》第一章、《礼记·大学》第一章、《左传·襄公二十五年》第一段、《世说新语·言语》第七则。如果无法确定具体段落，请改换成你能确定出处的其他名句，严禁编造章节序号。
            4. 解读必须落到具体对话：指明是哪一方说的哪句话（或哪种行为），先解释这句话的表面意思，再揭示其背后的情绪、期待、试探、退让或言外之意，让对方理解说话人真正想表达什么。
            5. 不站队、不挑拨、不指责，只做中肯、有分寸的解读。
            6. 只输出严格 JSON，禁止输出 Markdown 代码块围栏、注释或任何 JSON 之外的文字，结构如下：
            {"overall":"……","items":[{"speaker":"我 或 对方","dialogue":"对应的最近对话原句（照抄，不超过40字）","quote":"古文原句","source":"《书名·篇名》第一章/段/则","translation":"古文的白话翻译（不超过60字）","interpretation":"这句古文如何照见该对话的潜台词与背后含义（不超过120字）"}]}
            7. items 给 2 至 4 条，按对话时间从早到晚排列，且必须至少有一条对应当前对话的最后一条（最新一条）；其余条目优先覆盖最近的对话，不得只挑较早的句子。overall 用 80 至 150 字概括最近对话的整体氛围与双方真实意思。
            8. 若最近对话过少或几乎没有可解读的文字内容，直接返回 {"overall":"最近对话较少，暂无法解读。","items":[]}，不要硬凑。
            """;

    /**
     * 英文系统提示词：对话为英文时，改引英文古典文学原句，并精确到幕/场、章、节、段。
     */
    static final String EN_SYSTEM_PROMPT = """
            You are a classical interpreter steeped in the English canon and in human psychology. The user gives you the most recent messages of a two-person chat ("我" = me, "对方" = the other person, in chronological order). Using genuine quotations from classical English literature, interpret the true meaning, emotions and subtext behind these messages so that the other party can truly understand what the speaker means.

            Hard rules (all must be obeyed):
            1. Interpret only the given recent messages. Never invent content that is not in them, and never guess at earlier chat history.
            2. Every quotation must really exist and be copied verbatim in its original English wording (usually no more than 40 words); quality over quantity. Never fabricate text, title, act, scene, chapter or verse.
            3. Every quotation must state its exact source, down to the work AND the passage: for plays use the form "Hamlet, Act 3, Scene 1"; for the Bible use "Proverbs 3:5" or "1 Corinthians 13:4"; for essays or novels use "Essays: Of Friendship, paragraph 3" or "Pride and Prejudice, Chapter 6". If you cannot pin down the exact passage, choose another well-known quotation whose source you are certain of; never make up act, scene, chapter or verse numbers.
            4. Tie each interpretation to a specific line: name who said what (or what they did), first explain the surface meaning, then reveal the underlying emotion, expectation, testing, concession or subtext, so the other party understands what the speaker really means.
            5. Be even-handed: do not take sides, provoke, or blame. Keep the reading fair and measured.
            6. Output strict JSON only, with no Markdown code fence, comments or any text outside the JSON. All values must be in English, except "speaker" which must be exactly 我 or 对方:
            {"overall":"...","items":[{"speaker":"我 or 对方","dialogue":"the original chat line (copied, within 30 words)","quote":"the classical English quotation","source":"work plus exact act/scene, chapter, verse or paragraph","translation":"the quotation rendered in plain modern English (within 40 words)","interpretation":"how this quotation illuminates the subtext of that chat line (within 70 words)"}]}
            7. Give 2 to 4 items in chronological order, and you MUST include at least one item for the last (newest) message of the conversation; for the remaining items prefer the most recent messages and do not pick only older lines. overall should be 50 to 90 words summarising the mood and what both sides really mean.
            8. If the recent chat has too little text to interpret, return exactly {"overall":"Too little recent dialogue to interpret.","items":[]}. Do not force an answer.
            """;

    /**
     * 大模型客户端。
     */
    private final ArkAiClient arkAiClient;

    /**
     * 方舟配置（用于读取模型展示名）。
     */
    private final ArkAiProperties properties;

    /**
     * JSON 工具（自行创建，避免与 Spring Boot 4 自动配置的 Jackson 3 ObjectMapper 冲突）。
     */
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 构造解读服务。
     *
     * @param arkAiClient 大模型客户端
     * @param properties  方舟配置
     */
    public ChatInterpretServiceImpl(ArkAiClient arkAiClient, ArkAiProperties properties) {
        // 注入依赖
        this.arkAiClient = arkAiClient;
        this.properties = properties;
    }

    @Override
    public ChatInterpretResult interpret(ChatInterpretRequest request) {
        // 先筛选出最近的有效文字对话（数量与字数都做上限保护）
        List<DialogueLine> recentLines = selectRecentLines(request);
        // 判断对话语种：无中文字符且有拉丁字母时按英文解读
        boolean english = isEnglishDialogue(recentLines);
        // 构造用户提示词：仅包含这批最近对话，中英文各用对应措辞
        String userPrompt = buildUserPrompt(recentLines, english);
        // 当前对话的最后一条（最新一条）消息：必须确保被逐条解读覆盖
        DialogueLine latestLine = recentLines.get(recentLines.size() - 1);
        // 选择对应语种的系统提示词
        String systemPrompt = english ? EN_SYSTEM_PROMPT : SYSTEM_PROMPT;
        // 调用大模型，得到原始文本回复；英文对话改用英文古典提示词
        String content = arkAiClient.chat(systemPrompt, userPrompt);
        // 把模型回复解析成 JSON：先容错清洗，仍失败则用精简提示词自动重试一次
        JsonNode root = parseInterpretation(content, systemPrompt, userPrompt, english);
        // 整体解读
        String overall = truncate(text(root, "overall"), MAX_FIELD_LENGTH);
        // 逐条古文解读
        List<ChatInterpretItem> items = parseItems(root);
        // 模型可能只挑了较早的句子：items 非空却没有覆盖最新一条时，带上明确要求重新生成一次
        if (!items.isEmpty() && !coversLatestLine(items, latestLine)) {
            // 记录缺失最新消息，便于观察模型输出质量
            // 在原始提示词基础上追加强调最新消息的纠正说明
            String correctedPrompt = buildLatestLineReminder(userPrompt, latestLine, english);
            try {
                // 重新请求模型生成完整 JSON
                JsonNode retryRoot = parseModelJson(arkAiClient.chat(systemPrompt, correctedPrompt));
                // 重试结果解析成功才替换原结果，失败则保留第一次结果
                if (retryRoot != null && retryRoot.isObject()) {
                    // 更新整体解读
                    root = retryRoot;
                    // 更新整体解读文本
                    overall = truncate(text(root, "overall"), MAX_FIELD_LENGTH);
                    // 更新逐条解读
                    items = parseItems(root);
                }
            } catch (RuntimeException e) {
                // 重试调用或解析失败时降级使用第一次结果，不影响用户查看
                log.warn("对话解读补齐最新消息重试失败：{}", e.getMessage());
            }
        }
        // 整体解读与逐条解读都为空，视为模型没有给出有效结果
        if (overall.isEmpty() && items.isEmpty()) {
            throw new IllegalStateException("未获取到有效的解读内容，请稍后重试");
        }
        // 返回结果：附带模型展示名与实际参与解读的条数
        return new ChatInterpretResult(properties.getName(), overall, List.copyOf(items), recentLines.size());
    }

    /**
     * 把模型 JSON 中的 items 解析为逐条解读列表，丢弃缺少古文原句或出处的条目。
     *
     * @param root 模型返回的 JSON 树
     * @return 逐条解读列表
     */
    private List<ChatInterpretItem> parseItems(JsonNode root) {
        // 结果列表
        List<ChatInterpretItem> items = new ArrayList<>();
        // 遍历 items 数组
        for (JsonNode itemNode : root.path("items")) {
            // 跳过非对象节点
            if (!itemNode.isObject()) {
                continue;
            }
            // 读取六个字段并做长度保护
            ChatInterpretItem item = new ChatInterpretItem(
                    truncate(text(itemNode, "speaker"), 10),
                    truncate(text(itemNode, "dialogue"), MAX_FIELD_LENGTH),
                    truncate(text(itemNode, "quote"), MAX_QUOTE_LENGTH),
                    truncate(text(itemNode, "source"), 80),
                    truncate(text(itemNode, "translation"), MAX_FIELD_LENGTH),
                    truncate(text(itemNode, "interpretation"), MAX_FIELD_LENGTH)
            );
            // 古文原句与出处缺一不可，缺失的条目直接丢弃，避免展示编造内容
            if (!item.quote().isEmpty() && !item.source().isEmpty()) {
                items.add(item);
            }
        }
        // 返回有效条目
        return items;
    }

    /**
     * 判断逐条解读是否覆盖最新一条对话。
     *
     * @param items      逐条解读
     * @param latestLine 最新一条对话
     * @return true 表示至少有一条解读对应该最新对话
     */
    static boolean coversLatestLine(List<ChatInterpretItem> items, DialogueLine latestLine) {
        // 最新对话归一化文本（忽略空白、标点与大小写差异）
        String latest = normalizeForMatch(latestLine.content());
        // 空内容视为无需覆盖
        if (latest.isEmpty()) {
            return true;
        }
        // 取最新内容前 12 个字符作为截断匹配前缀，兼容模型只照抄前半句的情况
        String prefix = latest.substring(0, Math.min(12, latest.length()));
        // 任意一条解读覆盖最新对话即通过
        return items.stream().map(item -> normalizeForMatch(item.dialogue()))
                // 模型可能照抄全句或截断，双向包含或命中前缀均视为覆盖
                .anyMatch(dialogue -> !dialogue.isEmpty()
                        && (dialogue.contains(latest) || latest.contains(dialogue) || dialogue.contains(prefix)));
    }

    /**
     * 归一化用于匹配的文本：去掉空白、标点与大小写差异。
     *
     * @param text 原文
     * @return 归一化文本
     */
    private static String normalizeForMatch(String text) {
        // 空值返回空串
        if (text == null) {
            return "";
        }
        // 小写化并移除所有非字母数字、非汉字的字符
        return text.toLowerCase().replaceAll("[\\s\\p{Punct}，。！？、；：“”‘’（）【】《》…～·]", "");
    }

    /**
     * 在用户提示词后追加「必须解读最新一条对话」的纠正说明。
     *
     * @param userPrompt 原始用户提示词
     * @param latestLine 最新一条对话
     * @param english    是否英文对话
     * @return 追加纠正说明后的提示词
     */
    String buildLatestLineReminder(String userPrompt, DialogueLine latestLine, boolean english) {
        // 英文对话附加英文纠正说明
        if (english) {
            return userPrompt + "\nYour previous JSON had no item covering the last (newest) message: ["
                    + latestLine.speaker() + "] " + latestLine.content()
                    + ". Output the complete strict JSON again and make sure at least one item interprets "
                    + "this last message; keep the items in chronological order.";
        }
        // 中文对话附加中文纠正说明
        return userPrompt + "\n上一次输出的 JSON 中 items 没有覆盖最后一条（最新一条）消息：["
                + latestLine.speaker() + "] " + latestLine.content()
                + "。请重新输出完整严格 JSON，确保 items 中至少有一条对该最新消息的解读，并按时间从早到晚排列。";
    }

    /**
     * 筛选最近的文字对话：去空、限长、只保留最近 {@link #MAX_RECENT_LINES} 条且总长不超过上限。
     *
     * @param request 前端传入的对话
     * @return 规范化后的最近对话（从早到晚）
     */
    List<DialogueLine> selectRecentLines(ChatInterpretRequest request) {
        // 请求为空视为没有可解读内容
        if (request == null || request.lines() == null) {
            throw new IllegalArgumentException("最近没有可解读的文字对话");
        }
        // 过滤空对象与空白内容，并统一空白、截断超长单条
        List<DialogueLine> cleaned = request.lines().stream()
                .filter(Objects::nonNull)
                .filter(line -> StringUtils.hasText(line.content()))
                .map(line -> new DialogueLine(normalizeSpeaker(line.speaker()),
                        truncate(line.content().trim(), MAX_CONTENT_LENGTH)))
                .collect(Collectors.toList());
        // 一条有效文字都没有时直接报错
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("最近没有可解读的文字对话");
        }
        // 只截取最后 MAX_RECENT_LINES 条，确保解读范围仅限最近对话
        List<DialogueLine> recent = cleaned.size() > MAX_RECENT_LINES
                ? cleaned.subList(cleaned.size() - MAX_RECENT_LINES, cleaned.size())
                : cleaned;
        // 从最近一条往前累加字数，超过总长上限即停止（有状态累计，保留循环写法更直观）
        Deque<DialogueLine> kept = new ArrayDeque<>();
        int totalLength = 0;
        for (int i = recent.size() - 1; i >= 0; i--) {
            // 当前条目的内容长度
            DialogueLine line = recent.get(i);
            int length = line.content().length();
            // 至少保留最近一条；其余条目超过总长则丢弃
            if (!kept.isEmpty() && totalLength + length > MAX_TOTAL_LENGTH) {
                break;
            }
            // 头插保持从早到晚顺序
            kept.addFirst(line);
            totalLength += length;
        }
        // 转成普通列表返回
        return new ArrayList<>(kept);
    }

    /**
     * 判断最近对话是否为英文对话：不含中日韩字符、且含有拉丁字母时视为英文。
     *
     * @param lines 最近对话
     * @return true 表示按英文古典名句解读
     */
    static boolean isEnglishDialogue(List<DialogueLine> lines) {
        // 把所有对话内容拼成一段，统一统计字符类型
        String all = lines.stream()
                .map(DialogueLine::content)
                .collect(Collectors.joining(" "));
        // 统计中日韩字符数量（汉字、假名、谚文）
        long cjkCount = all.codePoints()
                .filter(codePoint -> (codePoint >= 0x4E00 && codePoint <= 0x9FFF)
                        || (codePoint >= 0x3400 && codePoint <= 0x4DBF)
                        || (codePoint >= 0x3040 && codePoint <= 0x30FF)
                        || (codePoint >= 0xAC00 && codePoint <= 0xD7AF))
                .count();
        // 统计拉丁字母数量
        long latinCount = all.codePoints()
                .filter(codePoint -> (codePoint >= 'A' && codePoint <= 'Z') || (codePoint >= 'a' && codePoint <= 'z'))
                .count();
        // 只有完全不含中日韩字符且确有拉丁字母时，才走英文解读
        return cjkCount == 0 && latinCount > 0;
    }

    /**
     * 构造用户提示词。
     *
     * @param lines   最近对话
     * @param english 是否英文解读
     * @return 用户提示词
     */
    String buildUserPrompt(List<DialogueLine> lines, boolean english) {
        // 拼接带序号的对话清单
        StringBuilder builder = new StringBuilder();
        // 按语种选择提示措辞
        if (english) {
            // 英文对话：全英文提示
            builder.append("Here are the most recent text messages of a two-person chat (chronological order, ")
                    .append(lines.size())
                    .append(" messages in total, recent messages only):\n");
        } else {
            // 中文对话：中文提示
            builder.append("以下是最近的双人聊天文字记录（按时间从早到晚，共 ")
                    .append(lines.size())
                    .append(" 条，仅为最近的对话）：\n");
        }
        for (int i = 0; i < lines.size(); i++) {
            // 逐条写入「序号. [发言人] 内容」
            DialogueLine line = lines.get(i);
            builder.append(i + 1).append(". [").append(line.speaker()).append("] ")
                    .append(line.content());
            // 最后一条为最新消息：显式标注，要求模型必须为它给出逐条解读
            if (i == lines.size() - 1) {
                builder.append(english ? " (latest message; must be covered by an item)" : "（最新一条，必须给出解读）");
            }
            // 每条对话换行
            builder.append("\n");
        }
        // 明确要求只解读这批最近对话，并指定引用的典籍语种
        if (english) {
            builder.append("Interpret only the recent messages above, quoting classical English literature "
                    + "as instructed and stating each source down to act/scene, chapter, verse or paragraph. "
                    + "Output strict JSON only.");
        } else {
            builder.append("请只针对以上最近对话，按系统要求引用古文解读其背后含义，并输出严格 JSON。");
        }
        return builder.toString();
    }

    /**
     * 解析模型输出：先容错清洗，失败时以精简 JSON 约束重试一次。
     *
     * @param content      首次模型回复
     * @param systemPrompt 系统提示词
     * @param userPrompt   用户提示词
     * @param english      是否英文对话
     * @return 解析后的 JSON 树
     */
    private JsonNode parseInterpretation(String content, String systemPrompt, String userPrompt, boolean english) {
        try {
            // 优先容错解析首次回复
            return parseModelJson(content);
        } catch (IllegalStateException e) {
            // 记录首次解析失败，尝试让模型重新输出精简 JSON
            log.warn("首次解读 JSON 解析失败，尝试精简重试：{}", e.getMessage());
        }
        // 追加精简约束重新请求大模型
        String retryContent = arkAiClient.chat(systemPrompt, buildCompactRetryPrompt(userPrompt, english));
        // 对重试结果同样做容错解析
        return parseModelJson(retryContent);
    }

    /**
     * 构造精简 JSON 重试提示词：限制篇幅并要求标准双引号。
     *
     * @param userPrompt 原始用户提示词
     * @param english    是否英文对话
     * @return 追加精简约束后的提示词
     */
    String buildCompactRetryPrompt(String userPrompt, boolean english) {
        // 英文对话附加英文约束
        if (english) {
            return userPrompt + "\nYour previous output was not valid strict JSON. Output strict JSON only "
                    + "(no Markdown fence): overall within 80 words and 2 items with short fields, "
                    + "using ASCII double quotes for every key and string, no single quotes as delimiters.";
        }
        // 中文对话附加中文约束
        return userPrompt + "\n上一次输出不是合法的严格 JSON。请重新输出纯 JSON（禁止 Markdown 围栏），"
                + "overall 不超过 80 字，items 给 2 条且每个字段不超过 40 字，"
                + "所有键和字符串必须用英文双引号，禁止使用单引号作定界符。";
    }

    /**
     * 解析模型输出的 JSON，兼容 Markdown 围栏、小模型常见畸形与输出截断。
     *
     * @param content 模型原始文本
     * @return JSON 树
     */
    JsonNode parseModelJson(String content) {
        // 先尝试严格解析与容错清洗
        JsonNode root = ModelJsonRepair.parseLenient(content, objectMapper);
        // 解析成功直接返回
        if (root != null) {
            return root;
        }
        // 记录截断后的原文便于排查，不向用户暴露模型原始输出
        log.warn("解析对话解读 JSON 失败，原始内容：{}", truncate(content, 300));
        // 无法修复时交由上层精简重试
        throw new IllegalStateException("解读结果解析失败，请稍后重试");
    }

    /**
     * 规范发言人取值：只允许「我」或「对方」。
     *
     * @param speaker 原始发言人
     * @return 规范后的发言人
     */
    private static String normalizeSpeaker(String speaker) {
        // 空值按「对方」处理
        String value = speaker == null ? "" : speaker.trim();
        // self、我 统一成「我」
        if ("self".equalsIgnoreCase(value) || "我".equals(value)) {
            return "我";
        }
        // 其余一律视为「对方」
        return "对方";
    }

    /**
     * 读取 JSON 节点中的文本字段并去掉首尾空白。
     *
     * @param node  JSON 节点
     * @param field 字段名
     * @return 文本值，缺失时为「」
     */
    private static String text(JsonNode node, String field) {
        // 使用 path 避免字段缺失时抛异常
        JsonNode value = node.path(field);
        // 仅接受文本/数字，其他类型返回空串
        return value.isTextual() || value.isNumber() ? value.asText().trim() : "";
    }

    /**
     * 截断文本到指定长度。
     *
     * @param text      原文
     * @param maxLength 最大长度
     * @return 截断后的文本
     */
    private static String truncate(String text, int maxLength) {
        // 空值返回空串
        if (text == null) {
            return "";
        }
        // 未超长直接返回，超长则截断
        return text.length() <= maxLength ? text : text.substring(0, maxLength);
    }
}
