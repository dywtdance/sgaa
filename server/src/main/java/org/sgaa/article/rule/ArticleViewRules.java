package org.sgaa.article.rule;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * 阅读量去重（docs/spec/SPEC.md 4.3 节“阅读量”，docs/database.md 4.4 节）。不依赖 Spring、Redis 和当前时间。
 *
 * <p>原型用浏览器 sessionStorage 记“文章 id | 读者”，关闭标签页前同一读者对同一篇只计一次。正式版在 Redis 里记：
 * <ul>
 *   <li>读者：已登录会员按会员 id（换标签页、换设备也算同一人）；游客按前端为每个标签页生成的随机访问标识
 *       （存在 sessionStorage，关闭标签页即失效，与原型一致）；没有或格式不对时按 IP。</li>
 *   <li>同一读者对同一篇文章 {@link #DEDUPE_TTL} 内只计一次，刷新、返回再进、前进后退都不重复计数。</li>
 *   <li>游客的访问标识由前端生成、可以伪造，所以另按 IP 限量：同一 IP 对同一篇文章 {@link #IP_WINDOW} 内最多计
 *       {@link #IP_LIMIT} 次，挡住脚本刷量，又不至于让同一出口 IP 后面的多位校友（单位、学校网络）只算一次。</li>
 * </ul>
 * Redis 键里只放读者标识的 SHA-256，不放原始 IP 或会员 id。
 */
public final class ArticleViewRules {

    /** 同一读者对同一篇文章的去重时长。 */
    public static final Duration DEDUPE_TTL = Duration.ofHours(12);
    /** 同一 IP 对同一篇文章的计数窗口。 */
    public static final Duration IP_WINDOW = Duration.ofHours(1);
    /** 同一 IP 对同一篇文章在窗口内最多计数次数。 */
    public static final int IP_LIMIT = 30;

    private static final String KEY_PREFIX = "sgaa:article:view:";
    private static final String IP_KEY_PREFIX = "sgaa:article:view-ip:";
    /** 前端用 crypto.randomUUID() 或等长随机串生成：16–64 位字母、数字、连字符或下划线。 */
    private static final Pattern VISITOR_ID = Pattern.compile("^[A-Za-z0-9_-]{16,64}$");

    private ArticleViewRules() {
    }

    public static boolean isValidVisitorId(String visitorId) {
        return visitorId != null && VISITOR_ID.matcher(visitorId).matches();
    }

    /**
     * 读者标识：会员优先，其次游客访问标识，最后 IP。
     *
     * @param memberId  已登录会员 id；游客为 null
     * @param visitorId 前端随请求带来的访问标识，可为 null 或非法值
     * @param ip        请求方 IP
     */
    public static String readerKey(Long memberId, String visitorId, String ip) {
        if (memberId != null) {
            return "m:" + memberId;
        }
        if (isValidVisitorId(visitorId)) {
            return "v:" + visitorId;
        }
        return "ip:" + (ip == null ? "" : ip);
    }

    /** 是否需要按 IP 限量：会员已按 id 去重，不再按 IP 限制。 */
    public static boolean needsIpLimit(String readerKey) {
        return !readerKey.startsWith("m:");
    }

    /** 去重键：{@code sgaa:article:view:<文章 id>:<读者标识的 SHA-256>}。 */
    public static String dedupeKey(long articleId, String readerKey) {
        return KEY_PREFIX + articleId + ":" + sha256(readerKey);
    }

    /** IP 限量计数键：{@code sgaa:article:view-ip:<文章 id>:<IP 的 SHA-256>}。 */
    public static String ipKey(long articleId, String ip) {
        return IP_KEY_PREFIX + articleId + ":" + sha256(ip == null ? "" : ip);
    }

    /** 本次计数后 IP 计数为 {@code count}（含本次）时，是否仍在限额内。 */
    public static boolean withinIpLimit(long count) {
        return count <= IP_LIMIT;
    }

    static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JDK 缺少 SHA-256", e);
        }
    }
}
