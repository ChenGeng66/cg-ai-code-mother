package com.cg.cgaicodemother.service;

import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppGenerationTypeRouterTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AppGenerationTypeInferrer inferrer = new AppGenerationTypeInferrer();

    private AppGenerationTypeRouter routerReturning(String raw) {
        return new AppGenerationTypeRouter(prompt -> raw, inferrer, objectMapper, true, 2000);
    }

    @Test
    void aiDecisionParsesTypeAndReasonFromMarkdownWrappedJson() {
        String raw = "```json\n{\"codeGenType\":\"vue\",\"reason\":\"包含后台管理与多模块\"}\n```";
        AppGenerationTypeRouter.RouteDecision decision = routerReturning(raw).route("做一个后台管理系统");

        assertEquals(AppGenerationTypeEnum.VUE, decision.type());
        assertEquals(AppGenerationTypeRouter.Source.AI, decision.source());
        assertEquals("包含后台管理与多模块", decision.reason());
    }

    @Test
    void aiDecisionAcceptsCaseAndWhitespaceVariants() {
        String raw = "  {\"codeGenType\":\" Vue \",\"reason\":\" 多页面路由 \"}  ";
        AppGenerationTypeRouter.RouteDecision decision = routerReturning(raw).route("做一个多页面网站");

        assertEquals(AppGenerationTypeEnum.VUE, decision.type());
        assertEquals(AppGenerationTypeRouter.Source.AI, decision.source());
        assertEquals("多页面路由", decision.reason());
    }

    @Test
    void aiReasonIsTruncated() {
        String longReason = "理".repeat(100);
        String raw = "{\"codeGenType\":\"single\",\"reason\":\"" + longReason + "\"}";
        AppGenerationTypeRouter.RouteDecision decision = routerReturning(raw).route("做一个倒计时");

        assertEquals(AppGenerationTypeEnum.SINGLE, decision.type());
        assertEquals(60, decision.reason().length());
    }

    @Test
    void invalidOutputFallsBackToRuleInference() {
        String longPrompt = "温馨咖啡店品牌宣传页展示招牌饮品与门店环境并提供预约表单".repeat(5);
        AppGenerationTypeRouter.RouteDecision decision = routerReturning("我不知道该选哪个").route(longPrompt);

        assertEquals(AppGenerationTypeEnum.MULTI, decision.type());
        assertEquals(AppGenerationTypeRouter.Source.RULE_FALLBACK, decision.source());
    }

    @Test
    void unknownEnumValueFallsBackToRuleInference() {
        String raw = "{\"codeGenType\":\"website\",\"reason\":\"未知类型\"}";
        AppGenerationTypeRouter.RouteDecision decision = routerReturning(raw).route("做一个后台管理系统");

        assertEquals(AppGenerationTypeEnum.VUE, decision.type());
        assertEquals(AppGenerationTypeRouter.Source.RULE_FALLBACK, decision.source());
    }

    @Test
    void modelExceptionFallsBackToRuleInference() {
        AppGenerationTypeRouter router = new AppGenerationTypeRouter(prompt -> {
            throw new RuntimeException("timeout");
        }, inferrer, objectMapper, true, 2000);

        AppGenerationTypeRouter.RouteDecision decision = router.route("做一个待办清单");

        assertEquals(AppGenerationTypeEnum.SINGLE, decision.type());
        assertEquals(AppGenerationTypeRouter.Source.RULE_FALLBACK, decision.source());
    }

    @Test
    void blankPromptSkipsModelCall() {
        AtomicBoolean called = new AtomicBoolean(false);
        AppGenerationTypeRouter router = new AppGenerationTypeRouter(prompt -> {
            called.set(true);
            return "{\"codeGenType\":\"vue\",\"reason\":\"x\"}";
        }, inferrer, objectMapper, true, 2000);

        AppGenerationTypeRouter.RouteDecision decision = router.route("   ");

        assertEquals(AppGenerationTypeEnum.SINGLE, decision.type());
        assertEquals(AppGenerationTypeRouter.Source.RULE_FALLBACK, decision.source());
        assertFalse(called.get());
    }

    @Test
    void disabledRouterSkipsModelCall() {
        AtomicBoolean called = new AtomicBoolean(false);
        AppGenerationTypeRouter router = new AppGenerationTypeRouter(prompt -> {
            called.set(true);
            return "{\"codeGenType\":\"single\",\"reason\":\"x\"}";
        }, inferrer, objectMapper, false, 2000);
        String longPrompt = "温馨咖啡店品牌宣传页展示招牌饮品与门店环境并提供预约表单".repeat(5);

        AppGenerationTypeRouter.RouteDecision decision = router.route(longPrompt);

        assertEquals(AppGenerationTypeEnum.MULTI, decision.type());
        assertEquals(AppGenerationTypeRouter.Source.RULE_FALLBACK, decision.source());
        assertFalse(called.get());
    }

    @Test
    void promptIsClippedForCostControl() {
        AtomicReference<String> captured = new AtomicReference<>();
        AppGenerationTypeRouter router = new AppGenerationTypeRouter(prompt -> {
            captured.set(prompt);
            return "{\"codeGenType\":\"single\",\"reason\":\"简单页面\"}";
        }, inferrer, objectMapper, true, 12);

        router.route("这是一个很长的需求，需要被截断以控制路由成本");

        assertEquals(12, captured.get().length());
    }

    @Test
    void promptTemplateRequiresJsonOutput() {
        String userPrompt = AppGenerationTypeRouter.buildUserPrompt("做一个倒计时");

        assertTrue(userPrompt.contains("做一个倒计时"));
        assertTrue(userPrompt.contains("JSON"));
        assertTrue(userPrompt.contains("single|multi|vue"));
        assertTrue(AppGenerationTypeRouter.SYSTEM_PROMPT.contains("vue"));
        assertTrue(AppGenerationTypeRouter.SYSTEM_PROMPT.contains("JSON"));
    }
}
