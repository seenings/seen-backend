package io.github.seenings.chat.controller;

import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import io.github.seenings.chat.model.ChatTypingDraft;
import io.github.seenings.chat.model.ChatTypingRequest;
import io.github.seenings.sys.constant.PublicConstant;
import lombok.AllArgsConstructor;

/**
 * 一对一
 */
@Slf4j
@RestController
@AllArgsConstructor
@RequestMapping(PublicConstant.SSE_VERSION + "chat/two-chat")
public class TwoChatSseController {

    /**
     * SSE 输入草稿事件名：前端通过 addEventListener("typing") 接收，与消息ID推送事件分离。
     */
    public static final String TYPING_EVENT_NAME = "typing";

    /**
     * 输入草稿最大长度：与前端保持一致，避免超长草稿占用推送带宽。
     */
    public static final int MAX_TYPING_TEXT_LENGTH = 500;

    /**
     * 每个接收方输入草稿队列上限：积压超过上限时清空并保留最新一条，避免快速输入累积。
     */
    public static final int MAX_TYPING_QUEUE_SIZE = 16;

    // 队列，后续使用redis
    public static Map<Long, BlockingQueue<Integer>> USER_ID_TO_HISTORY_ID_MAP = new ConcurrentHashMap<>();

    /**
     * 接收方用户ID -> 待推送的输入草稿队列（按用户独立，SSE 连接轮询下发）。
     */
    public static Map<Long, BlockingQueue<ChatTypingDraft>> USER_ID_TO_TYPING_DRAFT_MAP = new ConcurrentHashMap<>();

    /// EXECUTOR_SERVICE
    public static ExecutorService EXECUTOR_SERVICE = Executors.newCachedThreadPool();

    /**
     * 接收消息
     *
     * @param userId 用户
     * @return 返回sse
     */
    @GetMapping(value = "receive", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter receive(@SessionAttribute Long userId) {
        SseEmitter sseEmitter = new SseEmitter();
        AtomicBoolean running = new AtomicBoolean(true);

        // 回调：客户端断开 / 超时 / 异常，停止循环
        sseEmitter.onCompletion(() -> {
            running.set(false);
        });
        sseEmitter.onTimeout(() -> {
            running.set(false);
            sseEmitter.complete();
        });
        sseEmitter.onError(e -> {
            log.error("sse 客户端异常, userId:{}", userId, e);
            running.set(false);
            sseEmitter.complete();
        });
        BlockingQueue<Integer> queue = USER_ID_TO_HISTORY_ID_MAP.computeIfAbsent(userId, k -> new LinkedBlockingQueue<>());
        // 当前用户对应的输入草稿队列：对方正在输入时由 typing 事件推送
        BlockingQueue<ChatTypingDraft> typingDraftQueue = USER_ID_TO_TYPING_DRAFT_MAP.computeIfAbsent(userId, k -> new LinkedBlockingQueue<>());
        EXECUTOR_SERVICE.execute(() -> {
            try {
                while (running.get() && !Thread.currentThread().isInterrupted()) {
                    // 轮询消息ID队列，50ms 超时兼顾实时性与 CPU 占用
                    Integer historyId = queue.poll(50L, TimeUnit.MILLISECONDS);
                    if (historyId != null) {
                        // 保持原有默认事件名推送消息ID，兼容未升级的旧客户端
                        sseEmitter.send(SseEmitter.event().data(historyId));
                    }
                    // 非阻塞取出下一条输入草稿，以命名事件 typing 推送
                    ChatTypingDraft typingDraft = typingDraftQueue.poll();
                    if (typingDraft != null) {
                        sseEmitter.send(SseEmitter.event().name(TYPING_EVENT_NAME).data(typingDraft));
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("sse 线程中断 userId:{}", userId, e);
            } catch (Exception e) {
                log.error("获取聊天记录异常, userId:{}", userId, e);
            }
            // 正常业务一般不在这 complete，由外部关闭逻辑控制
        });
        return sseEmitter;
    }

    /**
     * 推送正在输入的文字草稿给聊天对象（不落库，仅在线实时展示）。
     *
     * @param userId  当前登录用户ID（输入者）
     * @param request 接收方与当前输入文字
     * @return 是否已加入接收方推送队列
     */
    @PostMapping("typing")
    public boolean pushTyping(@SessionAttribute Long userId, @RequestBody ChatTypingRequest request) {
        // 复用静态发布逻辑，便于单元测试直接覆盖队列与校验分支
        return publishTypingDraft(userId, request);
    }

    /**
     * 将草稿加入接收方队列：校验发送者与接收方，归一化文字并按队列上限保留最新。
     *
     * @param fromUserId 输入者用户ID
     * @param request    请求体
     * @return 是否成功入队
     */
    public static boolean publishTypingDraft(Long fromUserId, ChatTypingRequest request) {
        // 输入者或请求体缺失、接收方缺失/非法或为自己时直接忽略
        if (fromUserId == null || request == null || request.toUserId() == null
                || request.toUserId() <= 0 || request.toUserId().equals(fromUserId)) {
            return false;
        }
        // 归一化草稿文字：去首尾空白并按最大长度截断，空串表示清空草稿
        String text = normalizeTypingText(request.text());
        // 获取或创建接收方专属草稿队列
        BlockingQueue<ChatTypingDraft> queue = USER_ID_TO_TYPING_DRAFT_MAP
                .computeIfAbsent(request.toUserId(), k -> new LinkedBlockingQueue<>());
        // 队列积压超过上限时清空旧草稿，只保留最新输入，避免快速输入导致延迟累积
        if (queue.size() >= MAX_TYPING_QUEUE_SIZE) {
            queue.clear();
        }
        // 入队草稿事件，等待该用户 SSE 连接循环推送
        return queue.offer(new ChatTypingDraft(fromUserId, text));
    }

    /**
     * 归一化输入草稿文字：空值转为空串，去首尾空白，超长截断。
     *
     * @param text 原始输入文字
     * @return 归一化后的文字
     */
    static String normalizeTypingText(String text) {
        // 空值按清空草稿处理
        if (text == null) {
            return "";
        }
        // 去除首尾空白，保留正文内部换行与空格
        String trimmed = text.trim();
        // 超长内容截断到最大长度，与前端归一化规则保持一致
        if (trimmed.length() > MAX_TYPING_TEXT_LENGTH) {
            return trimmed.substring(0, MAX_TYPING_TEXT_LENGTH);
        }
        return trimmed;
    }

}
