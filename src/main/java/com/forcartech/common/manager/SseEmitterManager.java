package com.forcartech.common.manager;

import cn.hutool.core.util.ObjectUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static com.forcartech.common.constant.SystemConstant.SSE_RECONNECT_TIME;
import static com.forcartech.common.constant.SystemConstant.SSE_TIME_OUT;


/**
 * @author zyj
 */
@Slf4j
@Component
public class SseEmitterManager {

    /**
     * 记录所有的SseEmitter
     */
    private static final Map<String, SseEmitter> EMITTER_MAP = new ConcurrentHashMap<>();

    /**
     * 尚未建连期间的暂存队列：任务 id → 待发消息与终止标记。
     * <p>
     * 生成接口是「先派异步任务、拿到 taskId 才回浏览器建 SSE」，所以秒失败（前置校验不通过）
     * 或秒完成的任务，事件比连接先到，原本会在 send() 里打一条 warn 就丢掉：前端既拿不到失败
     * 原因也等不到终止信号，进度面板只能挂到超时。这里把未建连期间的事件暂存下来，建连时补发。
     */
    private static final Map<String, PendingStream> PENDING_MAP = new ConcurrentHashMap<>();

    /** 暂存条数上限：只兜「事件早于建连」这一小段时间，异常刷消息不该撑爆内存 */
    private static final int PENDING_LIMIT = 64;

    private static final class PendingStream {
        private final long createdAt = System.currentTimeMillis();
        private final List<String> messages = new ArrayList<>();
        private boolean finished;
    }

    /**
     * 创建 SSE
     *
     * @param taskId 任务id
     * @return SseEmitter
     */

    public SseEmitter createEmitter(String taskId) {
        SseEmitter emitter = new SseEmitter(SSE_TIME_OUT);

        //设置超时回调
        emitter.onTimeout(() -> {
            log.warn("SSE 连接超时,taskId={}", taskId);
            EMITTER_MAP.remove(taskId);
        });

        //sse完成回调
        emitter.onCompletion(() -> {
            log.info("SSE 执行完成,taskId={}", taskId);
            EMITTER_MAP.remove(taskId);
        });

        //sse执行错误回调
        emitter.onError(e -> {
            if (e instanceof IOException) {
                // 客户端主动断开（离开页面/刷新/关闭）属预期行为，降级为 warn
                log.warn("SSE 客户端连接已断开,taskId={},e={}", taskId, e.getMessage());
            } else {
                log.error("SSE 执行发生异常,taskId={},e={}", taskId, e.getMessage());
            }
            EMITTER_MAP.remove(taskId);
        });

        SseEmitter previousEmitter = EMITTER_MAP.put(taskId, emitter);
        if (ObjectUtil.isNotNull(previousEmitter)) {
            // 同一任务重复建连时先关闭旧连接，避免连接泄漏
            try {
                previousEmitter.complete();
            } catch (Exception ignore) {
                // 旧连接可能已断开，忽略
            }
        }
        // 建连晚于任务首事件的场景：把暂存的事件补发掉，必要时紧接着关流
        drainPending(taskId, emitter);
        log.info("创建SSE连接,taskId={}", taskId);

        return emitter;
    }

    /**
     * SSE 发送消息
     *
     * @param taskId  任务id
     * @param message 消息
     */
    public void send(String taskId, String message) {
        //根据taskId获取当前任务的SSE连接
        SseEmitter emitter = EMITTER_MAP.get(taskId);
        if (ObjectUtil.isNull(emitter)) {
            log.warn("任务：taskId={},SSE 连接不存在,消息暂存待发", taskId);
            stash(taskId, message);
            return;
        }

        // 取连接与暂存之间存在竞态窗口（消息判定无连接后、真正入队前正好建连），
        // 那类滞留消息按序在本条之前补发，否则它会一直躺到被超时清掉
        for (String pending : takePendingMessages(taskId)) {
            if (!sendQuietly(emitter, taskId, pending)) {
                return;
            }
        }
        sendQuietly(emitter, taskId, message);
    }

    /**
     * SSE 完成
     *
     * @param taskId 任务id
     */
    public void complete(String taskId) {
        //根据taskId获取当前任务的SSE连接
        SseEmitter emitter = EMITTER_MAP.get(taskId);
        if (ObjectUtil.isNull(emitter)) {
            log.warn("任务：taskId={},SSE 连接不存在,记录终止标记", taskId);
            // 任务在无人订阅的连接上就结束了：记下标记，等建连时补发消息并立刻关流
            finishPending(taskId);
            return;
        }

        // 关流前把滞留的暂存消息补完，否则前端只看到流关闭、拿不到终止原因
        for (String pending : takePendingMessages(taskId)) {
            if (!sendQuietly(emitter, taskId, pending)) {
                break;
            }
        }
        PENDING_MAP.remove(taskId);

        try {
            emitter.complete();
            log.info("SSE 连接已完成,taskId={}", taskId);
        } catch (Exception e) {
            log.error("SSE 连接完成失败,taskId={},e={}", taskId, e.getMessage());
        } finally {
            EMITTER_MAP.remove(taskId);
        }
    }

    /**
     * 检查SSE是否存在
     *
     * @param taskId 任务id
     * @return
     */
    public boolean exists(String taskId) {
        return EMITTER_MAP.containsKey(taskId);
    }

    /** 暂存一条连接还没建起来时的消息；顺带清掉超时后仍没人认领的会话，避免用户不建连造成泄漏 */
    private void stash(String taskId, String message) {
        pruneExpired();
        PendingStream pending = PENDING_MAP.computeIfAbsent(taskId, key -> new PendingStream());
        synchronized (pending) {
            if (pending.messages.size() >= PENDING_LIMIT) {
                log.warn("SSE 暂存已达上限,taskId={},丢弃一条消息", taskId);
                return;
            }
            pending.messages.add(message);
        }
    }

    /** 暂存终止标记：建连补发完消息就要把流关掉，否则前端等不到结束信号 */
    private void finishPending(String taskId) {
        pruneExpired();
        PendingStream pending = PENDING_MAP.computeIfAbsent(taskId, key -> new PendingStream());
        synchronized (pending) {
            pending.finished = true;
        }
    }

    /** 取走并清空该任务已暂存的消息（保留条目，终止标记可能还在上面） */
    private List<String> takePendingMessages(String taskId) {
        PendingStream pending = PENDING_MAP.get(taskId);
        if (ObjectUtil.isNull(pending)) {
            return List.of();
        }
        synchronized (pending) {
            if (pending.messages.isEmpty()) {
                return List.of();
            }
            List<String> taken = new ArrayList<>(pending.messages);
            pending.messages.clear();
            return taken;
        }
    }

    /** 该任务是否在无连接期间就已结束 */
    private boolean isPendingFinished(String taskId) {
        PendingStream pending = PENDING_MAP.get(taskId);
        if (ObjectUtil.isNull(pending)) {
            return false;
        }
        synchronized (pending) {
            return pending.finished;
        }
    }

    /** 发一条消息；客户端已断开等发送失败时返回 false，由调用方停止后续补发 */
    private boolean sendQuietly(SseEmitter emitter, String taskId, String message) {
        try {
            emitter.send(SseEmitter
                    .event()
                    .data(message)
                    .reconnectTime(SSE_RECONNECT_TIME)
                    .build());
            log.debug("SSE发送消息成功,taskId={},message={}", taskId, message);
            return true;
        } catch (IOException e) {
            // 客户端已断开连接，属预期行为，降级为 warn
            log.warn("SSE发送消息失败，客户端可能已断开连接,taskId={},e={}", taskId, e.getMessage());
            EMITTER_MAP.remove(taskId);
            return false;
        } catch (IllegalStateException e) {
            log.warn("SSE发送消息失败，连接已完成,taskId={},e={}", taskId, e.getMessage());
            return false;
        }
    }

    /**
     * 建连时补发暂存的事件。
     * <p>SseEmitter 在 Spring 装配好响应体之前会缓存 send()/complete()（6.2 的
     * {@code initialize()} 先刷 earlySendAttempts、再按 complete 标记收尾），所以这里
     * 在控制器返回前直接发是安全的，事件与关流都会随响应一起给到浏览器。
     */
    private void drainPending(String taskId, SseEmitter emitter) {
        for (String message : takePendingMessages(taskId)) {
            if (!sendQuietly(emitter, taskId, message)) {
                return;
            }
        }
        if (isPendingFinished(taskId)) {
            complete(taskId);
        }
    }

    /** 清掉存活超过 SSE 超时时长的暂存会话 */
    private void pruneExpired() {
        long deadline = System.currentTimeMillis() - SSE_TIME_OUT;
        Iterator<Map.Entry<String, PendingStream>> iterator = PENDING_MAP.entrySet().iterator();
        while (iterator.hasNext()) {
            if (iterator.next().getValue().createdAt < deadline) {
                iterator.remove();
            }
        }
    }
}
