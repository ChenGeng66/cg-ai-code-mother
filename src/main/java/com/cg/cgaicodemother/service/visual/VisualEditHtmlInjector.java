package com.cg.cgaicodemother.service.visual;

import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 可视化编辑脚本 HTML 注入器（方案 21 2.2）：在展示层把选择脚本追加到 HTML 末尾
 * （最后一个 {@code </body>} 前；没有则追加到文档末尾）。
 *
 * <p>只作用于返回给浏览器的内存副本：落盘源码、构建产物 dist、部署产物都不经过这里。
 * 注入以标记 {@code data-cg-ve="1"} 判重，重复调用不会叠加；{@code </script} 统一转义避免截断。
 */
@Component
public class VisualEditHtmlInjector {

    /** 注入脚本标签的判重标记 */
    public static final String MARK = "data-cg-ve=\"1\"";

    /** 允许注入的 HTML 最大字节数（预览服务对超大 HTML 降级原样输出） */
    public static final int MAX_INJECT_BYTES = 2 * 1024 * 1024;

    private static final Pattern CLOSING_SCRIPT = Pattern.compile("(?i)</script");

    private final VisualEditAgentProvider agentProvider;

    public VisualEditHtmlInjector(VisualEditAgentProvider agentProvider) {
        this.agentProvider = agentProvider;
    }

    /**
     * 注入选择脚本（幂等）。
     *
     * @param html 预览 HTML；为 null 时原样返回
     * @return 注入后的 HTML；脚本不可用、已注入或 html 为 null 时原样返回
     */
    public String inject(String html) {
        if (html == null) {
            return null;
        }
        String agent = agentProvider.getScript();
        if (agent == null || agent.isBlank() || html.contains(MARK)) {
            return html;
        }
        String scriptTag = "<script " + MARK + ">" + escapeClosingScript(agent) + "</script>";
        int idx = html.toLowerCase(Locale.ROOT).lastIndexOf("</body>");
        if (idx >= 0) {
            return html.substring(0, idx) + scriptTag + html.substring(idx);
        }
        return html + scriptTag;
    }

    /** 把脚本中的 {@code </script} 转义为 {@code <\/script}，避免提前闭合标签 */
    static String escapeClosingScript(String script) {
        return CLOSING_SCRIPT.matcher(script)
                .replaceAll(Matcher.quoteReplacement("<\\/script"));
    }
}
