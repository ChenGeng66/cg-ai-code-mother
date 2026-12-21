package com.cg.cgaicodemother.service.ai;

import lombok.AllArgsConstructor;
import lombok.Data;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;

/**
 * SSE 事件推送工具（方案 05 第 4.3 节协议）。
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

    private static void send(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data));
        } catch (IOException e) {
            throw new IllegalStateException("SSE 推送失败", e);
        }
    }

    @Data
    @AllArgsConstructor
    public static class StatusData {
        private String stage;
        private String message;
    }

    @Data
    @AllArgsConstructor
    public static class CodeData {
        private String path;
        private String text;
    }

    @Data
    @AllArgsConstructor
    public static class ErrorData {
        private int code;
        private String message;
    }
}
