package com.cg.cgaicodemother.service.ai;

import lombok.Data;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;

/**
 * SSE 事件推送工具（方案 05 第 4.3 节协议；方案 15 增补 result / error 消息 id）。
 *
 * <p>事件类型：status / code / result / error。
 */
public final class SseHelper {

    private SseHelper() {
    }

    public static void sendStatus(SseEmitter emitter, String stage, String message) {
        send(emitter, "status", new StatusData(stage, message));
    }

    public static void sendCode(SseEmitter emitter, String path, String text) {
        send(emitter, "code", new CodeData(path, text));
    }

    public static void sendResult(SseEmitter emitter, Object result) {
        send(emitter, "result", result);
    }

    public static void sendError(SseEmitter emitter, int code, String message) {
        send(emitter, "error", new ErrorData(code, message));
    }

    /**
     * 带本轮消息 id 的 error 事件（已受理落库的失败）；前置校验失败传 null。
     */
    public static void sendError(SseEmitter emitter, int code, String message,
                                 Long userMessageId, Long assistantMessageId) {
        send(emitter, "error", new ErrorData(code, message, userMessageId, assistantMessageId));
    }

    private static void send(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data));
        } catch (IOException e) {
            throw new IllegalStateException("SSE 推送失败", e);
        }
    }

    @Data
    public static class StatusData {
        private String stage;
        private String message;

        public StatusData() {
        }

        public StatusData(String stage, String message) {
            this.stage = stage;
            this.message = message;
        }
    }

    @Data
    public static class CodeData {
        private String path;
        private String text;

        public CodeData() {
        }

        public CodeData(String path, String text) {
            this.path = path;
            this.text = text;
        }
    }

    @Data
    public static class ErrorData {
        private int code;
        private String message;
        /** 本轮用户消息 id（仅已受理落库的失败有值） */
        private Long userMessageId;
        /** 本轮 assistant 消息 id（仅已受理落库的失败有值） */
        private Long assistantMessageId;

        public ErrorData() {
        }

        /** 兼容旧调用方：不带消息 id */
        public ErrorData(int code, String message) {
            this(code, message, null, null);
        }

        public ErrorData(int code, String message, Long userMessageId, Long assistantMessageId) {
            this.code = code;
            this.message = message;
            this.userMessageId = userMessageId;
            this.assistantMessageId = assistantMessageId;
        }
    }
}
