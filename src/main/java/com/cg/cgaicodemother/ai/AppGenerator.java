package com.cg.cgaicodemother.ai;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.TokenStream;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import dev.langchain4j.service.spring.AiService;
import dev.langchain4j.service.spring.AiServiceWiringMode;

/**
 * AI 应用生成器：声明式 AI Service，与大模型对话的核心入口。
 *
 * <p>按生成模式绑定两份系统提示词：
 * <ul>
 *   <li>single：{@code prompts/app-generator-single-system.txt}，只输出 index.html（CSS/JS 内联）</li>
 *   <li>multi：{@code prompts/app-generator-multi-system.txt}，输出 index.html + style.css + script.js</li>
 * </ul>
 * 模式由创建应用时的智能路由（{@code AppGenerationTypeRouter}，AI 判定 + 规则回退）确定，
 * 调用方按确定的形态选择 generateSingle / generateMulti 对应的提示词。
 *
 * <p>返回 {@link TokenStream} 以获取流式 token；完整文本在结束回调里做结构化解析（见方案 05 第四、六章）。
 *
 * <p>使用 {@code wiringMode = EXPLICIT} 显式绑定 {@link
 * com.cg.cgaicodemother.config.AiConfig#streamingChatModel()} 构建的 bean：
 * 默认 AUTOMATIC 会自动装配上下文所有组件，与手动指定 bean 名冲突，故必须 EXPLICIT。
 */
@AiService(
        wiringMode = AiServiceWiringMode.EXPLICIT,
        streamingChatModel = "streamingChatModel"
)
public interface AppGenerator {

    /**
     * 创建应用（single 模式）：根据用户需求生成单个 HTML 文件。
     *
     * @param requirement 用户自然语言需求
     * @return 流式 token 句柄
     */
    @SystemMessage(fromResource = "prompts/app-generator-single-system.txt")
    @UserMessage("""
            用户需求：{{requirement}}

            请严格按系统提示约定的 JSON Schema 输出合法 JSON，不要输出任何解释文字或 Markdown 代码块。
            """)
    TokenStream generateSingle(@V("requirement") String requirement);

    /**
     * 创建应用（multi 模式）：根据用户需求生成 index.html / style.css / script.js 三个文件。
     *
     * @param requirement 用户自然语言需求
     * @return 流式 token 句柄
     */
    @SystemMessage(fromResource = "prompts/app-generator-multi-system.txt")
    @UserMessage("""
            用户需求：{{requirement}}

            请严格按系统提示约定的 JSON Schema 输出合法 JSON，不要输出任何解释文字或 Markdown 代码块。
            """)
    TokenStream generateMulti(@V("requirement") String requirement);

    /**
     * 继续修改（single 模式）：在已有单个 HTML 基础上按修改需求重新生成完整代码。
     *
     * @param currentCode    当前应用代码（JSON 文件数组）
     * @param memory         历史对话记忆（最近成功轮次摘要，无历史时为占位文案）
     * @param selectionBlock 选中元素上下文块（可视化修改；普通修改为空串）
     * @param requirement    本次修改需求
     * @return 流式 token 句柄
     */
    @SystemMessage(fromResource = "prompts/app-generator-single-system.txt")
    @UserMessage("""
            当前应用代码（JSON 文件数组）：
            {{currentCode}}

            历史对话记忆（此前成功轮次，按时间从早到晚；仅用于理解迭代意图，若与当前代码或本次修改需求冲突，以当前代码和本次修改需求为准）：
            {{memory}}{{selectionBlock}}

            本次修改需求：{{requirement}}

            请在当前代码基础上修改，输出修改后的完整代码（不是增量补丁），并严格按系统提示约定的 JSON Schema 输出合法 JSON。
            """)
    TokenStream modifySingle(@V("currentCode") String currentCode,
                             @V("memory") String memory,
                             @V("selectionBlock") String selectionBlock,
                             @V("requirement") String requirement);

    /**
     * 继续修改（multi 模式）：在已有三文件基础上按修改需求重新生成完整代码。
     *
     * @param currentCode    当前应用代码（JSON 文件数组）
     * @param memory         历史对话记忆（最近成功轮次摘要，无历史时为占位文案）
     * @param selectionBlock 选中元素上下文块（可视化修改；普通修改为空串）
     * @param requirement    本次修改需求
     * @return 流式 token 句柄
     */
    @SystemMessage(fromResource = "prompts/app-generator-multi-system.txt")
    @UserMessage("""
            当前应用代码（JSON 文件数组）：
            {{currentCode}}

            历史对话记忆（此前成功轮次，按时间从早到晚；仅用于理解迭代意图，若与当前代码或本次修改需求冲突，以当前代码和本次修改需求为准）：
            {{memory}}{{selectionBlock}}

            本次修改需求：{{requirement}}

            请在当前代码基础上修改，输出修改后的完整代码（不是增量补丁），并严格按系统提示约定的 JSON Schema 输出合法 JSON。
            """)
    TokenStream modifyMulti(@V("currentCode") String currentCode,
                            @V("memory") String memory,
                            @V("selectionBlock") String selectionBlock,
                            @V("requirement") String requirement);
}
