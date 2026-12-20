package io.github.seenings.chat.interpret.service.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import org.springframework.web.client.RestClient;
import org.testng.Assert;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.seenings.chat.interpret.client.ArkAiClient;
import io.github.seenings.chat.interpret.config.ArkAiProperties;
import io.github.seenings.chat.interpret.model.ChatInterpretItem;
import io.github.seenings.chat.interpret.model.ChatInterpretRequest;
import io.github.seenings.chat.interpret.model.ChatInterpretResult;
import io.github.seenings.chat.interpret.model.DialogueLine;

/**
 * 对话古文解读服务单元测试：校验最近对话筛选、提示词拼装与模型输出解析。
 *
 * @author 池老师
 */
public class ChatInterpretServiceImplTest {

    /**
     * 捕获到的用户提示词。
     */
    private final AtomicReference<String> capturedUserPrompt = new AtomicReference<>();

    /**
     * 捕获到的系统提示词。
     */
    private final AtomicReference<String> capturedSystemPrompt = new AtomicReference<>();

    /**
     * 模拟模型连续多次调用时依次返回的回复队列，为空时统一返回固定回复。
     */
    private final AtomicReference<List<String>> replyQueue = new AtomicReference<>();

    /**
     * 记录大模型被调用的总次数。
     */
    private final java.util.concurrent.atomic.AtomicInteger callCount =
            new java.util.concurrent.atomic.AtomicInteger();

    /**
     * 每个用例前重置桩状态，避免用例间调用次数与提示词互相干扰。
     */
    @BeforeMethod
    public void resetStubState() {
        // 清空调用次数
        callCount.set(0);
        // 清空预设回复队列
        replyQueue.set(null);
        // 清空捕获的用户提示词
        capturedUserPrompt.set(null);
        // 清空捕获的系统提示词
        capturedSystemPrompt.set(null);
    }

    /**
     * 构造一个用固定回复替换大模型调用的服务。
     *
     * @param reply 模拟的模型回复
     * @return 解读服务
     */
    private ChatInterpretServiceImpl newService(String reply) {
        // 准备配置
        ArkAiProperties properties = new ArkAiProperties();
        properties.setName("火山方舟 · DeepSeek-V4-Pro");
        // 用匿名子类覆盖 chat 方法，避免真实网络请求
        ArkAiClient stubClient = new ArkAiClient(RestClient.builder().build(), properties, new ObjectMapper()) {
            @Override
            public String chat(String systemPrompt, String userPrompt) {
                // 记录提示词与调用次数
                capturedSystemPrompt.set(systemPrompt);
                capturedUserPrompt.set(userPrompt);
                // 累计调用次数
                int index = callCount.getAndIncrement();
                // 配置了队列时按调用顺序返回对应回复，超出队列则返回最后一条
                List<String> queue = replyQueue.get();
                // 队列存在且非空时优先使用队列回复
                if (queue != null && !queue.isEmpty()) {
                    // 取当前序号的回复，超出后重复最后一条
                    return queue.get(Math.min(index, queue.size() - 1));
                }
                // 未配置队列时返回固定回复
                return reply;
            }
        };
        // 返回被测服务
        return new ChatInterpretServiceImpl(stubClient, properties);
    }

    /**
     * 构造按序号编号的对话列表，便于断言最近条数。
     *
     * @param count 条数
     * @return 对话列表
     */
    private List<DialogueLine> numberedLines(int count) {
        // 生成 MESSAGE-01 ... MESSAGE-NN 的文本，避免子串误判
        return IntStream.rangeClosed(1, count)
                .mapToObj(i -> new DialogueLine(i % 2 == 0 ? "对方" : "我",
                        "MESSAGE-" + (i < 10 ? "0" + i : String.valueOf(i))))
                .toList();
    }

    @Test
    public void interpretShouldParseFencedJson() {
        // 模拟模型把 JSON 包在 markdown 代码块里返回
        String reply = "```json\n{\"overall\":\"双方都在试探对方的在意。\",\"items\":[{\"speaker\":\"我\","
                + "\"dialogue\":\"在忙吗\",\"quote\":\"言念君子，温其如玉。\","
                + "\"source\":\"《诗经·秦风·小戎》第一章\",\"translation\":\"想念君子温和如玉。\","
                + "\"interpretation\":\"表面问候，实为试探对方是否愿意回应。\"}]}\n```";
        ChatInterpretServiceImpl service = newService(reply);
        // 两条对话
        ChatInterpretResult result = service.interpret(new ChatInterpretRequest(List.of(
                new DialogueLine("我", "在忙吗"),
                new DialogueLine("对方", "还好，怎么了")
        )));
        // 校验返回字段
        Assert.assertEquals(result.modelName(), "火山方舟 · DeepSeek-V4-Pro");
        Assert.assertEquals(result.overall(), "双方都在试探对方的在意。");
        Assert.assertEquals(result.interpretedCount(), 2);
        Assert.assertEquals(result.items().size(), 1);
        ChatInterpretItem item = result.items().get(0);
        Assert.assertEquals(item.dialogue(), "在忙吗");
        Assert.assertEquals(item.quote(), "言念君子，温其如玉。");
        Assert.assertEquals(item.source(), "《诗经·秦风·小戎》第一章");
        // 系统提示词要求标明篇段出处
        Assert.assertTrue(capturedSystemPrompt.get().contains("哪一篇、哪一段"));
        // 用户提示词包含两条对话
        Assert.assertTrue(capturedUserPrompt.get().contains("1. [我] 在忙吗"));
        Assert.assertTrue(capturedUserPrompt.get().contains("2. [对方] 还好，怎么了"));
    }

    @Test
    public void interpretShouldOnlyKeepRecentTwelveLines() {
        // 准备 20 条对话，模型返回空解读
        ChatInterpretServiceImpl service = newService("{\"overall\":\"最近对话较少，暂无法解读。\",\"items\":[]}");
        ChatInterpretResult result = service.interpret(new ChatInterpretRequest(numberedLines(20)));
        // 只保留最后 12 条（09 到 20）
        Assert.assertEquals(result.interpretedCount(), 12);
        String prompt = capturedUserPrompt.get();
        Assert.assertTrue(prompt.contains("MESSAGE-20"));
        Assert.assertTrue(prompt.contains("MESSAGE-09"));
        Assert.assertFalse(prompt.contains("MESSAGE-08"));
        Assert.assertFalse(prompt.contains("MESSAGE-01"));
        // 提示词中 [我]/[对方] 行数应为 12
        long lineCount = prompt.lines().filter(line -> line.contains("[我]") || line.contains("[对方]")).count();
        Assert.assertEquals(lineCount, 12L);
    }

    @Test
    public void interpretShouldTrimTotalLengthFromOldest() {
        // 每条 300 字，12 条合计 3600 字，超过上限 2400，应只保留最近的 8 条
        String longText = "字".repeat(300);
        List<DialogueLine> lines = IntStream.rangeClosed(1, 12)
                .mapToObj(i -> new DialogueLine("我", "L" + i + "-" + longText))
                .toList();
        ChatInterpretServiceImpl service = newService("{\"overall\":\"整体解读\",\"items\":[]}");
        ChatInterpretResult result = service.interpret(new ChatInterpretRequest(lines));
        // 结果按实际保留条数返回
        Assert.assertEquals(result.interpretedCount(), 8);
        Assert.assertTrue(capturedUserPrompt.get().contains("L12-"));
        Assert.assertTrue(capturedUserPrompt.get().contains("L5-"));
        Assert.assertFalse(capturedUserPrompt.get().contains("L4-"));
    }

    @Test
    public void interpretShouldRejectEmptyLines() {
        // 全是空白内容的消息应被过滤
        ChatInterpretServiceImpl service = newService("{}");
        List<DialogueLine> lines = List.of(new DialogueLine("我", "   "), new DialogueLine("对方", ""));
        IllegalArgumentException exception = Assert.expectThrows(IllegalArgumentException.class,
                () -> service.interpret(new ChatInterpretRequest(lines)));
        Assert.assertTrue(exception.getMessage().contains("最近没有可解读的文字对话"));
    }

    @Test
    public void interpretShouldRejectNullRequest() {
        // 请求为 null 时同样应拒绝
        ChatInterpretServiceImpl service = newService("{}");
        Assert.expectThrows(IllegalArgumentException.class, () -> service.interpret(null));
    }

    @Test
    public void interpretShouldNormalizeSpeaker() {
        // self 归为「我」，其余归为「对方」
        ChatInterpretServiceImpl service = newService("{\"overall\":\"整体解读\",\"items\":[]}");
        service.interpret(new ChatInterpretRequest(List.of(
                new DialogueLine("self", "你好"),
                new DialogueLine(null, "嗯"),
                new DialogueLine("小明", "在吗")
        )));
        // 检查提示词里的发言人标记
        String prompt = capturedUserPrompt.get();
        Assert.assertTrue(prompt.contains("1. [我] 你好"));
        Assert.assertTrue(prompt.contains("2. [对方] 嗯"));
        Assert.assertTrue(prompt.contains("3. [对方] 在吗"));
    }

    @Test
    public void interpretShouldDropItemsMissingQuoteOrSource() {
        // 两条 item：一条缺出处、一条缺原文，都应被丢弃
        String reply = "{\"overall\":\"整体解读\",\"items\":["
                + "{\"speaker\":\"我\",\"dialogue\":\"在吗\",\"quote\":\"有朋自远方来\",\"source\":\"\",\"translation\":\"\",\"interpretation\":\"\"},"
                + "{\"speaker\":\"对方\",\"dialogue\":\"在\",\"quote\":\"\",\"source\":\"《论语·学而》第一则\",\"translation\":\"\",\"interpretation\":\"\"}"
                + "]}";
        ChatInterpretServiceImpl service = newService(reply);
        ChatInterpretResult result = service.interpret(new ChatInterpretRequest(List.of(new DialogueLine("我", "在吗"))));
        // 没有有效条目
        Assert.assertTrue(result.items().isEmpty());
        Assert.assertEquals(result.overall(), "整体解读");
    }

    @Test
    public void interpretShouldFailWhenModelJsonInvalid() {
        // 模型返回无法解析的文本
        ChatInterpretServiceImpl service = newService("这不是 JSON");
        IllegalStateException exception = Assert.expectThrows(IllegalStateException.class,
                () -> service.interpret(new ChatInterpretRequest(List.of(new DialogueLine("我", "在吗")))));
        Assert.assertTrue(exception.getMessage().contains("解读结果解析失败"));
    }

    @Test
    public void interpretShouldFailWhenResultEmpty() {
        // 模型返回空对象，没有任何可展示内容
        ChatInterpretServiceImpl service = newService("{}");
        IllegalStateException exception = Assert.expectThrows(IllegalStateException.class,
                () -> service.interpret(new ChatInterpretRequest(List.of(new DialogueLine("我", "在吗")))));
        Assert.assertTrue(exception.getMessage().contains("未获取到有效的解读内容"));
    }

    @Test
    public void interpretShouldUseEnglishClassicsForEnglishDialogue() {
        // 模拟英文对话返回的英文解读 JSON
        String reply = "{\"overall\":\"The exchange is gentle but guarded.\",\"items\":[{\"speaker\":\"我\","
                + "\"dialogue\":\"Are you free this weekend?\",\"quote\":\"If music be the food of love, play on.\","
                + "\"source\":\"Twelfth Night, Act 1, Scene 1\",\"translation\":\"If music feeds love, keep playing.\","
                + "\"interpretation\":\"A simple scheduling question that is really an invitation.\"}]}";
        ChatInterpretServiceImpl service = newService(reply);
        // 纯英文对话
        ChatInterpretResult result = service.interpret(new ChatInterpretRequest(List.of(
                new DialogueLine("我", "Are you free this weekend?"),
                new DialogueLine("对方", "I'll have to see how things go.")
        )));
        // 英文原句与出处原样保留
        Assert.assertEquals(result.items().size(), 1);
        Assert.assertEquals(result.items().get(0).source(), "Twelfth Night, Act 1, Scene 1");
        // 系统提示词切换为英文古典文学版本，并要求精确到幕/场、章、节、段
        String systemPrompt = capturedSystemPrompt.get();
        Assert.assertEquals(systemPrompt, ChatInterpretServiceImpl.EN_SYSTEM_PROMPT);
        Assert.assertTrue(systemPrompt.contains("classical English literature"));
        Assert.assertTrue(systemPrompt.contains("Hamlet, Act 3, Scene 1"));
        Assert.assertFalse(systemPrompt.contains("诗经"));
        // 用户提示词为英文措辞，仍以 [我]/[对方] 标注发言人
        String userPrompt = capturedUserPrompt.get();
        Assert.assertTrue(userPrompt.startsWith("Here are the most recent text messages of a two-person chat"));
        Assert.assertTrue(userPrompt.contains("1. [我] Are you free this weekend?"));
        Assert.assertTrue(userPrompt.contains("2. [对方] I'll have to see how things go."));
    }

    @Test
    public void interpretShouldKeepChineseClassicsWhenDialogueHasChinese() {
        // 中英混排仍按中文古文解读
        ChatInterpretServiceImpl service = newService("{\"overall\":\"整体解读\",\"items\":[]}");
        service.interpret(new ChatInterpretRequest(List.of(
                new DialogueLine("我", "周末有空吗 ok"),
                new DialogueLine("对方", "到时候再看")
        )));
        // 使用中文系统提示词
        Assert.assertEquals(capturedSystemPrompt.get(), ChatInterpretServiceImpl.SYSTEM_PROMPT);
        Assert.assertTrue(capturedUserPrompt.get().startsWith("以下是最近的双人聊天文字记录"));
    }

    @Test
    public void isEnglishDialogueShouldOnlyAcceptPureLatinText() {
        // 纯英文：判为英文
        Assert.assertTrue(ChatInterpretServiceImpl.isEnglishDialogue(List.of(
                new DialogueLine("我", "See you tomorrow"),
                new DialogueLine("对方", "Sure, good night")
        )));
        // 含中文：判为中文
        Assert.assertFalse(ChatInterpretServiceImpl.isEnglishDialogue(List.of(
                new DialogueLine("我", "明天见 see you")
        )));
        // 只有数字与符号：不算英文
        Assert.assertFalse(ChatInterpretServiceImpl.isEnglishDialogue(List.of(
                new DialogueLine("我", "123 !!! 456")
        )));
        // 纯表情：不算英文
        Assert.assertFalse(ChatInterpretServiceImpl.isEnglishDialogue(List.of(
                new DialogueLine("我", "😀😀")
        )));
    }

    @Test
    public void interpretShouldExtractJsonFromSurroundingText() {
        // 模型在 JSON 前后附带说明文字
        String reply = "好的，以下是解读：{\"overall\":\"整体解读\",\"items\":[]} 希望有帮助";
        ChatInterpretServiceImpl service = newService(reply);
        ChatInterpretResult result = service.interpret(new ChatInterpretRequest(new ArrayList<>(List.of(
                new DialogueLine("我", "在吗")))));
        // 仍能正确提取 JSON
        Assert.assertEquals(result.overall(), "整体解读");
    }

    @Test
    public void interpretShouldRetryOnceWhenItemsMissLatestLine() {
        // 第一次模型只解读了较早的一句，没有覆盖最新消息
        String firstReply = "{\"overall\":\"第一次整体解读\",\"items\":[{\"speaker\":\"我\",\"dialogue\":\"今天打算做什么去呀\","
                + "\"quote\":\"君子之交淡若水。\",\"source\":\"《庄子·山木》第一段\",\"translation\":\"君子交往平淡如水。\","
                + "\"interpretation\":\"主动询问对方安排。\"}]}";
        // 第二次模型补齐了最新消息「打算去逛公园」
        String secondReply = "{\"overall\":\"第二次整体解读\",\"items\":[{\"speaker\":\"我\",\"dialogue\":\"今天打算做什么去呀\","
                + "\"quote\":\"君子之交淡若水。\",\"source\":\"《庄子·山木》第一段\",\"translation\":\"君子交往平淡如水。\","
                + "\"interpretation\":\"主动询问对方安排。\"},{\"speaker\":\"对方\",\"dialogue\":\"打算去逛公园\","
                + "\"quote\":\"日出而作，日入而息。\",\"source\":\"《庄子·让王》第一段\",\"translation\":\"太阳出来劳作，太阳落山休息。\","
                + "\"interpretation\":\"如实相告自己的安排。\"}]}";
        // 按顺序配置两次模型回复
        replyQueue.set(List.of(firstReply, secondReply));
        // 构造被测服务
        ChatInterpretServiceImpl service = newService(firstReply);
        // 发起解读：最新一条必须被逐条解读覆盖
        ChatInterpretResult result = service.interpret(new ChatInterpretRequest(List.of(
                new DialogueLine("我", "今天打算做什么去呀"),
                new DialogueLine("对方", "打算去逛公园")
        )));
        // 应触发一次重试，共调用模型两次
        Assert.assertEquals(callCount.get(), 2);
        // 返回第二次的完整结果
        Assert.assertEquals(result.overall(), "第二次整体解读");
        Assert.assertEquals(result.items().size(), 2);
        // 最新消息出现在逐条解读中
        Assert.assertEquals(result.items().get(1).dialogue(), "打算去逛公园");
        // 纠正提示词中明确包含最新消息内容与覆盖要求
        Assert.assertTrue(capturedUserPrompt.get().contains("没有覆盖最后一条"));
        Assert.assertTrue(capturedUserPrompt.get().contains("打算去逛公园"));
        // 原始提示词在纠正时仍完整保留
        Assert.assertTrue(capturedUserPrompt.get().contains("1. [我] 今天打算做什么去呀"));
    }

    @Test
    public void interpretShouldNotRetryWhenItemsCoverLatestLine() {
        // 模型返回的条目已覆盖最新一条消息（带标点差异也应识别为覆盖）
        String reply = "{\"overall\":\"整体解读\",\"items\":[{\"speaker\":\"对方\",\"dialogue\":\"打算去逛公园！\","
                + "\"quote\":\"日出而作，日入而息。\",\"source\":\"《庄子·让王》第一段\",\"translation\":\"太阳出来劳作。\","
                + "\"interpretation\":\"如实相告安排。\"}]}";
        // 构造被测服务
        ChatInterpretServiceImpl service = newService(reply);
        // 发起解读
        ChatInterpretResult result = service.interpret(new ChatInterpretRequest(List.of(
                new DialogueLine("我", "今天打算做什么去呀"),
                new DialogueLine("对方", "打算去逛公园")
        )));
        // 已有覆盖，不应重试
        Assert.assertEquals(callCount.get(), 1);
        // 结果正常返回
        Assert.assertEquals(result.items().size(), 1);
        // 提示词中显式标注最新一条
        Assert.assertTrue(capturedUserPrompt.get().contains("（最新一条，必须给出解读）"));
    }

    @Test
    public void coversLatestLineShouldHandleTruncatedAndPunctuatedDialogue() {
        // 构造一条解读，原文为模型截断后的前半句
        ChatInterpretItem truncated = new ChatInterpretItem("我", "明天下午三点记得带身份证去",
                "有朋自远方来", "《论语·学而》第一则", "朋友来访", "提醒对方带证件");
        // 被截断的长句仍应视为覆盖
        Assert.assertTrue(ChatInterpretServiceImpl.coversLatestLine(List.of(truncated),
                new DialogueLine("我", "明天下午三点记得带身份证去政务大厅办理")));
        // 完全不相关的句子不应视为覆盖
        Assert.assertFalse(ChatInterpretServiceImpl.coversLatestLine(List.of(truncated),
                new DialogueLine("对方", "打算去逛公园")));
    }
}
