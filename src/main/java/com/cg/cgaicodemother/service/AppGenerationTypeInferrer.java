package com.cg.cgaicodemother.service;

import cn.hutool.core.util.StrUtil;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 生成形态规则判定器：当前作为 {@link AppGenerationTypeRouter} AI 智能路由的兜底
 * （路由模型未启用、超时、调用失败或输出非法时使用），也可独立按规则分流。
 *
 * <p>规则（自上而下，先命中先返回）：
 * <ol>
 *     <li><b>工程项目（vue）</b>：命中强信号（明确要求 Vue/多页面/路由/管理后台/登录权限等），
 *     或命中 ≥2 个功能模块词（用户管理、订单管理、数据概览等）；</li>
 *     <li><b>多文件（multi）</b>：未命中工程信号，但需求体量较大（去空白后 ≥ {@value #MULTI_PROMPT_LENGTH} 字符）
 *     或明确要求拆分多文件；</li>
 *     <li><b>单文件（single）</b>：其余情况（默认，生成最快）。</li>
 * </ol>
 *
 * <p>纯规则实现：结果确定、零额外调用成本、可单测，作为 AI 路由的确定性兜底。
 */
@Component
public class AppGenerationTypeInferrer {

    /** multi 判定的需求长度阈值（去除首尾空白后的字符数） */
    static final int MULTI_PROMPT_LENGTH = 120;

    /** 模块词命中数达到该值即判定为工程项目（多个管理模块并存） */
    static final int MODULE_HIT_THRESHOLD = 2;

    /**
     * 工程项目强信号（按小写匹配，子串出现即命中）。
     * 显式技术栈 / 多页面路由 / 后台管理系统 / 登录权限 / 会员体系。
     */
    private static final Pattern VUE_SIGNAL = Pattern.compile(
            "vue|vite|工程项目|路由|多页面|多页|"
                    + "后台|管理系统|管理平台|管理面板|控制台|仪表盘|数据看板|数据大屏|工作台|dashboard|admin|"
                    + "登录注册|注册登录|用户登录|登录功能|登录页|权限管理|角色管理|会员系统|会员体系");

    /** 功能模块词：命中 ≥2 个说明需要多模块协作，走工程项目 */
    private static final List<String> MODULE_KEYWORDS = List.of(
            "用户管理", "订单管理", "商品管理", "数据概览", "数据统计", "统计图表",
            "权限", "角色", "评论管理", "内容管理", "库存", "会员管理", "系统设置", "操作日志", "审核");

    /** 显式要求多文件 */
    private static final Pattern MULTI_HINT = Pattern.compile("多文件|拆分文件|文件拆分|分离.{0,4}文件");

    /**
     * 根据用户需求自动判定生成形态。
     *
     * @param initPrompt 用户输入的建站需求（可为空）
     * @return 判定结果，永不为 null；空输入返回 {@link AppGenerationTypeEnum#SINGLE}
     */
    public AppGenerationTypeEnum infer(String initPrompt) {
        if (StrUtil.isBlank(initPrompt)) {
            return AppGenerationTypeEnum.SINGLE;
        }
        String prompt = StrUtil.trim(initPrompt).toLowerCase(Locale.ROOT);
        if (looksLikeProject(prompt)) {
            return AppGenerationTypeEnum.VUE;
        }
        if (looksLikeMulti(prompt)) {
            return AppGenerationTypeEnum.MULTI;
        }
        return AppGenerationTypeEnum.SINGLE;
    }

    /** 是否为工程项目需求：命中强信号，或命中多个功能模块词 */
    private boolean looksLikeProject(String prompt) {
        if (VUE_SIGNAL.matcher(prompt).find()) {
            return true;
        }
        int hits = 0;
        for (String keyword : MODULE_KEYWORDS) {
            if (prompt.contains(keyword) && ++hits >= MODULE_HIT_THRESHOLD) {
                return true;
            }
        }
        return false;
    }

    /** 是否按体量归为多文件：需求较长或明确要求拆分文件 */
    private boolean looksLikeMulti(String prompt) {
        int length = prompt.replaceAll("\\s+", "").length();
        return length >= MULTI_PROMPT_LENGTH || MULTI_HINT.matcher(prompt).find();
    }
}
