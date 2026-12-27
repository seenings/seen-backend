package io.github.seenings.chat.controller;

import java.util.concurrent.BlockingQueue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import io.github.seenings.chat.model.ChatTypingDraft;
import io.github.seenings.chat.model.ChatTypingRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 聊天输入草稿 SSE 推送队列单元测试。
 *
 * @author 池老师
 */
class TwoChatSseControllerTypingTest {

    /**
     * 每个用例后清空静态队列，避免用例之间互相影响。
     */
    @AfterEach
    void clearQueues() {
        TwoChatSseController.USER_ID_TO_TYPING_DRAFT_MAP.clear();
    }

    /**
     * 正常推送：草稿进入接收方队列，包含发送者与归一化文字。
     */
    @Test
    void shouldPublishTypingDraftToRecipientQueue() {
        // 直接调用静态发布逻辑，不依赖 Spring 容器
        boolean published = TwoChatSseController.publishTypingDraft(100L, new ChatTypingRequest(200L, "  你好啊  "));
        // 入队成功
        assertTrue(published);
        // 从接收方队列取出事件并校验内容
        ChatTypingDraft draft = TwoChatSseController.USER_ID_TO_TYPING_DRAFT_MAP.get(200L).poll();
        assertNotNull(draft);
        assertEquals(100L, draft.fromUserId());
        assertEquals("你好啊", draft.text());
    }

    /**
     * 清空草稿：空串或纯空白归一化为空串并照常入队，用于通知接收方隐藏预览。
     */
    @Test
    void shouldPublishEmptyTextToClearDraft() {
        // 纯空白输入应被归一化为空串
        assertTrue(TwoChatSseController.publishTypingDraft(100L, new ChatTypingRequest(200L, "   ")));
        // 取出后文本为空串
        ChatTypingDraft draft = TwoChatSseController.USER_ID_TO_TYPING_DRAFT_MAP.get(200L).poll();
        assertNotNull(draft);
        assertEquals("", draft.text());
        // null 文本同样安全归一化为空串
        assertEquals("", TwoChatSseController.normalizeTypingText(null));
    }

    /**
     * 超长草稿按最大长度截断，前后端规则一致。
     */
    @Test
    void shouldTruncateLongTypingText() {
        // 构造超过上限的字符串并加首尾空白
        String longText = " " + "a".repeat(TwoChatSseController.MAX_TYPING_TEXT_LENGTH + 20) + " ";
        // 发布后队列中文本长度应等于最大长度
        assertTrue(TwoChatSseController.publishTypingDraft(100L, new ChatTypingRequest(200L, longText)));
        ChatTypingDraft draft = TwoChatSseController.USER_ID_TO_TYPING_DRAFT_MAP.get(200L).poll();
        assertNotNull(draft);
        assertEquals(TwoChatSseController.MAX_TYPING_TEXT_LENGTH, draft.text().length());
    }

    /**
     * 非法请求：接收方缺失、非法、为自己或发送者为空时拒绝入队且不创建队列。
     */
    @Test
    void shouldRejectInvalidTypingRequests() {
        // 接收方为 null
        assertFalse(TwoChatSseController.publishTypingDraft(100L, new ChatTypingRequest(null, "hi")));
        // 接收方非正数
        assertFalse(TwoChatSseController.publishTypingDraft(100L, new ChatTypingRequest(0L, "hi")));
        // 接收方为自己
        assertFalse(TwoChatSseController.publishTypingDraft(100L, new ChatTypingRequest(100L, "hi")));
        // 请求体为 null
        assertFalse(TwoChatSseController.publishTypingDraft(100L, null));
        // 发送者为 null
        assertFalse(TwoChatSseController.publishTypingDraft(null, new ChatTypingRequest(200L, "hi")));
        // 非法请求不应创建任何接收方队列
        assertTrue(TwoChatSseController.USER_ID_TO_TYPING_DRAFT_MAP.isEmpty());
    }

    /**
     * 队列积压超过上限时清空旧草稿并保留最新一条。
     */
    @Test
    void shouldKeepLatestDraftWhenQueueOverflows() {
        // 填满队列到上限
        int max = TwoChatSseController.MAX_TYPING_QUEUE_SIZE;
        for (int i = 0; i < max; i++) {
            assertTrue(TwoChatSseController.publishTypingDraft(100L, new ChatTypingRequest(200L, "旧-" + i)));
        }
        // 再推一条应触发清空旧队列，仅保留最新草稿
        assertTrue(TwoChatSseController.publishTypingDraft(100L, new ChatTypingRequest(200L, "最新")));
        BlockingQueue<ChatTypingDraft> queue = TwoChatSseController.USER_ID_TO_TYPING_DRAFT_MAP.get(200L);
        assertEquals(1, queue.size());
        ChatTypingDraft draft = queue.poll();
        assertNotNull(draft);
        assertEquals("最新", draft.text());
        // 取空后返回 null
        assertNull(queue.poll());
    }

    /**
     * 不同接收方队列互相隔离，事件只进入目标用户队列。
     */
    @Test
    void shouldIsolateQueuesByRecipient() {
        // 分别向两个接收方推送草稿
        assertTrue(TwoChatSseController.publishTypingDraft(100L, new ChatTypingRequest(200L, "给甲")));
        assertTrue(TwoChatSseController.publishTypingDraft(100L, new ChatTypingRequest(300L, "给乙")));
        // 各自队列中只应看到自己的草稿
        assertEquals("给甲", TwoChatSseController.USER_ID_TO_TYPING_DRAFT_MAP.get(200L).poll().text());
        assertEquals("给乙", TwoChatSseController.USER_ID_TO_TYPING_DRAFT_MAP.get(300L).poll().text());
        // 队列取空后无残留
        assertTrue(TwoChatSseController.USER_ID_TO_TYPING_DRAFT_MAP.get(200L).isEmpty());
        assertTrue(TwoChatSseController.USER_ID_TO_TYPING_DRAFT_MAP.get(300L).isEmpty());
    }
}
