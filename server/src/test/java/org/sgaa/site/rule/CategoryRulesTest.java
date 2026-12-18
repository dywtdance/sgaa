package org.sgaa.site.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CategoryRulesTest {

    @Test
    void validatesScopeNameSortAndStatus() {
        for (String scope : CategoryRules.SCOPE_ORDER) {
            assertNull(CategoryRules.checkScope(scope));
        }
        assertNotNull(CategoryRules.checkScope(null));
        assertNotNull(CategoryRules.checkScope(" "));
        assertNotNull(CategoryRules.checkScope("unknown"));

        assertNull(CategoryRules.checkName("会务公告"));
        assertNull(CategoryRules.checkName("a".repeat(CategoryRules.NAME_MAX)));
        assertNotNull(CategoryRules.checkName(" "));
        assertNotNull(CategoryRules.checkName("a".repeat(CategoryRules.NAME_MAX + 1)));

        assertNull(CategoryRules.checkSort(0));
        assertNull(CategoryRules.checkSort(9999));
        assertNotNull(CategoryRules.checkSort(null));
        assertNotNull(CategoryRules.checkSort(-1));
        assertNotNull(CategoryRules.checkSort(10000));

        assertNull(CategoryRules.checkStatus("enabled"));
        assertNull(CategoryRules.checkStatus("disabled"));
        assertNotNull(CategoryRules.checkStatus("deleted"));
    }

    @Test
    void scopeRankFollowsFixedOrder() {
        assertEquals(0, CategoryRules.scopeRank("article"));
        assertEquals(1, CategoryRules.scopeRank("photo"));
        assertEquals(2, CategoryRules.scopeRank("event"));
        assertEquals(3, CategoryRules.scopeRank("guestbook"));
        assertTrue(CategoryRules.scopeRank("other") > CategoryRules.scopeRank("guestbook"));
    }
}
