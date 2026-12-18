package org.sgaa.photo.rule;

import java.util.Set;

import org.sgaa.common.PageResult;
import org.sgaa.common.text.TextRules;

/**
 * 照片墙纯业务规则（不依赖 Spring、数据库与当前时间）。
 *
 * <p>来源：docs/spec/SPEC.md 4.2、4.12 节，docs/database.md 4.4 节。
 */
public final class PhotoRules {

    public static final String STATUS_PUBLISHED = "published";
    public static final String STATUS_UNPUBLISHED = "unpublished";
    public static final Set<String> STATUSES = Set.of(STATUS_PUBLISHED, STATUS_UNPUBLISHED);

    public static final String ASPECT_NORMAL = "normal";
    public static final String ASPECT_TALL = "tall";
    public static final String ASPECT_WIDE = "wide";

    public static final String CATEGORY_SCOPE = "photo";
    public static final String FILE_BIZ_TYPE = "photo";

    public static final int TITLE_MAX = 100;
    public static final int LOCATION_MAX = 100;
    public static final int DESCRIPTION_MAX = 500;
    public static final int SORT_MIN = 0;
    public static final int SORT_MAX = 9999;

    private PhotoRules() {
    }

    public static String checkTitle(String title) {
        String s = TextRules.trim(title);
        if (s.isEmpty()) {
            return "请填写照片标题";
        }
        if (s.length() > TITLE_MAX) {
            return "照片标题不超过 " + TITLE_MAX + " 字";
        }
        return null;
    }

    public static String checkLocation(String location) {
        String s = TextRules.trim(location);
        if (s.length() > LOCATION_MAX) {
            return "拍摄地点不超过 " + LOCATION_MAX + " 字";
        }
        return null;
    }

    public static String checkDescription(String description) {
        String s = TextRules.trim(description);
        if (s.length() > DESCRIPTION_MAX) {
            return "照片说明不超过 " + DESCRIPTION_MAX + " 字";
        }
        return null;
    }

    public static String checkSort(Integer sort) {
        if (sort == null) {
            return "请填写排序值";
        }
        if (sort < SORT_MIN || sort > SORT_MAX) {
            return "排序值须在 " + SORT_MIN + " 到 " + SORT_MAX + " 之间";
        }
        return null;
    }

    public static String checkStatus(String status) {
        String s = TextRules.trim(status);
        if (!STATUSES.contains(s)) {
            return "照片状态须为 published 或 unpublished";
        }
        return null;
    }

    /**
     * 按原图宽高推算瀑布流卡片版式：竖图 tall、横图 wide、普通 normal。
     */
    public static String aspect(int width, int height) {
        if (width <= 0 || height <= 0) {
            return ASPECT_NORMAL;
        }
        if (height > width * 1.15) {
            return ASPECT_TALL;
        }
        if (width > height * 1.35) {
            return ASPECT_WIDE;
        }
        return ASPECT_NORMAL;
    }

    public static long clampPage(long page) {
        return Math.max(1L, page);
    }

    public static long clampSize(long size, long defaultSize) {
        if (size <= 0) {
            return defaultSize;
        }
        return Math.min(size, PageResult.MAX_SIZE);
    }
}
