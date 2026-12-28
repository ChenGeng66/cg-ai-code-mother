package com.cg.cgaicodemother.service;

import cn.hutool.core.util.StrUtil;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

/**
 * 生成形态智能路由：创建应用时由模型根据用户需求判定 single / multi / vue。
 *
 * <p>实现要点：
 * <ul>
 *     <li>使用独立的轻量非流式模型 bean（{@code routingChatModel}）：低温度、短输出上限（默认 256 token）、
 *     短超时（默认 8s）、关闭思考模式、JSON Mode，一次判定成本约千分之一元级别；</li>
 *     <li>输出强约束为 {"codeGenType":"single|multi|vue","reason":"..."}，解析后必须命中枚举，
 *     否则视为判定失败；</li>
 *     <li>任何异常（超时、网络、输出非法）都回落到 {@link AppGenerationTypeInferrer} 规则判定，
 *     保证建站流程不被路由模型阻塞或失败。</li>
 * </ul>
 */
@Slf4j
@Component
public class AppGenerationTypeRouter {

    /** 判定结果来源 */
    public enum Source {
        /** 模型智能判定 */
        AI,
        /** 规则兜底（未启用 / 调用失败 / 输出非法 / 需求为空） */
        RULE_FALLBACK
    }

    /** 路由结果 */
    public record RouteDecision(AppGenerationTypeEnum type, Source source, String reason) {
    }

    /** 解析后的模型判定 */
    record ParsedDecision(AppGenerationTypeEnum type, String reason) {
    }

    /** 判定理由最大长度（截断保护） */
    private static final int MAX_REASON_LENGTH = 60;

    /** 系统提示词：定义三档边界与判定原则，要求仅输出 JSON */
    static final String SYSTEM_PROMPT = String.join("\n",
            "你是建站平台的需求分流器。请根据用户的建站需求，从下面三种生成方式中选择最合适的一种，只输出一个 JSON 对象，不要输出解释、Markdown 或代码块。",
            "",
            "三种生成方式：",
            "1. single（单文件）：简单的单页应用，一个 index.html 内联 CSS/JS 即可完成；如倒计时、计算器、单页展示卡片、极简宣传页、小型表单或小游戏等单一功能页面。",
            "2. multi（多文件）：功能较完整的静态网站，需要拆分 index.html / style.css / script.js 来组织；如内容较多的落地页、个人主页、产品展示、带表单或列表交互的单页工具等，但没有多页面路由、登录权限、后台管理或多个业务模块。",
            "3. vue（Vue3 工程项目）：明确需要 Vue/Vite、多页面路由、后台管理、数据看板、登录注册与权限，或包含多个业务模块的完整应用（如用户管理、订单管理、商品管理、数据统计、审核等）。",
            "",
            "判定原则：",
            "- 出现多页面、路由、后台/管理/控制台/看板/工作台、登录权限、多个管理模块，或明确提到 Vue/Vite -> vue；",
            "- 需求较长、内容较多或明确要求拆分文件，但仍是单页静态站 -> multi；",
            "- 其余简单需求 -> single；",
            "- 不确定时倾向选择能完成需求的较小档位（single 优于 multi，multi 优于 vue）。",
            "",
            "示例：",
            "- \"做一个番茄钟计时器\" -> {\"codeGenType\":\"single\",\"reason\":\"单一功能的简单单页工具\"}",
            "- \"做一个咖啡店品牌官网，包含首屏、菜单展示、门店环境、顾客评价和预约表单\" -> {\"codeGenType\":\"multi\",\"reason\":\"内容较多需拆分样式与脚本的静态展示站\"}",
            "- \"做一个后台管理系统，包含登录、用户管理、订单管理和销售数据看板\" -> {\"codeGenType\":\"vue\",\"reason\":\"含后台管理、多模块与登录权限\"}",
            "",
            "输出格式必须是合法 JSON 对象，字段如下：",
            "{\"codeGenType\":\"single|multi|vue\",\"reason\":\"不超过30字的判定理由\"}");

    private final Function<String, String> modelCaller;
    private final AppGenerationTypeInferrer fallbackInferrer;
    private final ObjectMapper objectMapper;
    private final boolean enabled;
    private final int maxPromptChars;

    @Autowired
    public AppGenerationTypeRouter(@Qualifier("routingChatModel") ChatModel routingChatModel,
                                   AppGenerationTypeInferrer fallbackInferrer,
                                   ObjectMapper objectMapper,
                                   @Value("${ai.routing.enabled:true}") boolean enabled,
                                   @Value("${ai.routing.max-prompt-chars:2000}") int maxPromptChars) {
        this(prompt -> {
            ChatResponse response = routingChatModel.chat(List.of(
                    SystemMessage.from(SYSTEM_PROMPT),
                    UserMessage.from(buildUserPrompt(prompt))));
            if (response == null || response.aiMessage() == null) {
                return null;
            }
            return response.aiMessage().text();
        }, fallbackInferrer, objectMapper, enabled, maxPromptChars);
    }

    /** 包级构造：便于单测注入替身调用，不启动真实模型 */
    AppGenerationTypeRouter(Function<String, String> modelCaller,
                            AppGenerationTypeInferrer fallbackInferrer,
                            ObjectMapper objectMapper,
                            boolean enabled,
                            int maxPromptChars) {
        this.modelCaller = modelCaller;
        this.fallbackInferrer = fallbackInferrer;
        this.objectMapper = objectMapper;
        this.enabled = enabled;
        this.maxPromptChars = maxPromptChars <= 0 ? 2000 : maxPromptChars;
    }

    /**
     * 判定生成形态：优先模型判定，失败自动回退规则。
     *
     * @param initPrompt 用户建站需求
     * @return 永不为 null 的判定结果
     */
    public RouteDecision route(String initPrompt) {
        if (!enabled) {
            return fallback(initPrompt, "AI 路由未启用");
        }
        if (StrUtil.isBlank(initPrompt)) {
            return new RouteDecision(AppGenerationTypeEnum.SINGLE, Source.RULE_FALLBACK, "需求为空");
        }
        String clipped = clipPrompt(initPrompt.trim());
        long startNanos = System.nanoTime();
        try {
            String raw = modelCaller.apply(clipped);
            long costMs = (System.nanoTime() - startNanos) / 1_000_000;
            Optional<ParsedDecision> parsed = parseDecision(raw, objectMapper);
            if (parsed.isPresent()) {
                ParsedDecision decision = parsed.get();
                log.info("AI 智能路由判定为 {}（{}ms），理由：{}",
                        decision.type().getCode(), costMs, decision.reason());
                return new RouteDecision(decision.type(), Source.AI, decision.reason());
            }
            log.warn("AI 智能路由输出无法解析（{}ms），回退规则判定。raw={}",
                    costMs, StrUtil.subPre(String.valueOf(raw), 300));
        } catch (Exception e) {
            long costMs = (System.nanoTime() - startNanos) / 1_000_000;
            log.warn("AI 智能路由调用失败（{}ms），回退规则判定：{}", costMs, e.toString());
        }
        return fallback(initPrompt, "AI 路由不可用");
    }

    private RouteDecision fallback(String initPrompt, String why) {
        AppGenerationTypeEnum type = fallbackInferrer.infer(initPrompt);
        log.info("规则兜底判定生成形态为 {}（原因：{}）", type.getCode(), why);
        return new RouteDecision(type, Source.RULE_FALLBACK, why);
    }

    /** 超长需求截断，控制路由输入 token 成本 */
    String clipPrompt(String prompt) {
        return prompt.length() <= maxPromptChars ? prompt : prompt.substring(0, maxPromptChars);
    }

    /** 用户消息：嵌入需求原文并重申输出格式（JSON 模式要求提示词中出现 json 字样） */
    static String buildUserPrompt(String prompt) {
        return "用户建站需求：\n" + prompt
                + "\n\n请判断最合适的生成方式，只输出 JSON 对象，格式："
                + "{\"codeGenType\":\"single|multi|vue\",\"reason\":\"不超过30字的理由\"}";
    }

    /**
     * 解析模型输出：兼容 Markdown 代码块包裹，仅接受合法枚举值；任何异常一律返回 empty。
     */
    static Optional<ParsedDecision> parseDecision(String raw, ObjectMapper objectMapper) {
        if (StrUtil.isBlank(raw)) {
            return Optional.empty();
        }
        String text = raw.trim();
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return Optional.empty();
        }
        try {
            JsonNode node = objectMapper.readTree(text.substring(start, end + 1));
            if (node == null || !node.isObject()) {
                return Optional.empty();
            }
            String code = node.path("codeGenType").asText("").trim().toLowerCase(Locale.ROOT);
            AppGenerationTypeEnum type = AppGenerationTypeEnum.of(code);
            if (type == null) {
                return Optional.empty();
            }
            String reason = node.path("reason").asText("").trim();
            if (reason.length() > MAX_REASON_LENGTH) {
                reason = reason.substring(0, MAX_REASON_LENGTH);
            }
            return Optional.of(new ParsedDecision(type, reason));
        } catch (Exception e) {
            return Optional.empty();
        }
    }
}
