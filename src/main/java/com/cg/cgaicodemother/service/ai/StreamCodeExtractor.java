package com.cg.cgaicodemother.service.ai;

import java.util.ArrayList;
import java.util.List;

/**
 * JSON 增量提取 + 反转义状态机（方案 05 第 4.2 节）。
 *
 * <p>AI 输出的是结构化 JSON，content 里的代码是转义字符串（换行、引号、Unicode 转义等）。
 * 本状态机边接收流式 token 边从 JSON 片段中抽出 content 字段、反转义，
 * 把真实代码字符通过 SSE 推给前端逐字显示。
 *
 * <p>依赖提示词约定的固定字段顺序：
 * {"mode":"...","files":[{"path":"...","content":"..."}],"summary":"..."}
 *
 * <p>状态流转：SEEK → READ_PATH → SEEK → IN_CONTENT → (ESCAPE/UNICODE) → IN_CONTENT → SEEK …
 *
 * <p>滑动窗口跨 token 边界保留字符，保证被拆散的标记与转义序列能正确拼接。
 */
public class StreamCodeExtractor {

    private enum State {
        /** 寻找 "path":" 或 "content":" 标记 */
        SEEK,
        /** 正在读取文件路径 */
        READ_PATH,
        /** 正在输出代码正文 */
        IN_CONTENT,
        /** 处理反斜杠转义 */
        ESCAPE,
        /** 处理 Unicode 转义序列 */
        UNICODE
    }

    private static final String PATH_MARK = "\"path\":\"";
    private static final String CONTENT_MARK = "\"content\":\"";
    private static final int WINDOW_SIZE = Math.max(PATH_MARK.length(), CONTENT_MARK.length());

    private State state = State.SEEK;
    private final StringBuilder window = new StringBuilder();
    private final StringBuilder pathBuf = new StringBuilder();
    private final StringBuilder unicodeBuf = new StringBuilder();
    private String currentPath;

    /** 一段代码增量：属于哪个文件 + 新增的文本 */
    public record CodeDelta(String path, String text) {
    }

    /**
     * 喂入一个流式 token，返回从中提取出的代码增量（可能为空）。
     */
    public List<CodeDelta> feed(String token) {
        List<CodeDelta> out = new ArrayList<>();
        if (token == null || token.isEmpty()) {
            return out;
        }
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            switch (state) {
                case SEEK -> {
                    window.append(c);
                    if (endsWith(window, PATH_MARK)) {
                        state = State.READ_PATH;
                        pathBuf.setLength(0);
                        window.setLength(0);
                    } else if (endsWith(window, CONTENT_MARK)) {
                        state = State.IN_CONTENT;
                        window.setLength(0);
                    } else if (window.length() > WINDOW_SIZE) {
                        window.delete(0, window.length() - WINDOW_SIZE);
                    }
                }
                case READ_PATH -> {
                    if (c == '"') {
                        currentPath = pathBuf.toString();
                        state = State.SEEK;
                        window.setLength(0);
                    } else {
                        pathBuf.append(c);
                    }
                }
                case IN_CONTENT -> {
                    if (c == '\\') {
                        state = State.ESCAPE;
                    } else if (c == '"') {
                        // 未转义的引号表示 content 结束
                        state = State.SEEK;
                        window.setLength(0);
                    } else {
                        out.add(new CodeDelta(currentPath, String.valueOf(c)));
                    }
                }
                case ESCAPE -> {
                    switch (c) {
                        case 'n' -> emit(out, "\n");
                        case 't' -> emit(out, "\t");
                        case 'r' -> emit(out, "\r");
                        case 'b' -> emit(out, "\b");
                        case 'f' -> emit(out, "\f");
                        case '"' -> emit(out, "\"");
                        case '\\' -> emit(out, "\\");
                        case '/' -> emit(out, "/");
                        case 'u' -> {
                            unicodeBuf.setLength(0);
                            state = State.UNICODE;
                        }
                        default -> emit(out, String.valueOf(c));
                    }
                    if (state == State.ESCAPE) {
                        state = State.IN_CONTENT;
                    }
                }
                case UNICODE -> {
                    unicodeBuf.append(c);
                    if (unicodeBuf.length() == 4) {
                        try {
                            int cp = Integer.parseInt(unicodeBuf.toString(), 16);
                            emit(out, String.valueOf((char) cp));
                        } catch (NumberFormatException e) {
                            emit(out, unicodeBuf.toString());
                        }
                        state = State.IN_CONTENT;
                    }
                }
            }
        }
        return out;
    }

    private void emit(List<CodeDelta> out, String text) {
        out.add(new CodeDelta(currentPath, text));
    }

    private static boolean endsWith(StringBuilder sb, String suffix) {
        if (sb.length() < suffix.length()) {
            return false;
        }
        int start = sb.length() - suffix.length();
        for (int i = 0; i < suffix.length(); i++) {
            if (sb.charAt(start + i) != suffix.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    /** 重置状态机（重试时调用） */
    public void reset() {
        state = State.SEEK;
        window.setLength(0);
        pathBuf.setLength(0);
        unicodeBuf.setLength(0);
        currentPath = null;
    }
}
