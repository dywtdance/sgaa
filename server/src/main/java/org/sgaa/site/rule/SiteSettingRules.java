package org.sgaa.site.rule;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.sgaa.common.text.TextRules;
import org.sgaa.member.rule.MemberProfileRules;

/**
 * 站点设置与品牌页内容的纯业务规则（SPEC 4.9、4.12；V2 种子骨架）。
 * 不依赖 Spring、数据库和当前时间。
 */
public final class SiteSettingRules {

    public static final String KEY_PROFILE = "site.profile";
    public static final String KEY_BANNER = "home.banner";
    public static final String KEY_BRAND_ABOUT = "brand.about";
    public static final String KEY_BRAND_JOIN = "brand.join";
    public static final String KEY_BRAND_CONTACT = "brand.contact";
    public static final String KEY_ICP = "site.icp";

    public static final String STYLE_TICKER = "ticker";
    public static final String STYLE_BANNER = "banner";
    public static final Set<String> BANNER_STYLES = Set.of(STYLE_TICKER, STYLE_BANNER);

    public static final int SITE_NAME_MAX = 64;
    public static final int SLOGAN_MAX = 120;
    public static final int INTRO_MAX = 500;
    public static final int REVIEW_ETA_MAX = 100;

    public static final int AUTOPLAY_MIN = 2;
    public static final int AUTOPLAY_MAX = 30;
    public static final int HEADLINE_PREFIX_MAX = 40;

    public static final int MISSION_MAX = 1000;
    public static final int ORG_MAX = 50;
    public static final int ORG_NAME_MAX = 40;
    public static final int ORG_DESC_MAX = 200;
    public static final int MILESTONE_MAX = 100;
    public static final int MILESTONE_YEAR_MAX = 20;
    public static final int MILESTONE_TEXT_MAX = 200;

    public static final int JOIN_LIST_MAX = 30;
    public static final int JOIN_ITEM_MAX = 200;

    public static final int CHAPTER_MAX = 50;
    public static final int CHAPTER_NAME_MAX = 40;
    public static final int CHAPTER_CONTACT_MAX = 120;

    public static final int ICP_NUMBER_MAX = 64;
    public static final int ICP_LINK_MAX = 255;
    public static final String ICP_LINK_ERROR = "备案链接需为以 http:// 或 https:// 开头的有效网址";
    /** 工信部 ICP 备案查询网站：页脚的 ICP 备案号须链接到这里（一期需求 5.1）。 */
    public static final String DEFAULT_ICP_LINK = "https://beian.miit.gov.cn/";
    /** 全国互联网安全管理服务平台的备案查询页，后面接备案号里的数字（以平台为备案网站生成的 HTML 为准）。 */
    public static final String PSB_QUERY_PREFIX = "https://beian.mps.gov.cn/#/query/webSearch?code=";
    public static final int PSB_NUMBER_MAX = 64;

    private SiteSettingRules() {
    }

    /** 站点基本信息：站名、口号与简介必填（SPEC 4.12）；秘书处邮箱选填，填了须格式有效。 */
    public static String checkProfile(String siteName, String slogan, String intro, String secretaryEmail,
            String reviewEtaText) {
        int nameLen = TextRules.length(TextRules.trim(siteName));
        if (nameLen == 0) {
            return "请填写网站名称";
        }
        if (nameLen > SITE_NAME_MAX) {
            return "网站名称最多 " + SITE_NAME_MAX + " 个字";
        }
        int sloganLen = TextRules.length(TextRules.trim(slogan));
        if (sloganLen == 0) {
            return "请填写校友会口号";
        }
        if (sloganLen > SLOGAN_MAX) {
            return "校友会口号最多 " + SLOGAN_MAX + " 个字";
        }
        int introLen = TextRules.length(TextRules.trim(intro));
        if (introLen == 0) {
            return "请填写一句话简介";
        }
        if (introLen > INTRO_MAX) {
            return "一句话简介最多 " + INTRO_MAX + " 个字";
        }
        if (!TextRules.isBlank(secretaryEmail)) {
            String emailError = MemberProfileRules.checkEmail(secretaryEmail);
            if (emailError != null) {
                return emailError;
            }
        }
        if (TextRules.length(TextRules.trim(reviewEtaText)) > REVIEW_ETA_MAX) {
            return "预计审核时长最多 " + REVIEW_ETA_MAX + " 个字";
        }
        return null;
    }

    /** 首页轮播配置：样式只能为 ticker 或 banner，轮播间隔 2–30 秒。 */
    public static String checkBanner(String style, Integer autoplaySeconds, String headlinePrefix) {
        String s = TextRules.trim(style);
        if (!BANNER_STYLES.contains(s)) {
            return "首页轮播样式只能为滚动消息条或视觉横幅";
        }
        if (autoplaySeconds == null || autoplaySeconds < AUTOPLAY_MIN || autoplaySeconds > AUTOPLAY_MAX) {
            return "轮播间隔应在 " + AUTOPLAY_MIN + "–" + AUTOPLAY_MAX + " 秒之间";
        }
        if (TextRules.length(TextRules.trim(headlinePrefix)) > HEADLINE_PREFIX_MAX) {
            return "消息条前缀最多 " + HEADLINE_PREFIX_MAX + " 个字";
        }
        return null;
    }

    public static String checkAbout(String mission, List<OrgPair> orgStructure, List<MilestonePair> milestones) {
        if (TextRules.length(TextRules.trim(mission)) > MISSION_MAX) {
            return "校友会使命最多 " + MISSION_MAX + " 个字";
        }
        List<OrgPair> orgs = orgStructure == null ? List.of() : orgStructure;
        if (orgs.size() > ORG_MAX) {
            return "组织架构最多 " + ORG_MAX + " 项";
        }
        for (int i = 0; i < orgs.size(); i++) {
            OrgPair item = orgs.get(i);
            int nLen = item == null ? 0 : TextRules.length(TextRules.trim(item.name()));
            if (nLen == 0) {
                return "请填写第 " + (i + 1) + " 项组织架构名称";
            }
            if (nLen > ORG_NAME_MAX) {
                return "组织架构名称最多 " + ORG_NAME_MAX + " 个字";
            }
            if (TextRules.length(TextRules.trim(item.desc())) > ORG_DESC_MAX) {
                return "组织架构说明最多 " + ORG_DESC_MAX + " 个字";
            }
        }
        List<MilestonePair> list = milestones == null ? List.of() : milestones;
        if (list.size() > MILESTONE_MAX) {
            return "大事记最多 " + MILESTONE_MAX + " 项";
        }
        for (int i = 0; i < list.size(); i++) {
            MilestonePair item = list.get(i);
            int yLen = item == null ? 0 : TextRules.length(TextRules.trim(item.year()));
            if (yLen == 0) {
                return "请填写第 " + (i + 1) + " 条大事记年份";
            }
            if (yLen > MILESTONE_YEAR_MAX) {
                return "大事记年份最多 " + MILESTONE_YEAR_MAX + " 个字";
            }
            int tLen = TextRules.length(TextRules.trim(item.text()));
            if (tLen == 0) {
                return "请填写第 " + (i + 1) + " 条大事记内容";
            }
            if (tLen > MILESTONE_TEXT_MAX) {
                return "大事记内容最多 " + MILESTONE_TEXT_MAX + " 个字";
            }
        }
        return null;
    }

    public static String checkJoin(List<String> conditions, List<String> steps, List<String> benefits) {
        String err = checkStringList("认证条件", conditions, JOIN_LIST_MAX, JOIN_ITEM_MAX);
        if (err != null) {
            return err;
        }
        err = checkStringList("申请流程步骤", steps, JOIN_LIST_MAX, JOIN_ITEM_MAX);
        if (err != null) {
            return err;
        }
        return checkStringList("会员权益", benefits, JOIN_LIST_MAX, JOIN_ITEM_MAX);
    }

    public static String checkContact(List<ChapterPair> chapters) {
        List<ChapterPair> list = chapters == null ? List.of() : chapters;
        if (list.size() > CHAPTER_MAX) {
            return "分会联系人最多 " + CHAPTER_MAX + " 项";
        }
        for (int i = 0; i < list.size(); i++) {
            ChapterPair item = list.get(i);
            int nLen = item == null ? 0 : TextRules.length(TextRules.trim(item.name()));
            if (nLen == 0) {
                return "请填写第 " + (i + 1) + " 项分会名称";
            }
            if (nLen > CHAPTER_NAME_MAX) {
                return "分会名称最多 " + CHAPTER_NAME_MAX + " 个字";
            }
            int cLen = TextRules.length(TextRules.trim(item.contact()));
            if (cLen == 0) {
                return "请填写第 " + (i + 1) + " 项分会联系方式";
            }
            if (cLen > CHAPTER_CONTACT_MAX) {
                return "分会联系方式最多 " + CHAPTER_CONTACT_MAX + " 个字";
            }
        }
        return null;
    }

    public static String checkIcp(String icpNumber, String icpLink) {
        if (TextRules.length(TextRules.trim(icpNumber)) > ICP_NUMBER_MAX) {
            return "备案号最多 " + ICP_NUMBER_MAX + " 个字";
        }
        String link = TextRules.trim(icpLink);
        if (!link.isEmpty()) {
            if (TextRules.length(link) > ICP_LINK_MAX) {
                return "备案链接最多 " + ICP_LINK_MAX + " 个字符";
            }
            if (!isHttpUrl(link)) {
                return ICP_LINK_ERROR;
            }
        }
        return null;
    }

    /** 公安联网备案号与链接：都可留空；链接留空时由备案号推出（{@link #psbLink}）。 */
    public static String checkPsb(String psbNumber, String psbLink) {
        if (TextRules.length(TextRules.trim(psbNumber)) > PSB_NUMBER_MAX) {
            return "公安备案号最多 " + PSB_NUMBER_MAX + " 个字";
        }
        return checkIcp("", psbLink);
    }

    /**
     * 页脚 ICP 备案号的链接：没有备案号时为空串（页脚整行隐藏）；配置的链接无效或留空时回落到工信部备案网站。
     */
    public static String icpLink(String icpNumber, String icpLink) {
        if (TextRules.isBlank(icpNumber)) {
            return "";
        }
        String link = TextRules.trim(icpLink);
        return !link.isEmpty() && checkIcp("", link) == null ? link : DEFAULT_ICP_LINK;
    }

    /**
     * 页脚公安联网备案号的链接：没有备案号时为空串；配置了有效链接用它，否则用备案号里的数字拼出平台查询地址，
     * 备案号里没有数字时为空串（只显示文字，不加链接）。
     */
    public static String psbLink(String psbNumber, String psbLink) {
        if (TextRules.isBlank(psbNumber)) {
            return "";
        }
        String link = TextRules.trim(psbLink);
        if (!link.isEmpty() && checkIcp("", link) == null) {
            return link;
        }
        String digits = psbNumber.codePoints().filter(c -> c >= '0' && c <= '9')
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
        return digits.isEmpty() ? "" : PSB_QUERY_PREFIX + digits;
    }

    /** 用 URI 解析校验：协议为 http / https（不区分大小写），有合法主机名，不含控制字符与空白。 */
    static boolean isHttpUrl(String link) {
        if (link.codePoints().anyMatch(c -> Character.isISOControl(c) || Character.isWhitespace(c))) {
            return false;
        }
        try {
            URI uri = new URI(link);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            return scheme != null
                    && ("http".equals(scheme.toLowerCase(Locale.ROOT)) || "https".equals(scheme.toLowerCase(Locale.ROOT)))
                    && host != null && !host.isEmpty();
        } catch (URISyntaxException e) {
            return false;
        }
    }

    public static List<String> trimStrings(List<String> items) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>(items.size());
        for (String item : items) {
            out.add(TextRules.trim(item));
        }
        return List.copyOf(out);
    }

    private static String checkStringList(String label, List<String> items, int maxCount, int maxLen) {
        List<String> list = items == null ? List.of() : items;
        if (list.size() > maxCount) {
            return label + "最多 " + maxCount + " 项";
        }
        for (int i = 0; i < list.size(); i++) {
            int len = TextRules.length(TextRules.trim(list.get(i)));
            if (len == 0) {
                return "请填写第 " + (i + 1) + " 条" + label;
            }
            if (len > maxLen) {
                return label + "每条最多 " + maxLen + " 个字";
            }
        }
        return null;
    }

    public record OrgPair(String name, String desc) {
    }

    public record MilestonePair(String year, String text) {
    }

    public record ChapterPair(String name, String contact) {
    }
}
