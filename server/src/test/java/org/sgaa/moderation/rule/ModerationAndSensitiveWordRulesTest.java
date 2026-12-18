package org.sgaa.moderation.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.sgaa.interaction.rule.InteractionRules;

class ModerationAndSensitiveWordRulesTest {

    @Test
    void sensitiveWordNormalizationAndLength() {
        assertEquals("spam", SensitiveWordRules.normalize("  Sp　Am \t "));
        assertNotNull(SensitiveWordRules.checkNormalized(SensitiveWordRules.normalize("   \u3000 ")));
        assertNull(SensitiveWordRules.checkNormalized("a".repeat(SensitiveWordRules.WORD_MAX)));
        assertNotNull(SensitiveWordRules.checkNormalized("a".repeat(SensitiveWordRules.WORD_MAX + 1)));
    }

    @Test
    void moderationFiltersAndNotices() {
        assertNull(ModerationRules.checkItemType(InteractionRules.ITEM_TYPE_POST));
        assertNull(ModerationRules.checkItemType(InteractionRules.ITEM_TYPE_COMMENT));
        assertNotNull(ModerationRules.checkItemType("photo"));

        assertNull(ModerationRules.checkSourceFilter(""));
        assertNull(ModerationRules.checkSourceFilter(InteractionRules.SOURCE_ARTICLE_COMMENT));
        assertNotNull(ModerationRules.checkSourceFilter("photo_comment"));

        assertNull(ModerationRules.checkStatusFilter(InteractionRules.STATUS_HIDDEN));
        assertNotNull(ModerationRules.checkStatusFilter("deleted"));

        assertNull(ModerationRules.checkReviewStatusFilter(InteractionRules.REVIEW_PENDING));
        assertNotNull(ModerationRules.checkReviewStatusFilter("unknown"));

        assertEquals("/articles/42", ModerationRules.contentLink(InteractionRules.SOURCE_ARTICLE_COMMENT, 42L));
        assertEquals("/guestbook", ModerationRules.contentLink(InteractionRules.SOURCE_GUESTBOOK_POST, null));

        String withReason = ModerationRules.hideNoticeContent(InteractionRules.SOURCE_GUESTBOOK_POST, "测试内容", "包含广告");
        assertTrue(withReason.contains("包含广告"));
        String withoutReason = ModerationRules.hideNoticeContent(InteractionRules.SOURCE_GUESTBOOK_COMMENT, "测试内容", "  ");
        assertTrue(withoutReason.contains("秘书处"));

        assertNull(InteractionRules.checkHideReason("  "));
        assertNull(InteractionRules.checkHideReason("字".repeat(InteractionRules.HIDE_REASON_MAX)));
        assertNotNull(InteractionRules.checkHideReason("字".repeat(InteractionRules.HIDE_REASON_MAX + 1)));
        assertEquals("一二三…", InteractionRules.excerpt("一二三四五", 3));
    }
}
