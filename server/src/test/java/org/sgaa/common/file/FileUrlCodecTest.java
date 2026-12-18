package org.sgaa.common.file;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FileUrlCodecTest {

    private static final String LOCAL = "/uploads";
    private static final String COS = "https://img.example.cn";

    @Test
    void ownImagesBecomePlaceholders() {
        String html = "<p>图</p><img src=\"/uploads/photo/2026/12/a1.jpg\" alt=\"甲\"><img alt=\"乙\" src=\"/uploads/article_content/2026/12/b2.png\">";
        assertEquals("<p>图</p><img src=\"sgaa-file:photo/2026/12/a1.jpg\" alt=\"甲\"><img alt=\"乙\" src=\"sgaa-file:article_content/2026/12/b2.png\">",
                FileUrlCodec.toPlaceholders(html, LOCAL));
    }

    @Test
    void placeholderPathsListsEveryInlineFileOnce() {
        String html = "<img src=\"sgaa-file:article_content/2026/12/a.png\"><p>x</p>"
                + "<img alt=\"b\" src=\"sgaa-file:photo/2026/12/b.jpg\"><img src=\"sgaa-file:article_content/2026/12/a.png\">"
                + "<img src=\"https://other.cn/c.png\"><a href=\"sgaa-file:article_content/2026/12/d.png\">链接</a>";
        assertEquals(java.util.List.of("article_content/2026/12/a.png", "photo/2026/12/b.jpg"),
                java.util.List.copyOf(FileUrlCodec.placeholderPaths(html)));
        assertTrue(FileUrlCodec.placeholderPaths(null).isEmpty());
        assertTrue(FileUrlCodec.placeholderPaths("<p>无图</p>").isEmpty());
    }

    @Test
    void externalImagesAndLinksUntouched() {
        String html = "<img src=\"https://other.cn/uploads/photo/2026/12/a.jpg\"><a href=\"/uploads/photo/2026/12/a.jpg\">链接</a>";
        assertEquals(html, FileUrlCodec.toPlaceholders(html, LOCAL));
    }

    @Test
    void roundTripAcrossStorageSwitch() {
        String saved = FileUrlCodec.toPlaceholders("<img src=\"/uploads/photo/2026/12/a1.jpg\">", LOCAL);
        assertEquals("<img src=\"sgaa-file:photo/2026/12/a1.jpg\">", saved);
        assertEquals("<img src=\"/uploads/photo/2026/12/a1.jpg\">", FileUrlCodec.fromPlaceholders(saved, LOCAL));
        assertEquals("<img src=\"https://img.example.cn/photo/2026/12/a1.jpg\">", FileUrlCodec.fromPlaceholders(saved, COS),
                "迁到 COS 后只换前缀，数据库内容不变");
        assertEquals(saved, FileUrlCodec.toPlaceholders(FileUrlCodec.fromPlaceholders(saved, COS), COS + "/"), "前缀末尾斜杠可有可无");
    }

    @Test
    void unsafePathsAreNeverExpanded() {
        String out = FileUrlCodec.fromPlaceholders("<img src=\"sgaa-file:../../etc/passwd\">", LOCAL);
        assertFalse(out.contains("passwd"));
        assertTrue(out.contains("src=\"\""));
        String in = "<img src=\"/uploads/photo/../../x.jpg\">";
        assertEquals(in, FileUrlCodec.toPlaceholders(in, LOCAL), "不合法的路径不转成占位符");
    }

    @Test
    void nullAndEmpty() {
        assertEquals(null, FileUrlCodec.toPlaceholders(null, LOCAL));
        assertEquals("", FileUrlCodec.fromPlaceholders("", LOCAL));
    }
}
