package com.cg.cgaicodemother.service;

import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** AppGenerationTypeInferrer 单元测试：规则边界（工程项目优先 → 多文件体量 → 单文件默认） */
class AppGenerationTypeInferrerTest {

    private final AppGenerationTypeInferrer inferrer = new AppGenerationTypeInferrer();

    @Test
    void blankPromptFallsBackToSingle() {
        assertEquals(AppGenerationTypeEnum.SINGLE, inferrer.infer(null));
        assertEquals(AppGenerationTypeEnum.SINGLE, inferrer.infer(""));
        assertEquals(AppGenerationTypeEnum.SINGLE, inferrer.infer("   "));
    }

    @Test
    void simpleOnePagePromptStaysSingle() {
        assertEquals(AppGenerationTypeEnum.SINGLE,
                inferrer.infer("请创建一个温暖治愈的甜品店官网，包含招牌菜单、营业时间和在线预约表单，界面精致、响应式布局。"));
        assertEquals(AppGenerationTypeEnum.SINGLE,
                inferrer.infer("请创建一个波普风潮牌电商页面，撞色大胆、界面精致、响应式布局，并包含完整可交互的购物车功能。"));
        assertEquals(AppGenerationTypeEnum.SINGLE, inferrer.infer("帮我写个贪吃蛇小游戏"));
    }

    @Test
    void adminConsoleKeywordsRouteToVue() {
        assertEquals(AppGenerationTypeEnum.VUE,
                inferrer.infer("请创建一个电商运营后台，包含数据概览、订单列表和商品管理。"));
        assertEquals(AppGenerationTypeEnum.VUE, inferrer.infer("做一个图书馆管理系统"));
        assertEquals(AppGenerationTypeEnum.VUE, inferrer.infer("给我一个数据看板页面"));
        assertEquals(AppGenerationTypeEnum.VUE, inferrer.infer("帮我做一个学习工作台"));
    }

    @Test
    void explicitTechOrRoutingRoutesToVue() {
        assertEquals(AppGenerationTypeEnum.VUE, inferrer.infer("用 Vue 3 做一个个人博客"));
        assertEquals(AppGenerationTypeEnum.VUE, inferrer.infer("我要多页面的公司官网，带路由切换"));
        assertEquals(AppGenerationTypeEnum.VUE, inferrer.infer("需要用户登录注册和权限管理"));
        assertEquals(AppGenerationTypeEnum.VUE, inferrer.infer("做一个能切换角色的会员系统"));
    }

    @Test
    void multipleModuleKeywordsRouteToVue() {
        assertEquals(AppGenerationTypeEnum.VUE,
                inferrer.infer("做一个应用，包含用户管理、订单管理、商品管理，还要有数据统计。"));
        // 仅命中 1 个模块词且无其他强信号：仍走简洁形态
        assertEquals(AppGenerationTypeEnum.SINGLE, inferrer.infer("给我一个用户管理页面"));
    }

    @Test
    void longRequirementRoutesToMulti() {
        assertMultiByLength(AppGenerationTypeInferrer.MULTI_PROMPT_LENGTH - 1, AppGenerationTypeEnum.SINGLE);
        assertMultiByLength(AppGenerationTypeInferrer.MULTI_PROMPT_LENGTH, AppGenerationTypeEnum.MULTI);
    }

    @Test
    void explicitMultiFileRequestRoutesToMulti() {
        assertEquals(AppGenerationTypeEnum.MULTI, inferrer.infer("请把代码拆分为多文件"));
        assertEquals(AppGenerationTypeEnum.MULTI, inferrer.infer("生成一个多文件页面，样式和脚本分离"));
    }

    @Test
    void whitespaceDoesNotCountTowardsLength() {
        String prompt = "做一个网站" + " ".repeat(200);
        assertEquals(AppGenerationTypeEnum.SINGLE, inferrer.infer(prompt));
    }

    @Test
    void caseInsensitiveEnglishKeywords() {
        assertEquals(AppGenerationTypeEnum.VUE, inferrer.infer("Build a VUE admin dashboard for me"));
        assertEquals(AppGenerationTypeEnum.VUE, inferrer.infer("Please create an ADMIN panel"));
    }

    /** 构造「无强信号、仅长度变化」的需求，验证 MULTI 长度阈值边界 */
    private void assertMultiByLength(int targetLength, AppGenerationTypeEnum expected) {
        String base = "做一个网站";
        String prompt = base + "好".repeat(targetLength - base.length());
        assertEquals(targetLength, prompt.length());
        assertEquals(expected, inferrer.infer(prompt));
    }
}
