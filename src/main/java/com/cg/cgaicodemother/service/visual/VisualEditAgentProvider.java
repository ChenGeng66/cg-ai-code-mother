package com.cg.cgaicodemother.service.visual;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * 可视化编辑选择脚本（视觉修改方案 3.3）资源提供者：启动时从 classpath 读取
 * {@code visual-edit/agent.js} 并缓存，原生预览与工程项目预览两处注入共用同一份脚本。
 *
 * <p>读取失败仅告警，选择元素功能降级为不可用，不影响预览与普通文字修改主流程。
 */
@Slf4j
@Component
public class VisualEditAgentProvider {

    /** classpath 下的选择脚本路径 */
    private static final String RESOURCE_PATH = "visual-edit/agent.js";

    private final String script;

    public VisualEditAgentProvider() {
        this.script = load();
    }

    public String getScript() {
        return script;
    }

    private static String load() {
        ClassPathResource resource = new ClassPathResource(RESOURCE_PATH);
        try (InputStream in = resource.getInputStream()) {
            String content = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            log.info("可视化编辑 agent 脚本已加载，共 {} 字符", content.length());
            return content;
        } catch (Exception e) {
            log.warn("加载可视化编辑 agent 脚本失败，选择元素功能不可用: {}", e.getMessage());
            return "";
        }
    }
}
