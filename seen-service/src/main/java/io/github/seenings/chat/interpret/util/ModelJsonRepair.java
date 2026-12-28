package io.github.seenings.chat.interpret.util;

import java.util.ArrayDeque;
import java.util.Deque;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 小模型输出 JSON 的容错清洗工具。
 * 针对 qwen3.5 等小模型常见的缺逗号、裸值未加引号、非法转义与输出截断做轻量修复，
 * 修复后仍不是合法 JSON 时返回 null，交由上层重试。
 *
 * @author 池老师
 */
public final class ModelJsonRepair {

    /**
     * 工具类不允许实例化。
     */
    private ModelJsonRepair() {
    }

    /**
     * 容错解析模型输出：先严格解析，失败后清洗再解析。
     *
     * @param content    模型原始文本
     * @param objectMapper JSON 工具
     * @return JSON 对象树；无法解析时返回 null
     */
    public static JsonNode parseLenient(String content, ObjectMapper objectMapper) {
        // 先尝试直接解析（覆盖围栏与前后说明文字）
        JsonNode direct = tryParse(content, objectMapper);
        // 直接解析成功且是对象时立即返回
        if (direct != null && direct.isObject()) {
            return direct;
        }
        // 清洗常见畸形后再次尝试解析
        String repaired = sanitize(content);
        // 清洗结果为空时直接返回 null
        if (repaired == null) {
            return null;
        }
        // 返回清洗后的 JSON 树（非对象同样视为失败）
        JsonNode parsed = tryParse(repaired, objectMapper);
        return parsed != null && parsed.isObject() ? parsed : null;
    }

    /**
     * 去掉 Markdown 围栏与前后说明文字后尝试严格解析。
     *
     * @param content     模型原始文本
     * @param objectMapper JSON 工具
     * @return JSON 节点；解析失败返回 null
     */
    private static JsonNode tryParse(String content, ObjectMapper objectMapper) {
        // 空内容直接返回 null
        if (content == null || content.isBlank()) {
            return null;
        }
        // 去掉 ```json ... ``` 围栏
        String cleaned = stripFence(content);
        // 截取第一个 { 到最后一个 } 之间的内容
        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');
        if (start >= 0 && end > start) {
            cleaned = cleaned.substring(start, end + 1);
        }
        try {
            // 严格解析
            return objectMapper.readTree(cleaned);
        } catch (Exception e) {
            // 解析失败由调用方降级处理，不向外抛
            return null;
        }
    }

    /**
     * 清洗模型输出中的常见 JSON 语法错误，并对截断结构做闭合补齐。
     *
     * @param content 模型原始文本
     * @return 清洗后的 JSON 文本；没有可修复内容时返回 null
     */
    public static String sanitize(String content) {
        // 空内容无法修复
        if (content == null || content.isBlank()) {
            return null;
        }
        // 去掉围栏并定位第一个对象起始位置
        String text = stripFence(content);
        int start = text.indexOf('{');
        if (start < 0) {
            return null;
        }
        // 输出缓冲区与嵌套括号栈
        StringBuilder out = new StringBuilder();
        Deque<Character> stack = new ArrayDeque<>();
        // 字符串状态、裸值状态与转义状态
        boolean inString = false;
        boolean bareValue = false;
        boolean closedTop = false;
        // 逐字符扫描并规范化
        for (int i = start; i < text.length(); i++) {
            char ch = text.charAt(i);
            // 顶层对象已完整闭合，忽略尾部多余内容
            if (closedTop) {
                break;
            }
            // 裸值模式：读到分隔符或换行结束，并补上双引号
            if (bareValue) {
                if (ch == '\'' && isStringEndingApostrophe(text, i + 1)) {
                    // 单引号包裹的裸值结束，for 循环自增会跳过结尾单引号
                    out.append('"');
                    bareValue = false;
                    continue;
                }
                if (ch == ',' || ch == '}' || ch == ']' || ch == '\n' || ch == '\r') {
                    // 结束裸值字符串
                    out.append('"');
                    bareValue = false;
                    // 回退当前分隔符交给主循环处理
                    i--;
                    continue;
                }
                // 裸值内容原样写入
                out.append(ch);
                continue;
            }
            // 字符串模式：处理非法转义与结束引号
            if (inString) {
                if (ch == '\\' && i + 1 < text.length()) {
                    // 读取转义后的下一个字符
                    char next = text.charAt(i + 1);
                    // 模型把结束引号误写成 \' 时，按结束引号处理并补逗号
                    if (next == '\'' && isStringEndingApostrophe(text, i + 2)) {
                        out.append('"');
                        inString = false;
                        int nextPos = nextNonBlank(text, i + 2);
                        // 后续若紧跟下一个键名，补上缺失逗号
                        if (nextPos >= 0 && text.charAt(nextPos) == '"') {
                            out.append(',');
                        }
                        // 跳过被误转义的单引号
                        i++;
                        continue;
                    }
                    // 仅保留合法 JSON 转义，非法转义（如 \'）去掉反斜杠
                    if (isJsonEscape(next)) {
                        out.append(ch).append(next);
                    } else {
                        out.append(next);
                    }
                    // 跳过已处理的下一个字符
                    i++;
                    continue;
                }
                if (ch == '"') {
                    // 字符串结束
                    out.append(ch);
                    inString = false;
                    // 查看后续非空白字符：若跨越空白（含换行）直接出现下一个键名，说明缺少逗号
                    int nextPos = nextNonBlank(text, i + 1);
                    // 确实紧接引号键名时补上逗号，正常已有逗号的情况不会命中
                    if (nextPos >= 0 && text.charAt(nextPos) == '"') {
                        out.append(',');
                    }
                    continue;
                }
                // 普通字符串内容原样写入
                out.append(ch);
                continue;
            }
            // 字符串外：处理对象/数组嵌套
            if (ch == '{' || ch == '[') {
                // 入栈对应的闭合符号
                stack.push(ch == '{' ? '}' : ']');
                out.append(ch);
                continue;
            }
            if (ch == '}' || ch == ']') {
                // 栈为空说明是尾部多余闭合符号，直接截断
                if (stack.isEmpty()) {
                    break;
                }
                // 闭合符号与栈顶匹配才出栈
                if (stack.peek() == ch) {
                    stack.pop();
                    out.append(ch);
                    // 顶层对象闭合，记录完成并停止扫描
                    if (stack.isEmpty()) {
                        closedTop = true;
                    }
                }
                continue;
            }
            if (ch == '"') {
                // 字符串开始
                inString = true;
                out.append(ch);
                continue;
            }
            if (ch == ':') {
                // 先写入冒号本身
                out.append(ch);
                // 冒号后若不是合法 JSON 值起始字符，则是裸值（如 《论语·学而》第一则）
                int nextPos = nextNonBlank(text, i + 1);
                // 判断下一个字符是否需要补引号包裹
                if (nextPos >= 0 && needsBareValueQuote(text.charAt(nextPos))) {
                    // 若裸值以单引号开头，直接跳过该单引号；否则跳过冒号与裸值之间的空白
                    i = text.charAt(nextPos) == '\'' ? nextPos : nextPos - 1;
                    // 开启裸值模式并补上起始双引号
                    bareValue = true;
                    out.append('"');
                }
                continue;
            }
            // 逗号、空白与其他结构字符原样写入
            out.append(ch);
        }
        // 字符串未闭合时补上结束引号
        if (inString) {
            out.append('"');
        }
        // 裸值未结束时补上结束引号
        if (bareValue) {
            out.append('"');
        }
        // 截断的嵌套结构按栈逆序补齐闭合符号
        while (!stack.isEmpty()) {
            // 补上缺失的闭合括号
            out.append(stack.pop());
        }
        // 返回清洗后的文本
        return out.toString();
    }

    /**
     * 判断转义字符是否属于 JSON 合法转义集。
     *
     * @param ch 反斜杠后的字符
     * @return true 表示合法转义
     */
    private static boolean isJsonEscape(char ch) {
        // 标准 JSON 转义集合
        return ch == '"' || ch == '\\' || ch == '/' || ch == 'b' || ch == 'f'
                || ch == 'n' || ch == 'r' || ch == 't' || ch == 'u';
    }

    /**
     * 判断冒号后的起始字符是否属于未加引号的裸值。
     *
     * @param ch 冒号后的首个非空白字符
     * @return true 表示 needs 补双引号
     */
    private static boolean needsBareValueQuote(char ch) {
        // 对象、数组、双引号、数字与布尔/null 均为合法值起始
        return ch != '"' && ch != '{' && ch != '[' && ch != '-'
                && !Character.isDigit(ch) && ch != 't' && ch != 'f' && ch != 'n';
    }

    /**
     * 查找下一个非空白字符下标。
     *
     * @param text  原文
     * @param start 起始下标
     * @return 非空白字符下标；找不到返回 -1
     */
    private static int nextNonBlank(String text, int start) {
        // 从起始位置向后跳过空白
        for (int i = start; i < text.length(); i++) {
            // 找到非空白字符立即返回
            if (!Character.isWhitespace(text.charAt(i))) {
                return i;
            }
        }
        // 全为空白
        return -1;
    }

    /**
     * 判断单引号或反斜杠单引号是否位于字符串末尾（后面紧跟分隔符）。
     *
     * @param text 原文
     * @param pos  单引号之后的下标
     * @return true 表示这是被误用为结束引号的单引号
     */
    private static boolean isStringEndingApostrophe(String text, int pos) {
        // 查找后续首个非空白字符
        int nextPos = nextNonBlank(text, pos);
        // 后面是逗号、闭合括号或已到文本末尾，按结束引号处理
        return nextPos < 0 || text.charAt(nextPos) == ',' || text.charAt(nextPos) == '}'
                || text.charAt(nextPos) == ']';
    }

    /**
     * 去掉 Markdown 代码块围栏。
     *
     * @param content 模型原始文本
     * @return 去围栏后的文本
     */
    private static String stripFence(String content) {
        // 去掉首尾空白
        String cleaned = content.trim();
        // 以 ``` 开头时去掉围栏行与结尾围栏
        if (cleaned.startsWith("```")) {
            cleaned = cleaned.replaceFirst("^```[a-zA-Z]*\\s*", "").replaceFirst("```\\s*$", "").trim();
        }
        return cleaned;
    }
}
