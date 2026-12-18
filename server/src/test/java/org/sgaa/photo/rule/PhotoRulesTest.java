package org.sgaa.photo.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.sgaa.common.PageResult;

class PhotoRulesTest {

    @Test
    void validatesTitleLocationDescriptionSortAndStatus() {
        assertNull(PhotoRules.checkTitle("秋日操场晨景"));
        assertNotNull(PhotoRules.checkTitle("   "));
        assertNotNull(PhotoRules.checkTitle("字".repeat(101)));

        assertNull(PhotoRules.checkLocation(null));
        assertNull(PhotoRules.checkLocation("教学楼前广场"));
        assertNotNull(PhotoRules.checkLocation("地".repeat(101)));

        assertNull(PhotoRules.checkDescription(""));
        assertNull(PhotoRules.checkDescription("返校日合影留念"));
        assertNotNull(PhotoRules.checkDescription("述".repeat(501)));

        assertNull(PhotoRules.checkSort(0));
        assertNull(PhotoRules.checkSort(9999));
        assertNotNull(PhotoRules.checkSort(null));
        assertNotNull(PhotoRules.checkSort(-1));
        assertNotNull(PhotoRules.checkSort(10000));

        assertNull(PhotoRules.checkStatus("published"));
        assertNull(PhotoRules.checkStatus("unpublished"));
        assertNotNull(PhotoRules.checkStatus("draft"));
        assertNotNull(PhotoRules.checkStatus(""));
    }

    @Test
    void computesAspectBucketFromDimensions() {
        assertEquals(PhotoRules.ASPECT_TALL, PhotoRules.aspect(600, 900));
        assertEquals(PhotoRules.ASPECT_WIDE, PhotoRules.aspect(1600, 900));
        assertEquals(PhotoRules.ASPECT_NORMAL, PhotoRules.aspect(800, 600));
        assertEquals(PhotoRules.ASPECT_NORMAL, PhotoRules.aspect(0, 0));
    }

    @Test
    void clampsPaginationBounds() {
        assertEquals(1L, PhotoRules.clampPage(0));
        assertEquals(3L, PhotoRules.clampPage(3));
        assertEquals(12L, PhotoRules.clampSize(0, 12));
        assertEquals(PageResult.MAX_SIZE, PhotoRules.clampSize(500, 12));
    }
}
