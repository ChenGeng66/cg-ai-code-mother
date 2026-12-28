package com.cg.cgaicodemother.service.ai;

import lombok.Data;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;

/**
 * SSE 事件推送工具（方案 05 第 4.3 节协议；方案 15 增补 result / error 消息 id；方案 18 增补 text / tool）。
 *
 * <p>事件类型：status / code / text / tool / result / error。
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

    /** 模型自然语言增量（工程项目：开头计划 / 结尾提示，方案 18 3.5） */
    public static void sendText(SseEmitter emitter, String text) {
        send(emitter, "text", new TextData(text));
    }

    /** 工具调用事件（工程项目：start / end 基本信息，方案 18 3.5） */
    public static void sendTool(SseEmitter emitter, ToolData data) {
        send(emitter, "tool", data);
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
    public static class TextData {
        /** 模型自然语言增量文本 */
        private String text;

        public TextData() {
        }

        public TextData(String text) {
            this.text = text;
        }
    }

    @Data
    public static class ToolData {
        /** start：调用开始；end：调用结束 */
        private String phase;
        /** 工具名：list_files / read_file / write_file / delete_file */
        private String tool;
        /** 目标文件相对路径（无路径工具为 null） */
        private String path;
        /** 结束状态：success / failed（start 阶段为 null） */
        private String status;
        /** 结果摘要（end 阶段，≤120 字符） */
        private String summary;
        /** 文件改动类型：create / modify / delete；只读类工具为 null */
        private String action;
        /** 文件完整内容（仅 write_file / edit_file 成功结束事件携带，用于前端流式展示写入的代码；不落库） */
        private String content;

        public ToolData() {
        }

        /** 开始事件 */
        public static ToolData start(String tool, String path) {
            ToolData data = new ToolData();
            data.setPhase("start");
            data.setTool(tool);
            data.setPath(path);
            return data;
        }

        /** 结束事件 */
        public static ToolData end(String tool, String path, String status, String summary) {
            return end(tool, path, status, summary, null);
        }

        /** 结束事件（带文件改动类型） */
        public static ToolData end(String tool, String path, String status, String summary, String action) {
            return end(tool, path, status, summary, action, null);
        }

        /** 结束事件（带文件改动类型与写入/修改后的完整文件内容） */
        public static ToolData end(String tool, String path, String status, String summary,
                                   String action, String content) {
            ToolData data = new ToolData();
            data.setPhase("end");
            data.setTool(tool);
            data.setPath(path);
            data.setStatus(status);
            data.setSummary(summary);
            data.setAction(action);
            data.setContent(content);
            return data;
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
