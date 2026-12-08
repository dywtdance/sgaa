package org.sgaa.common.html;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class RichTextSanitizerTest {

    @Test
    void keepsAllowedFormatting() {
        String html = "<h2>标题</h2><p><strong>粗</strong><em>斜</em><u>下划线</u></p>"
                + "<blockquote>引用</blockquote><ul><li>一</li></ul><ol><li>二</li></ol><hr>";
        String clean = RichTextSanitizer.sanitize(html);
        for (String tag : List.of("<h2>", "<strong>", "<em>", "<u>", "<blockquote>", "<ul>", "<ol>", "<li>", "<hr>")) {
            assertTrue(clean.contains(tag), tag + " 应保留：" + clean);
        }
    }

    @Test
    void removesScriptsAndEventHandlers() {
        String clean = RichTextSanitizer.sanitize(
                "<p onclick=\"alert(1)\" style=\"color:red\">正文</p><script>alert(2)</script><style>p{}</style>"
                        + "<img src=\"https://img.example.cn/a.jpg\" onerror=\"alert(3)\">");
        assertFalse(clean.contains("onclick"));
        assertFalse(clean.contains("onerror"));
        assertFalse(clean.contains("style"));
        assertFalse(clean.contains("alert"), "script、style 连内容一起去掉：" + clean);
        assertTrue(clean.contains("<p>正文</p>"));
        assertTrue(clean.contains("src=\"https://img.example.cn/a.jpg\""));
    }

    @Test
    void linksOnlyHttpAndAlwaysNewWindow() {
        String clean = RichTextSanitizer.sanitize(
                "<a href=\"javascript:alert(1)\">坏</a><a href=\"https://mp.weixin.qq.com/s/x\">好</a><a href=\"/articles/3\">站内</a>");
        assertFalse(clean.contains("javascript"));
        assertTrue(clean.contains("href=\"https://mp.weixin.qq.com/s/x\""));
        assertTrue(clean.contains("href=\"/articles/3\""), "站内相对地址保留：" + clean);
        assertTrue(clean.contains("target=\"_blank\""));
        assertTrue(clean.contains("rel=\"noopener noreferrer\""));
    }

    @Test
    void imagesMustBeUploadedNotInlined() {
        String clean = RichTextSanitizer.sanitize(
                "<img src=\"data:image/png;base64,AAAA\" alt=\"内嵌\"><img src=\"/uploads/photo/2026/12/a.jpg\" alt=\"上传\">");
        assertFalse(clean.contains("data:"), "不再允许 data: 内嵌图片");
        assertTrue(clean.contains("src=\"/uploads/photo/2026/12/a.jpg\""));
        assertTrue(clean.contains("alt=\"上传\""));
    }

    @Test
    void unknownTagsAreUnwrappedButTextKept() {
        String clean = RichTextSanitizer.sanitize("<section><font color=\"red\">保留文字</font></section><iframe src=\"https://x\"></iframe>");
        assertTrue(clean.contains("保留文字"));
        assertFalse(clean.contains("<section"));
        assertFalse(clean.contains("<font"));
        assertFalse(clean.contains("iframe"));
    }

    @Test
    void sanitizingTwiceIsStable() {
        String once = RichTextSanitizer.sanitize("<p>甲<b>乙</b><a href=\"https://a.cn\">丙</a><img src=\"https://b.cn/1.png\" alt=\"丁\"></p>");
        assertEquals(once, RichTextSanitizer.sanitize(once));
    }

    @Test
    void blankInput() {
        assertEquals("", RichTextSanitizer.sanitize(null));
        assertEquals("", RichTextSanitizer.sanitize("  "));
    }
}
