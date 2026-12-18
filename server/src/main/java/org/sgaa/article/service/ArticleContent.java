package org.sgaa.article.service;

import org.jsoup.Jsoup;
import org.sgaa.common.file.FileStorage;
import org.sgaa.common.file.FileUrlCodec;
import org.sgaa.common.html.RichTextSanitizer;
import org.sgaa.common.text.TextRules;
import org.sgaa.site.entity.UploadFile;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * 文章正文与封面的存取转换（AGENTS.md 3.1，docs/database.md 第 1 节“图片”）。
 *
 * <ul>
 *   <li>保存：先白名单清洗，再把本站图片地址换成 {@code sgaa-file:} 占位符；</li>
 *   <li>输出：先把占位符换回当前的访问地址，再清洗一次（库里的内容即使被绕过写入，也不会原样输出）。</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class ArticleContent {

    private final FileStorage storage;

    /** 保存前：清洗并换成占位符。 */
    public String toStorage(String html) {
        return FileUrlCodec.toPlaceholders(RichTextSanitizer.sanitize(html), storage.urlPrefix());
    }

    /** 输出前：换回完整地址并清洗；库里为空时返回空串。 */
    public String toOutput(String stored) {
        if (stored == null || stored.isEmpty()) {
            return "";
        }
        return RichTextSanitizer.sanitize(FileUrlCodec.fromPlaceholders(stored, storage.urlPrefix()));
    }

    /**
     * 摘要留空时从正文取前若干字：纯文本、合并空白，超出时以省略号结尾。
     *
     * @param html 已清洗的正文
     */
    public static String excerpt(String html, int max) {
        if (html == null || html.isEmpty()) {
            return "";
        }
        String text = Jsoup.parse(html).text().replace('\u00a0', ' ').replaceAll("\\s+", " ").strip();
        if (text.codePointCount(0, text.length()) <= max) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, max - 1)).strip() + "…";
    }

    /** 原图地址；文件不存在时为 null。 */
    public String url(UploadFile file) {
        return file == null ? null : storage.publicUrl(file.getPath());
    }

    /** 缩略图地址，没有缩略图时用原图；文件不存在时为 null。 */
    public String thumbUrl(UploadFile file) {
        if (file == null) {
            return null;
        }
        return TextRules.isBlank(file.getThumbPath()) ? url(file) : storage.publicUrl(file.getThumbPath());
    }
}
