package com.cg.cgaicodemother.service.project;

import cn.hutool.core.util.StrUtil;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * builder 构建服务 HTTP 客户端（方案 18 4.3）：POST /build，NDJSON 流式接收日志与产物。
 *
 * <p>使用 Java 21 {@link HttpClient} 以 {@code ofInputStream()} 逐行读取响应：
 * <ul>
 *     <li>{@code {"type":"log","line":"..."}} → 逐条回调 {@code logConsumer}（由 AppBuildService 追加落盘）；</li>
 *     <li>{@code {"type":"result","ok":true,"files":[{"path","contentBase64"}],...}} → base64 解码为字节产物；</li>
 *     <li>非 200 / 超时 / 断流（未收到 result）/ 产物超限 → 抛 50014 可读异常，由 AppBuildService 置 FAILED。</li>
 * </ul>
 */
@Slf4j
@Component
public class BuildAgentClient {

    private final String builderUrl;
    private final long timeoutSeconds;
    private final int maxArtifactFiles;
    private final long maxArtifactBytes;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public BuildAgentClient(@Value("${build.builder-url:http://localhost:3002}") String builderUrl,
                            @Value("${build.timeout-seconds:150}") long timeoutSeconds,
                            @Value("${build.max-artifact-files:200}") int maxArtifactFiles,
                            @Value("${build.max-artifact-bytes:31457280}") long maxArtifactBytes,
                            ObjectMapper objectMapper) {
        this.builderUrl = builderUrl;
        this.timeoutSeconds = timeoutSeconds;
        this.maxArtifactFiles = maxArtifactFiles;
        this.maxArtifactBytes = maxArtifactBytes;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    /**
     * 调用 builder 执行构建。
     *
     * @param jobId       本次构建任务 id
     * @param appId       应用 id
     * @param files       白名单工程源码（仅路径与 UTF-8 文本）
     * @param logConsumer 日志行消费者（可为 null）
     * @return 构建结果（ok + 错误摘要/退出码 + 产物文件列表）
     * @throws BusinessException 50014：不可达 / 非 200 / 超时 / 断流 / 产物非法
     */
    public BuildResult build(String jobId, Long appId, List<ProjectCodeStorage.ProjectFile> files,
                             Consumer<String> logConsumer) {
        String url = StrUtil.removeSuffix(builderUrl, "/") + "/build";
        try {
            String body = buildRequestBody(jobId, appId, files);
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream in = response.body();
                 BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                if (response.statusCode() != 200) {
                    String errorBody = reader.lines().limit(10).collect(Collectors.joining(" "));
                    String detail = StrUtil.isBlank(errorBody) ? "" : "：" + truncate(errorBody, 200);
                    throw new BusinessException(ErrorCode.BUILD_SERVICE_ERROR,
                            "构建服务返回异常状态 " + response.statusCode() + detail);
                }
                BuildResult result = null;
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isBlank()) {
                        continue;
                    }
                    JsonNode node;
                    try {
                        node = objectMapper.readTree(line);
                    } catch (Exception e) {
                        log.warn("构建服务返回了非 JSON 行，已忽略: {}", truncate(line, 200));
                        continue;
                    }
                    String type = node.path("type").asText("");
                    if ("log".equals(type)) {
                        String logLine = node.path("line").asText("");
                        if (logConsumer != null) {
                            try {
                                logConsumer.accept(logLine);
                            } catch (Exception e) {
                                log.warn("写入构建日志失败: {}", e.getMessage());
                            }
                        }
                    } else if ("result".equals(type)) {
                        result = parseResult(node);
                    }
                }
                if (result == null) {
                    throw new BusinessException(ErrorCode.BUILD_SERVICE_ERROR, "构建服务连接中断，未收到构建结果");
                }
                return result;
            }
        } catch (BusinessException e) {
            throw e;
        } catch (HttpTimeoutException e) {
            throw new BusinessException(ErrorCode.BUILD_SERVICE_ERROR, "构建服务调用超时");
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.BUILD_SERVICE_ERROR, "构建服务调用失败: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.BUILD_SERVICE_ERROR, "构建服务调用被中断");
        }
    }

    private String buildRequestBody(String jobId, Long appId, List<ProjectCodeStorage.ProjectFile> files)
            throws IOException {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("jobId", jobId);
        root.put("appId", appId);
        ArrayNode arr = root.putArray("files");
        for (ProjectCodeStorage.ProjectFile file : files) {
            ObjectNode node = arr.addObject();
            node.put("path", file.path());
            node.put("content", file.content());
        }
        return objectMapper.writeValueAsString(root);
    }

    /** 解析 result 行：ok + 错误摘要/退出码 + 产物文件（base64 解码，校验数量与总量上限） */
    private BuildResult parseResult(JsonNode node) {
        boolean ok = node.path("ok").asBoolean(false);
        String error = node.hasNonNull("error") ? node.get("error").asText() : null;
        Integer exitCode = node.hasNonNull("exitCode") ? node.get("exitCode").asInt() : null;
        List<DistFile> files = new ArrayList<>();
        if (ok) {
            JsonNode filesNode = node.get("files");
            if (filesNode == null || !filesNode.isArray() || filesNode.isEmpty()) {
                return new BuildResult(false, "构建产物为空", exitCode, files);
            }
            if (filesNode.size() > maxArtifactFiles) {
                throw new BusinessException(ErrorCode.BUILD_SERVICE_ERROR,
                        "构建产物文件数超过上限 " + maxArtifactFiles);
            }
            long totalBytes = 0;
            for (JsonNode fileNode : filesNode) {
                String path = fileNode.hasNonNull("path") ? fileNode.get("path").asText() : null;
                String base64 = fileNode.hasNonNull("contentBase64") ? fileNode.get("contentBase64").asText() : null;
                if (StrUtil.isBlank(path) || base64 == null) {
                    throw new BusinessException(ErrorCode.BUILD_SERVICE_ERROR, "构建产物数据不完整");
                }
                byte[] content;
                try {
                    content = Base64.getDecoder().decode(base64);
                } catch (IllegalArgumentException e) {
                    throw new BusinessException(ErrorCode.BUILD_SERVICE_ERROR, "构建产物编码非法: " + path);
                }
                totalBytes += content.length;
                if (totalBytes > maxArtifactBytes) {
                    throw new BusinessException(ErrorCode.BUILD_SERVICE_ERROR, "构建产物总大小超过上限");
                }
                files.add(new DistFile(path, content));
            }
        }
        return new BuildResult(ok, error, exitCode, files);
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        String oneLine = s.replaceAll("\\s+", " ").trim();
        return oneLine.length() <= max ? oneLine : oneLine.substring(0, max);
    }

    /** 构建产物文件（相对 dist 的路径 + 字节内容） */
    public record DistFile(String path, byte[] content) {
    }

    /** 构建结果（ok=false 时 error/exitCode 有值，files 为空） */
    public record BuildResult(boolean ok, String error, Integer exitCode, List<DistFile> files) {
    }
}
