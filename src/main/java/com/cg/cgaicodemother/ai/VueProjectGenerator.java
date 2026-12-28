package com.cg.cgaicodemother.ai;

import dev.langchain4j.service.TokenStream;
import dev.langchain4j.service.UserMessage;

/**
 * 工程项目工具调用 Agent 接口（方案 18 3.3.2）。
 *
 * <p>不使用单例 {@code @AiService}：文件工具需要绑定"本次请求的临时工作目录 + 轨迹列表"，
 * 属于请求级状态；由 {@code ProjectGenerationService} 每次请求通过 {@code AiServices.builder} 组装，
 * 系统提示词也由 builder 统一通过 {@code systemMessage} 注入，本接口不声明 {@code @SystemMessage}。
 */
public interface VueProjectGenerator {

    /**
     * 执行一轮工程项目生成/修改指令，返回流式 token 句柄（内部自动完成多步工具调用循环）。
     *
     * @param instruction 本轮指令（含用户需求 / 历史记忆 / 校验修复提示）
     * @return 流式句柄
     */
    TokenStream generate(@UserMessage String instruction);
}
