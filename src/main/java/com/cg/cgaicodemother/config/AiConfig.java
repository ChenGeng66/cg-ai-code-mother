package com.cg.cgaicodemother.config;

import com.cg.cgaicodemother.ai.dto.GeneratedCodeSchema;
import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.Map;

/**
 * AI 大模型配置：手动构建 DeepSeek 流式模型（OpenAI 兼容协议）。
 *
 * <p>采用手动 @Bean 而非纯 starter 属性配置，是为了精确控制结构化输出（JSON Schema / JSON Mode）、
 * 输出长度上限与关闭思考模式——这些对"生成结果可被程序可靠解析"至关重要（见方案 05 第二、六章）。
 *
 * <p>DeepSeek 关键事实（2026-12 核实）：官方在售模型仅 deepseek-flash（便宜快速，默认）与
 * deepseek-v4-pro（复杂推理更强）；旧名 deepseek-chat / deepseek-reasoner 已下线（兼容路由随时可能停用）。
 * <ul>
 *     <li>官方文档仅承诺 JSON Mode（response_format=json_object）；实测当前网关同样接受
 *         json_schema（strict）并返回合法 JSON，故默认使用 json_schema，可通过
 *         {@code ai.response-format=json_object} 一键回退。</li>
 *     <li>思考模式默认开启，其 reasoning_content 会干扰 JSON 解析，必须显式关闭。</li>
 *     <li>max_tokens 非思考模式默认仅 8K，长 HTML 易被截断；文档取值范围 1 ~ 393216（384K），
 *         这里默认设为 32768，且启动时校验不得超过模型上限。</li>
 *     <li>json_object 模式下若输出无法识别为 JSON，content 会变空，需由上层校验层当失败重试。</li>
 * </ul>
 */
@Configuration
public class AiConfig {

    private static final Logger log = LoggerFactory.getLogger(AiConfig.class);

    /** DeepSeek 文档给定的 max_tokens 上限（384K） */
    private static final int DEEPSEEK_MAX_OUTPUT_TOKENS = 384 * 1024;

    @Value("${ai.api-key:}")
    private String apiKey;

    @Value("${ai.model:deepseek-flash}")
    private String modelName;

    /** 智能路由模型名（创建应用时判定 single/multi/vue，使用便宜快速的模型） */
    @Value("${ai.routing.model:deepseek-flash}")
    private String routingModelName;

    /** 智能路由输出上限（只需要一个枚举加一句短理由） */
    @Value("${ai.routing.max-tokens:256}")
    private Integer routingMaxTokens;

    /** 智能路由单次调用超时（秒），超时后回退规则判定 */
    @Value("${ai.routing.timeout-seconds:8}")
    private Long routingTimeoutSeconds;

    /** 工程项目（Vue 工具调用 Agent）模型名，可与原生生成分开配置 */
    @Value("${ai.project.model:deepseek-flash}")
    private String projectModelName;

    @Value("${ai.base-url:https://api.deepseek.com}")
    private String baseUrl;

    @Value("${ai.max-tokens:32768}")
    private Integer maxTokens;

    @Value("${ai.timeout-seconds:300}")
    private Long timeoutSeconds;

    /** 结构化输出模式：json_schema（默认，严格 Schema）/ json_object（仅保证合法 JSON） */
    @Value("${ai.response-format:json_schema}")
    private String responseFormat;

    /** 工程项目（工具调用）单次模型响应输出上限（方案 18 3.3.1） */
    @Value("${ai.project.max-tokens:16384}")
    private Integer projectMaxTokens;

    /** 工程项目单次模型 HTTP 调用超时（秒） */
    @Value("${ai.project.call-timeout-seconds:120}")
    private Long projectCallTimeoutSeconds;

    /**
     * DeepSeek 流式对话模型 bean。
     *
     * <p>bean 名固定为 "streamingChatModel"，供 {@code @AiService(streamingChatModel="streamingChatModel")}
     * 显式绑定，避免与 starter 自动配置的模型混淆。
     */
    @Bean("streamingChatModel")
    public OpenAiStreamingChatModel streamingChatModel() {
        // max_tokens 防御性校验：防止配置超过模型上限导致请求 400，或过小导致 JSON 被截断
        if (maxTokens == null || maxTokens < 1 || maxTokens > DEEPSEEK_MAX_OUTPUT_TOKENS) {
            throw new IllegalArgumentException("ai.max-tokens 必须在 1 ~ " + DEEPSEEK_MAX_OUTPUT_TOKENS
                    + " 之间（DeepSeek 文档上限 384K），当前值：" + maxTokens);
        }

        boolean useJsonSchema = !"json_object".equalsIgnoreCase(responseFormat);
        ResponseFormat format = useJsonSchema ? GeneratedCodeSchema.responseFormat() : ResponseFormat.JSON;
        log.info("AI 模型初始化：model={}，maxTokens={}，responseFormat={}，timeout={}s",
                modelName, maxTokens, useJsonSchema ? "json_schema(strict)" : "json_object", timeoutSeconds);

        return OpenAiStreamingChatModel.builder()
                .apiKey(apiKey)
                .baseUrl(baseUrl)
                .modelName(modelName)
                .temperature(0.2)
                .maxTokens(maxTokens)
                .timeout(Duration.ofSeconds(timeoutSeconds))
                // 结构化输出：json_schema（带完整字段描述与 enum 约束，strict）或回退 json_object
                .responseFormat(format)
                .strictJsonSchema(useJsonSchema)
                // 关闭思考模式：reasoning token 会混入响应、破坏 JSON 结构
                // DeepSeek OpenAI 格式用 thinking={"type":"disabled"}（经 customParameters 传）
                .customParameters(Map.of("thinking", Map.of("type", "disabled")))
                .logRequests(false)
                .logResponses(false)
                .build();
    }

    /**
     * 生成形态智能路由模型 bean：非流式、JSON Mode、低温度、短输出、短超时，供
     * {@code AppGenerationTypeRouter} 在创建应用时判定 single / multi / vue。
     *
     * <p>与生成模型分离的原因：路由只需要输出一个枚举加一句短理由，用便宜快速的模型且
     * {@code maxRetries(0)} 快速失败（失败后由上层回退规则判定），避免拖慢建站或重试放大耗时。
     */
    @Bean("routingChatModel")
    public OpenAiChatModel routingChatModel() {
        if (routingMaxTokens == null || routingMaxTokens < 16 || routingMaxTokens > 4096) {
            throw new IllegalArgumentException("ai.routing.max-tokens 必须在 16 ~ 4096 之间，当前值：" + routingMaxTokens);
        }
        if (routingTimeoutSeconds == null || routingTimeoutSeconds < 1 || routingTimeoutSeconds > 60) {
            throw new IllegalArgumentException("ai.routing.timeout-seconds 必须在 1 ~ 60 之间，当前值：" + routingTimeoutSeconds);
        }
        log.info("智能路由模型初始化：model={}，maxTokens={}，timeout={}s，responseFormat=json_object，thinking=disabled",
                routingModelName, routingMaxTokens, routingTimeoutSeconds);

        return OpenAiChatModel.builder()
                .apiKey(apiKey)
                .baseUrl(baseUrl)
                .modelName(routingModelName)
                .temperature(0.0)
                .maxTokens(routingMaxTokens)
                .timeout(Duration.ofSeconds(routingTimeoutSeconds))
                // 路由宁可快速失败回退规则，也不在客户端重试拖慢建站
                .maxRetries(0)
                .responseFormat(ResponseFormat.JSON)
                // 关闭思考模式：分类任务不需要思考，开启会显著变慢且增加输出费用
                .customParameters(Map.of("thinking", Map.of("type", "disabled")))
                .logRequests(false)
                .logResponses(false)
                .build();
    }

    /**
     * 工程项目（工具调用 Agent）流式模型 bean（方案 18 3.3.1）。
     *
     * <p>与 {@link #streamingChatModel()} 的差异：
     * <ul>
     *     <li><b>不设置 responseFormat</b>：工具调用使用普通文本 + tools 协议，不能启用 JSON Schema；</li>
     *     <li>{@code parallelToolCalls(false)}：强制工具串行执行，保证 SSE 事件与工具轨迹一一对应；</li>
     *     <li>使用独立的模型名（{@code ai.project.model}）与 maxTokens / timeout 配置，
     *         便于后续单独把工程项目升级到更强的模型而不影响原生生成。</li>
     * </ul>
     * bean 名固定为 "projectStreamingChatModel"，由 ProjectGenerationService 用 @Qualifier 显式注入。
     */
    @Bean("projectStreamingChatModel")
    public OpenAiStreamingChatModel projectStreamingChatModel() {
        if (projectMaxTokens == null || projectMaxTokens < 1 || projectMaxTokens > DEEPSEEK_MAX_OUTPUT_TOKENS) {
            throw new IllegalArgumentException("ai.project.max-tokens 必须在 1 ~ " + DEEPSEEK_MAX_OUTPUT_TOKENS
                    + " 之间（DeepSeek 文档上限 384K），当前值：" + projectMaxTokens);
        }
        log.info("工程项目工具调用模型初始化：model={}，maxTokens={}，callTimeout={}s，parallelToolCalls=false",
                projectModelName, projectMaxTokens, projectCallTimeoutSeconds);

        return OpenAiStreamingChatModel.builder()
                .apiKey(apiKey)
                .baseUrl(baseUrl)
                .modelName(projectModelName)
                .temperature(0.2)
                .maxTokens(projectMaxTokens)
                .timeout(Duration.ofSeconds(projectCallTimeoutSeconds))
                // 工具串行执行：事件与轨迹严格按顺序对应
                .parallelToolCalls(false)
                // 关闭思考模式（同原生模型：经 customParameters 传 thinking={"type":"disabled"}）
                .customParameters(Map.of("thinking", Map.of("type", "disabled")))
                .logRequests(false)
                .logResponses(false)
                .build();
    }
}
