package com.cg.cgaicodemother.service.visual;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 可视化编辑 HTML 注入器单测（方案 21 2.2 / 5.4）：
 * 注入位置、幂等、空值 / 不可用降级与脚本闭合转义。
 */
class VisualEditHtmlInjectorTest {

    private static VisualEditHtmlInjector injectorWith(String script) {
        VisualEditAgentProvider provider = new VisualEditAgentProvider() {
            @Override
            public String getScript() {
                return script;
            }
        };
        return new VisualEditHtmlInjector(provider);
    }

    @Test
    void injectBeforeLastBodyClose() {
        VisualEditHtmlInjector injector = injectorWith("console.log('ve');");
        String html = "<html><body><div>app</div></body></html>";
        String out = injector.inject(html);
        assertTrue(out.contains("<script " + VisualEditHtmlInjector.MARK + ">console.log('ve');</script></body></html>"));
        assertTrue(out.startsWith("<html><body><div>app</div>"));
    }

    @Test
    void injectBeforeLastBodyTagWhenMultipleExist() {
        VisualEditHtmlInjector injector = injectorWith("var a=1;");
        String html = "<html><body><script>var s='</body>';</script></body></html>";
        String out = injector.inject(html);
        // 应插在最后一个 </body> 前
        int markIdx = out.indexOf(VisualEditHtmlInjector.MARK);
        int lastBodyIdx = out.toLowerCase().lastIndexOf("</body>");
        assertTrue(markIdx > 0);
        assertTrue(out.indexOf("</body></html>") > markIdx);
        assertTrue(lastBodyIdx > markIdx);
    }

    @Test
    void appendAtEndWhenNoBodyClose() {
        VisualEditHtmlInjector injector = injectorWith("var a=1;");
        String html = "<div>fragment</div>";
        assertEquals(html + "<script " + VisualEditHtmlInjector.MARK + ">var a=1;</script>", injector.inject(html));
    }

    @Test
    void nullHtmlReturnedAsNull() {
        assertNull(injectorWith("var a=1;").inject(null));
    }

    @Test
    void blankScriptLeavesHtmlUnchanged() {
        String html = "<html><body>x</body></html>";
        assertEquals(html, injectorWith("   ").inject(html));
        assertEquals(html, injectorWith(null).inject(html));
    }

    @Test
    void idempotentWhenMarkAlreadyPresent() {
        VisualEditHtmlInjector injector = injectorWith("var a=1;");
        String html = "<html><body>x</body></html>";
        String once = injector.inject(html);
        String twice = injector.inject(once);
        assertEquals(once, twice);
        assertEquals(once.indexOf(VisualEditHtmlInjector.MARK), twice.indexOf(VisualEditHtmlInjector.MARK));
    }

    @Test
    void closingScriptTagIsEscaped() {
        VisualEditHtmlInjector injector = injectorWith("var s = '</script><b>x</b>';");
        String out = injector.inject("<html><body></body></html>");
        assertFalse(out.contains("'</script><b>"));
        assertTrue(out.contains("<\\/script>"));
        // 注入标签本体仍只闭合一次
        assertTrue(out.endsWith("</script></body></html>"));
    }

    @Test
    void escapeHandlesCaseInsensitiveClosingTag() {
        assertEquals("<\\/script>", VisualEditHtmlInjector.escapeClosingScript("</SCRIPT>"));
        assertEquals("a<\\/script >b", VisualEditHtmlInjector.escapeClosingScript("a</script >b"));
    }

    @Test
    void realAgentScriptLoadsAndInjects() {
        VisualEditAgentProvider provider = new VisualEditAgentProvider();
        String script = provider.getScript();
        assertNotNull(script);
        assertFalse(script.isBlank(), "agent.js 应能从 classpath 加载");
        assertTrue(script.contains("cg-ve-agent"));

        String out = new VisualEditHtmlInjector(provider).inject("<html><body><div>hi</div></body></html>");
        assertTrue(out.contains(VisualEditHtmlInjector.MARK));
        assertTrue(out.endsWith("</script></body></html>"));
        // 注入后仍是一个完整脚本标签，不会出现多余 </script> 截断
        assertTrue(script.contains("cg-ve-host"));
    }
}
