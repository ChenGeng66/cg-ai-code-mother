package com.cg.cgaicodemother.service.project;

import com.cg.cgaicodemother.entity.App;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.cg.cgaicodemother.enums.BuildStatusEnum;
import com.cg.cgaicodemother.mapper.AppMapper;
import com.cg.cgaicodemother.service.visual.VisualEditHtmlInjector;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 构建产物预览静态服务（方案 18 5.2.1 / 5.2.2）：独立端口（默认 8125）内置 JDK HttpServer。
 *
 * <p>与主站（8124）及部署（8090）均不同源，不经过 Spring MVC 鉴权链，只认 HMAC 签名 token：
 * <pre>
 *   GET/HEAD /p/{appId}/{token}/{path...}
 *   1) 解析 token（过期/格式非法 → 401）
 *   2) 查库：应用不存在/已删除/非工程项目 → 404
 *   3) 用 DB 当前 buildTime 重算签名并常量时间比较（不匹配 → 401，重建后旧 token 失效）
 *   4) 校验 buildStatus=SUCCESS（否则 403）
 *   5) 只读返回 build/{appId}/dist 内普通文件（路径归一化 + 隐藏/穿越/符号链接拒绝）
 * </pre>
 *
 * <p>只读、不列目录、不记录 token 日志；端口被占用时仅告警不阻断应用启动。
 */
@Slf4j
@Component
public class PreviewHttpServer {

    private static final Map<String, String> CONTENT_TYPES = Map.ofEntries(
            Map.entry("html", "text/html; charset=utf-8"),
            Map.entry("htm", "text/html; charset=utf-8"),
            Map.entry("js", "application/javascript; charset=utf-8"),
            Map.entry("mjs", "application/javascript; charset=utf-8"),
            Map.entry("css", "text/css; charset=utf-8"),
            Map.entry("json", "application/json; charset=utf-8"),
            Map.entry("map", "application/json; charset=utf-8"),
            Map.entry("svg", "image/svg+xml"),
            Map.entry("png", "image/png"),
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("gif", "image/gif"),
            Map.entry("webp", "image/webp"),
            Map.entry("ico", "image/x-icon"),
            Map.entry("woff", "font/woff"),
            Map.entry("woff2", "font/woff2"),
            Map.entry("ttf", "font/ttf"),
            Map.entry("txt", "text/plain; charset=utf-8")
    );

    private final boolean enabled;
    private final int port;
    private final AppMapper appMapper;
    private final PreviewTokenService previewTokenService;
    private final AppBuildStorage appBuildStorage;
    private final VisualEditHtmlInjector visualEditHtmlInjector;

    private HttpServer httpServer;
    private ExecutorService executor;

    public PreviewHttpServer(@Value("${preview.enabled:true}") boolean enabled,
                             @Value("${preview.port:8125}") int port,
                             AppMapper appMapper,
                             PreviewTokenService previewTokenService,
                             AppBuildStorage appBuildStorage,
                             VisualEditHtmlInjector visualEditHtmlInjector) {
        this.enabled = enabled;
        this.port = port;
        this.appMapper = appMapper;
        this.previewTokenService = previewTokenService;
        this.appBuildStorage = appBuildStorage;
        this.visualEditHtmlInjector = visualEditHtmlInjector;
    }

    @PostConstruct
    public void start() {
        if (!enabled) {
            log.info("构建产物预览服务已关闭（preview.enabled=false）");
            return;
        }
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
            server.createContext("/", this::handle);
            AtomicInteger counter = new AtomicInteger();
            this.executor = Executors.newFixedThreadPool(4, r -> {
                Thread t = new Thread(r, "preview-http-" + counter.incrementAndGet());
                t.setDaemon(true);
                return t;
            });
            server.setExecutor(this.executor);
            server.start();
            this.httpServer = server;
            log.info("构建产物预览服务已启动，端口 {}", port);
        } catch (Exception e) {
            // 端口占用等异常仅告警，不阻断主应用启动
            log.warn("构建产物预览服务启动失败（端口 {} 可能被占用），预览功能不可用: {}", port, e.getMessage());
        }
    }

    @PreDestroy
    public void stop() {
        if (httpServer != null) {
            httpServer.stop(0);
            httpServer = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    // ==================== 请求处理 ====================

    private void handle(HttpExchange exchange) {
        boolean head = "HEAD".equalsIgnoreCase(exchange.getRequestMethod());
        try {
            // 工作台以 sandbox iframe 嵌入预览（无 allow-same-origin → 文档为 opaque origin），
            // 构建产物中的 <script type="module" crossorigin> 按 CORS 抓取；需显式放行，否则脚本被拦导致白屏。
            // 访问本身由 URL 中的签名 token 鉴权（且 Referrer-Policy: no-referrer），此处 '*' 不额外暴露资源。
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            String method = exchange.getRequestMethod();
            if (!"GET".equalsIgnoreCase(method) && !head) {
                exchange.getResponseHeaders().set("Allow", "GET, HEAD");
                respondText(exchange, 405, "Method Not Allowed", false);
                return;
            }
            String rawPath = exchange.getRequestURI().getRawPath();
            if (rawPath == null || !rawPath.startsWith("/p/")) {
                respondText(exchange, 404, "Not Found", head);
                return;
            }
            String rest = rawPath.substring(3);
            String[] segments = rest.split("/", -1);
            if (segments.length < 2) {
                respondText(exchange, 404, "Not Found", head);
                return;
            }
            Long appId = parseAppId(segments[0]);
            if (appId == null) {
                respondText(exchange, 404, "Not Found", head);
                return;
            }
            if (segments.length == 2 && !rawPath.endsWith("/")) {
                // 补斜杠：保证页面内 ./assets/xx 相对资源基于 /p/{appId}/{token}/ 解析
                exchange.getResponseHeaders().set("Location", rawPath + "/");
                exchange.sendResponseHeaders(302, -1);
                return;
            }

            PreviewTokenService.TokenPayload payload = previewTokenService.parse(decode(segments[1]));
            if (payload == null) {
                respondText(exchange, 401, "Unauthorized", head);
                return;
            }

            App app = appMapper.selectById(appId);
            if (app == null || isDeleted(app)
                    || !AppGenerationTypeEnum.VUE.getCode().equals(app.getCodeGenType())) {
                respondText(exchange, 404, "Not Found", head);
                return;
            }
            if (app.getBuildTime() == null) {
                respondText(exchange, 403, "Forbidden", head);
                return;
            }
            long buildTimeSeconds = app.getBuildTime().atZone(ZoneId.systemDefault()).toEpochSecond();
            if (!previewTokenService.verifySignature(appId, buildTimeSeconds, payload)) {
                respondText(exchange, 401, "Unauthorized", head);
                return;
            }
            if (!BuildStatusEnum.SUCCESS.matches(app.getBuildStatus())) {
                respondText(exchange, 403, "Forbidden", head);
                return;
            }

            String rel = buildRelativePath(segments);
            Path file;
            try {
                file = appBuildStorage.resolveDistFile(appId, rel);
            } catch (IllegalArgumentException e) {
                respondText(exchange, 404, "Not Found", head);
                return;
            }
            if (!Files.isRegularFile(file) || Files.isSymbolicLink(file)) {
                respondText(exchange, 404, "Not Found", head);
                return;
            }
            long size = Files.size(file);
            Headers headers = exchange.getResponseHeaders();
            String contentType = contentType(rel);
            headers.set("Content-Type", contentType);
            headers.set("Cache-Control", cacheControl(rel));
            headers.set("X-Content-Type-Options", "nosniff");
            headers.set("Referrer-Policy", "no-referrer");

            // HTML 响应：在内存中注入可视化编辑选择脚本（展示层注入；dist / 部署产物不动）
            if (contentType.startsWith("text/html") && size <= VisualEditHtmlInjector.MAX_INJECT_BYTES) {
                byte[] original = Files.readAllBytes(file);
                byte[] body;
                try {
                    String injected = visualEditHtmlInjector.inject(new String(original, StandardCharsets.UTF_8));
                    body = injected.getBytes(StandardCharsets.UTF_8);
                } catch (Exception e) {
                    log.warn("预览 HTML 注入选择脚本失败，返回原始内容 appId={}: {}", appId, e.getMessage());
                    body = original;
                }
                if (head) {
                    headers.set("Content-Length", String.valueOf(body.length));
                    exchange.sendResponseHeaders(200, -1);
                    return;
                }
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
                return;
            }

            if (head) {
                headers.set("Content-Length", String.valueOf(size));
                exchange.sendResponseHeaders(200, -1);
                return;
            }
            if (size == 0) {
                exchange.sendResponseHeaders(200, -1);
                return;
            }
            exchange.sendResponseHeaders(200, size);
            try (InputStream in = Files.newInputStream(file);
                 OutputStream out = exchange.getResponseBody()) {
                in.transferTo(out);
            }
        } catch (Exception e) {
            log.debug("预览请求处理异常: {}", e.getMessage());
            try {
                respondText(exchange, 500, "Internal Server Error", head);
            } catch (Exception ignored) {
                // 连接可能已关闭
            }
        } finally {
            exchange.close();
        }
    }

    /** 从 URL 段还原 dist 内相对路径：空/目录 → index.html */
    private static String buildRelativePath(String[] segments) {
        StringBuilder sb = new StringBuilder();
        for (int i = 2; i < segments.length; i++) {
            String part = decode(segments[i]);
            if (part.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('/');
            }
            sb.append(part);
        }
        String rel = sb.toString();
        if (rel.isEmpty()) {
            return "index.html";
        }
        if (segments.length > 2 && segments[segments.length - 1].isEmpty()) {
            // 以 / 结尾的目录路径按 index.html 处理（不列目录）
            return rel + "/index.html";
        }
        return rel;
    }

    private static String contentType(String rel) {
        int dot = rel.lastIndexOf('.');
        if (dot < 0 || dot == rel.length() - 1) {
            return "application/octet-stream";
        }
        String ext = rel.substring(dot + 1).toLowerCase(Locale.ROOT);
        return CONTENT_TYPES.getOrDefault(ext, "application/octet-stream");
    }

    private static String cacheControl(String rel) {
        if ("index.html".equals(rel)) {
            return "no-cache";
        }
        if (rel.startsWith("assets/")) {
            return "public, max-age=31536000, immutable";
        }
        return "no-cache";
    }

    private static void respondText(HttpExchange exchange, int status, String text, boolean head) throws IOException {
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", "text/plain; charset=utf-8");
        headers.set("X-Content-Type-Options", "nosniff");
        if (head) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private static Long parseAppId(String raw) {
        if (raw == null || raw.isEmpty() || raw.length() > 19) {
            return null;
        }
        for (int i = 0; i < raw.length(); i++) {
            if (!Character.isDigit(raw.charAt(i))) {
                return null;
            }
        }
        try {
            long id = Long.parseLong(raw);
            return id > 0 ? id : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 路径段 URL 解码（保留 + 字符，避免被当作空格） */
    private static String decode(String segment) {
        if (segment == null) {
            return "";
        }
        try {
            return URLDecoder.decode(segment.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    private static boolean isDeleted(App app) {
        return app.getDeleted() != null && app.getDeleted() == 1;
    }
}
