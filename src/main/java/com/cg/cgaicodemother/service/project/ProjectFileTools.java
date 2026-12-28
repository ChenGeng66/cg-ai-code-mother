package com.cg.cgaicodemother.service.project;

import com.cg.cgaicodemother.vo.ToolCallVO;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 工程项目文件工具集（方案 18 3.4）：仅文件类工具，不开放 Shell。
 *
 * <p>每次请求独立实例，绑定本轮临时工作目录与共享轨迹列表。所有工具：
 * <ul>
 *     <li>只允许操作工作目录内相对路径（{@link ProjectPathRules#resolveInside}）；</li>
 *     <li>业务校验失败不抛异常中断 Agent，而是返回可读中文失败文本让模型自行修正，并记一条 failed 轨迹；</li>
 *     <li>成功/失败均追加轨迹 {@link ToolCallVO}（summary ≤120 字符）。</li>
 * </ul>
 */
public class ProjectFileTools {

    private static final int MAX_SUMMARY_LENGTH = 120;

    private final Path workDir;
    private final List<ToolCallVO> trace;
    private final int maxFiles;
    private final long maxFileBytes;
    private final long maxTotalBytes;

    public ProjectFileTools(Path workDir, List<ToolCallVO> trace,
                            int maxFiles, long maxFileBytes, long maxTotalBytes) {
        this.workDir = workDir;
        this.trace = trace;
        this.maxFiles = maxFiles;
        this.maxFileBytes = maxFileBytes;
        this.maxTotalBytes = maxTotalBytes;
    }

    @Tool("列出当前工作目录内的所有工程文件（相对路径与字节数），用于了解工程结构")
    public String list_files() {
        try {
            List<Path> files = ProjectPathRules.walkSourceFiles(workDir);
            StringBuilder sb = new StringBuilder();
            long total = 0;
            for (Path file : files) {
                String rel = ProjectPathRules.relativeUnix(workDir, file);
                long size = Files.size(file);
                total += size;
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(rel).append("（").append(size).append(" 字节）");
            }
            String summary = "共 " + files.size() + " 个文件";
            record(ToolCallVO.success("list_files", null, summary));
            if (sb.length() == 0) {
                return "工作目录为空。";
            }
            return "共 " + files.size() + " 个文件（合计 " + total + " 字节）：\n" + sb;
        } catch (Exception e) {
            record(ToolCallVO.failed("list_files", null, truncate("读取目录失败：" + e.getMessage())));
            return "列出文件失败：" + e.getMessage();
        }
    }

    @Tool("读取当前工作目录内指定文本文件的内容")
    public String read_file(@P("文件相对路径，如 src/pages/Home.vue") String path) {
        String normalized = null;
        try {
            normalized = ProjectPathRules.normalizeRelative(path);
            if (!ProjectPathRules.hasAllowedExtension(normalized)) {
                throw new IllegalArgumentException("不支持读取该类型文件：" + path);
            }
            Path file = ProjectPathRules.resolveInside(workDir, normalized);
            if (!Files.isRegularFile(file)) {
                throw new IllegalArgumentException("文件不存在：" + normalized);
            }
            long size = Files.size(file);
            if (size > maxFileBytes) {
                throw new IllegalArgumentException("文件超过大小上限（" + (maxFileBytes / 1024) + "KB）：" + normalized);
            }
            String content = Files.readString(file, StandardCharsets.UTF_8);
            record(ToolCallVO.success("read_file", normalized, "读取 " + size + " 字节"));
            return "文件 " + normalized + "（" + size + " 字节）内容：\n" + content;
        } catch (IllegalArgumentException e) {
            record(ToolCallVO.failed("read_file", normalized != null ? normalized : path, truncate(e.getMessage())));
            return "读取失败：" + e.getMessage();
        } catch (Exception e) {
            record(ToolCallVO.failed("read_file", normalized != null ? normalized : path, truncate("读取失败：" + e.getMessage())));
            return "读取失败：" + e.getMessage();
        }
    }

    @Tool("创建或覆盖写入当前工作目录内的指定文件（自动创建父目录），content 必须是完整文件内容")
    public String write_file(@P("文件相对路径，如 src/pages/Home.vue") String path,
                             @P("完整的文件内容") String content) {
        String normalized = null;
        try {
            normalized = ProjectPathRules.normalizeRelative(path);
            if (!ProjectPathRules.hasAllowedExtension(normalized)) {
                throw new IllegalArgumentException("不支持的文件类型：" + path
                        + "（仅允许 .vue .js .css .html .json .svg .txt .md）");
            }
            Path target = ProjectPathRules.resolveInside(workDir, normalized);
            if (Files.isDirectory(target)) {
                throw new IllegalArgumentException("目标路径是目录，不能写入文件：" + normalized);
            }
            String body = content == null ? "" : content;
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            if (bytes.length > maxFileBytes) {
                throw new IllegalArgumentException("单文件超过大小上限（" + (maxFileBytes / 1024) + "KB）：" + normalized);
            }

            // 文件数与总大小限制（覆盖已有文件不新增计数；总量按增量计算）
            List<Path> existing = ProjectPathRules.walkSourceFiles(workDir);
            long total = 0;
            for (Path file : existing) {
                total += Files.size(file);
            }
            long oldSize = Files.isRegularFile(target) ? Files.size(target) : 0L;
            if (oldSize == 0L && existing.size() + 1 > maxFiles) {
                throw new IllegalArgumentException("文件数量超过上限 " + maxFiles + "（当前已有 " + existing.size() + " 个）");
            }
            if (total - oldSize + bytes.length > maxTotalBytes) {
                throw new IllegalArgumentException("工程源码总大小超过上限（" + (maxTotalBytes / 1024 / 1024.0) + "MB）");
            }

            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Files.write(target, bytes);
            record(ToolCallVO.success("write_file", normalized, "已写入 " + bytes.length + " 字节"));
            return "已写入文件 " + normalized + "（" + bytes.length + " 字节）。";
        } catch (IllegalArgumentException e) {
            record(ToolCallVO.failed("write_file", normalized != null ? normalized : path, truncate(e.getMessage())));
            return "写入失败：" + e.getMessage();
        } catch (Exception e) {
            record(ToolCallVO.failed("write_file", normalized != null ? normalized : path, truncate("写入失败：" + e.getMessage())));
            return "写入失败：" + e.getMessage();
        }
    }

    @Tool("删除当前工作目录内指定的单个文件")
    public String delete_file(@P("文件相对路径，如 src/components/OldCard.vue") String path) {
        String normalized = null;
        try {
            normalized = ProjectPathRules.normalizeRelative(path);
            Path target = ProjectPathRules.resolveInside(workDir, normalized);
            if (!Files.isRegularFile(target)) {
                throw new IllegalArgumentException("文件不存在：" + normalized);
            }
            Files.delete(target);
            record(ToolCallVO.success("delete_file", normalized, "已删除"));
            return "已删除文件 " + normalized + "。";
        } catch (IllegalArgumentException e) {
            record(ToolCallVO.failed("delete_file", normalized != null ? normalized : path, truncate(e.getMessage())));
            return "删除失败：" + e.getMessage();
        } catch (Exception e) {
            record(ToolCallVO.failed("delete_file", normalized != null ? normalized : path, truncate("删除失败：" + e.getMessage())));
            return "删除失败：" + e.getMessage();
        }
    }

    /** 追加一条轨迹（同步保证与流式回调中的读取一致） */
    private void record(ToolCallVO item) {
        synchronized (trace) {
            trace.add(item);
        }
    }

    private static String truncate(String s) {
        if (s == null) {
            return "";
        }
        String oneLine = s.replaceAll("\\s+", " ").trim();
        return oneLine.length() <= MAX_SUMMARY_LENGTH ? oneLine : oneLine.substring(0, MAX_SUMMARY_LENGTH);
    }
}
