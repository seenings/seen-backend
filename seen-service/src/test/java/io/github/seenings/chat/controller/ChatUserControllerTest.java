package io.github.seenings.chat.controller;

import org.junit.jupiter.api.TestInstance;
import java.util.stream.Stream;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;

import io.github.seenings.article.enumeration.ContentType;
import io.github.seenings.chat.http.HttpChatHistoryService;
import io.github.seenings.chat.http.HttpPushChatMessageService;
import io.github.seenings.chat.model.ChatContentAndTime;
import io.github.seenings.chat.model.SingleContent;
import io.github.seenings.common.model.R;
import io.github.seenings.common.model.StatusCode;
import io.github.seenings.text.http.HttpTextService;

/**
 * 聊天文字消息发送接口单元测试：覆盖空白消息拦截与正文 trim 后落库。
 *
 * @author 池老师
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class ChatUserControllerTest {

    /**
     * 文本服务桩：记录实际保存的正文并返回固定文本ID。
     */
    private static class StubTextService implements HttpTextService {
        /**
         * 实际保存到文本服务的正文。
         */
        private String savedText;
        /**
         * 保存调用次数。
         */
        private int saveCount;

        @Override
        public Integer saveAndReturnId(String text) {
            // 记录正文与调用次数，便于断言是否错误落库
            savedText = text;
            saveCount++;
            return 11;
        }

        @Override
        public Map<Integer, String> textIdToText(Set<Integer> textIds) {
            // 当前用例不需要查询正文映射
            return Map.of();
        }
    }

    /**
     * 聊天历史服务桩：记录 add 调用并返回固定历史ID。
     */
    private static class StubChatHistoryService implements HttpChatHistoryService {
        /**
         * add 调用次数。
         */
        private int addCount;
        /**
         * add 使用的正文类型。
         */
        private ContentType contentType;
        /**
         * add 使用的发送方ID。
         */
        private Long fromUserId;
        /**
         * add 使用的接收方ID。
         */
        private Long toUserId;

        @Override
        public Integer add(ContentType contentType, Integer contentId, Long fromUserId,
                           Long toUserId, Boolean sent, LocalDateTime sendTime) {
            // 记录 add 的关键入参，断言消息内容与发送对象
            this.addCount++;
            this.contentType = contentType;
            this.fromUserId = fromUserId;
            this.toUserId = toUserId;
            return 27;
        }

        @Override
        public List<Integer> pageUserIdToHistoryId(Long pageUserId, Long selfUserId) {
            // 当前用例不涉及历史分页查询
            return List.of();
        }

        @Override
        public Map<Integer, ChatContentAndTime> idToChatContentAndTime(Set<Integer> ids) {
            // 当前用例不涉及历史内容查询
            return Map.of();
        }

        @Override
        public Map<Long, ChatContentAndTime> userIdToChatContentAndTime(Set<Long> userIds, Long toUserId) {
            // 当前用例不涉及历史内容查询
            return Map.of();
        }

        @Override
        public boolean setSent(Integer id) {
            // 当前用例不涉及已读状态更新
            return true;
        }

        @Override
        public Map<Integer, Long> idToFromUserId(Set<Integer> ids) {
            // 当前用例不涉及发送方查询
            return Map.of();
        }

        @Override
        public Map<Integer, Boolean> idToIsSent(Set<Integer> ids) {
            // 当前用例不涉及发送状态查询
            return Map.of();
        }

        @Override
        public Map<Integer, Long> idToToUserId(Set<Integer> ids) {
            // 当前用例不涉及接收方查询
            return Map.of();
        }
    }

    /**
     * 消息推送服务桩：记录推送调用次数与消息ID。
     */
    private static class StubPushService implements HttpPushChatMessageService {
        /**
         * 推送调用次数。
         */
        private int sendCount;
        /**
         * 最近一次推送的消息ID。
         */
        private Integer pushedId;

        @Override
        public boolean send(Integer id) {
            // 记录推送调用，确保被拦截的请求不会推送
            sendCount++;
            pushedId = id;
            return true;
        }
    }

    /**
     * 提供 null、空串与多种纯空白输入作为反例数据。
     *
     * @return 空白消息测试数据
     */
    static Stream<Arguments> blankContents() {
        // 覆盖 null 请求体、null 正文、空串、空格与制表换行空白
        return Stream.of(
                Arguments.of((Object) null),
                Arguments.of(new SingleContent(null)),
                Arguments.of(new SingleContent("")),
                Arguments.of(new SingleContent("   ")),
                Arguments.of(new SingleContent("\t\n "))
        );
    }

    /**
     * 空白消息应返回业务失败码，且不得调用文本保存、历史写入与消息推送。
     *
     * @param content 待测请求体
     */
    @ParameterizedTest
    @MethodSource("blankContents")
    public void sendBlankMessageShouldFailAndNotPersist(SingleContent content) {
        // 构造带桩依赖的控制器
        StubTextService textService = new StubTextService();
        StubChatHistoryService historyService = new StubChatHistoryService();
        StubPushService pushService = new StubPushService();
        ChatUserController controller = new ChatUserController(
                textService, historyService, null, null, pushService);

        // 调用发送接口
        R<Integer> result = controller.sendChatTextMessage(content, 10000009L, 10000010L);

        // 校验返回失败码与提示，且所有下游服务均未被调用
        Assertions.assertEquals(result.getCode(), StatusCode.ERROR.getCode());
        Assertions.assertEquals(result.getMsg(), "聊天消息不能为空");
        Assertions.assertNull(result.getData());
        Assertions.assertEquals(textService.saveCount, 0);
        Assertions.assertEquals(historyService.addCount, 0);
        Assertions.assertEquals(pushService.sendCount, 0);
    }

    /**
     * 正常文字消息应去除首尾空白后保存，并正常写入历史与推送。
     */
    @Test
    public void sendNormalMessageShouldTrimAndPersist() {
        // 构造带桩依赖的控制器
        StubTextService textService = new StubTextService();
        StubChatHistoryService historyService = new StubChatHistoryService();
        StubPushService pushService = new StubPushService();
        ChatUserController controller = new ChatUserController(
                textService, historyService, null, null, pushService);

        // 发送带首尾空格的正常文本
        R<Integer> result = controller.sendChatTextMessage(new SingleContent("  你好  "), 10000009L, 10000010L);

        // 校验保存正文已 trim、历史类型与收发双方正确、推送成功
        Assertions.assertEquals(result.getCode(), StatusCode.SUCCESS.getCode());
        Assertions.assertEquals(result.getData(), Integer.valueOf(27));
        Assertions.assertEquals(textService.saveCount, 1);
        Assertions.assertEquals(textService.savedText, "你好");
        Assertions.assertEquals(historyService.addCount, 1);
        Assertions.assertEquals(historyService.contentType, ContentType.TEXT);
        Assertions.assertEquals(historyService.fromUserId, Long.valueOf(10000010L));
        Assertions.assertEquals(historyService.toUserId, Long.valueOf(10000009L));
        Assertions.assertEquals(pushService.sendCount, 1);
        Assertions.assertEquals(pushService.pushedId, Integer.valueOf(27));
    }
}
