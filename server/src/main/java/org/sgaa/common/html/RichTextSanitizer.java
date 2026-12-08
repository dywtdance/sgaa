package org.sgaa.common.html;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;

/**
 * 富文本白名单清洗，对应原型 sanitizeRichHtml（AGENTS.md 第 3 节第 1 条）。文章、活动详情的 HTML 在
 * <b>保存前和输出前</b>各清洗一次。
 *
 * <p>白名单与原型一致：p、br、h2–h4、strong、b、em、i、u、blockquote、ul、ol、li、hr、a、img、code、pre、div、span。
 * <ul>
 *   <li>a：只保留 href，且只允许 http/https 或站内相对地址；一律加 target="_blank" rel="noopener noreferrer"。</li>
 *   <li>img：只保留 src、alt；src 只允许 http/https 或站内相对地址。<b>与原型不同</b>：不再允许 data: 内嵌图片，
 *       图片必须先上传。</li>
 *   <li>其他属性（style、class、on* 事件等）全部去掉；不在白名单的标签去掉但保留其中文字；script、style 连内容一起去掉。</li>
 * </ul>
 * 清洗结果是稳定的：对已清洗的内容再清洗一次，结果不变。
 */
public final class RichTextSanitizer {

    /** 只用来把站内相对地址解析成绝对地址以便检查协议；输出时保留原来的相对地址。 */
    private static final String RESOLVE_BASE = "https://sgaa.invalid/";

    private static final Safelist SAFELIST = new Safelist()
            .addTags("p", "br", "h2", "h3", "h4", "strong", "b", "em", "i", "u", "blockquote",
                    "ul", "ol", "li", "hr", "a", "img", "code", "pre", "div", "span")
            .addAttributes("a", "href")
            .addAttributes("img", "src", "alt")
            .addProtocols("a", "href", "http", "https")
            .addProtocols("img", "src", "http", "https")
            .addEnforcedAttribute("a", "target", "_blank")
            .addEnforcedAttribute("a", "rel", "noopener noreferrer")
            .preserveRelativeLinks(true);

    private static final Document.OutputSettings OUTPUT = new Document.OutputSettings().prettyPrint(false);

    private RichTextSanitizer() {
    }

    /** null 或空白返回空串。 */
    public static String sanitize(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        return Jsoup.clean(html, RESOLVE_BASE, SAFELIST, OUTPUT);
    }
}
