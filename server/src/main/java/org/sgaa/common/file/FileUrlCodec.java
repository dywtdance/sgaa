package org.sgaa.common.file;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 富文本里本站图片地址与存储路径的互换（docs/database.md 第 1 节“图片”）。
 *
 * <p>数据库里只存 {@code <img src="sgaa-file:photo/2026/12/a.jpg">}，不存完整网址；
 * 从测试服务器迁到 COS、换域名时，只改配置里的访问前缀，数据库不用改。
 *
 * <ul>
 *   <li>保存：先 {@code RichTextSanitizer.sanitize}，再 {@link #toPlaceholders}。</li>
 *   <li>输出：先 {@link #fromPlaceholders}，再 {@code RichTextSanitizer.sanitize}。</li>
 * </ul>
 * 只处理 img 的 src，且只认双引号（清洗后的 HTML 属性一律是双引号）；不是本站前缀的图片地址保持不变。
 */
public final class FileUrlCodec {

    public static final String SCHEME = "sgaa-file:";

    private static final Pattern PLACEHOLDER = Pattern.compile("(<img\\b[^>]*?\\bsrc=\")" + Pattern.quote(SCHEME) + "([^\"]+)\"");

    private FileUrlCodec() {
    }

    /**
     * 把以 {@code urlPrefix + "/"} 开头的图片地址换成占位符。
     *
     * @param urlPrefix 访问前缀，如 {@code /uploads} 或 {@code https://img.example.cn}，末尾不带斜杠
     */
    public static String toPlaceholders(String html, String urlPrefix) {
        if (html == null || html.isEmpty()) {
            return html;
        }
        Pattern own = Pattern.compile("(<img\\b[^>]*?\\bsrc=\")" + Pattern.quote(trimSlash(urlPrefix) + "/") + "([^\"]+)\"");
        Matcher m = own.matcher(html);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String path = m.group(2);
            String replacement = StoragePaths.isSafe(path) ? m.group(1) + SCHEME + path + "\"" : m.group(0);
            m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** 把占位符换回完整访问地址；路径不合法的占位符整段去掉 src，交给后续清洗删除。 */
    public static String fromPlaceholders(String html, String urlPrefix) {
        if (html == null || html.isEmpty()) {
            return html;
        }
        String prefix = trimSlash(urlPrefix);
        Matcher m = PLACEHOLDER.matcher(html);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String path = m.group(2);
            String replacement = StoragePaths.isSafe(path) ? m.group(1) + prefix + "/" + path + "\"" : m.group(1) + "\"";
            m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** 富文本里全部占位符引用的存储路径（去重、保持出现顺序），保存前用来核对文件确实存在且用途相符。 */
    public static Set<String> placeholderPaths(String html) {
        Set<String> paths = new LinkedHashSet<>();
        if (html == null || html.isEmpty()) {
            return paths;
        }
        Matcher m = PLACEHOLDER.matcher(html);
        while (m.find()) {
            paths.add(m.group(2));
        }
        return paths;
    }

    private static String trimSlash(String prefix) {
        if (prefix == null) {
            return "";
        }
        return prefix.endsWith("/") ? prefix.substring(0, prefix.length() - 1) : prefix;
    }
}
