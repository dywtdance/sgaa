package org.sgaa.system.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SysRulesTest {

    @Test
    void roleCodeIsLowerSnakeCase() {
        assertNull(SysRules.checkRoleCode("content_editor"));
        assertNull(SysRules.checkRoleCode("ops2"));
        assertNotNull(SysRules.checkRoleCode("Editor"));
        assertNotNull(SysRules.checkRoleCode("2editor"));
        assertNotNull(SysRules.checkRoleCode("e"));
        assertNotNull(SysRules.checkRoleCode("content-editor"));
        assertNotNull(SysRules.checkRoleCode(null));
        assertNotNull(SysRules.checkRoleCode("a".repeat(33)));
    }

    @Test
    void namesAndRemarks() {
        assertNull(SysRules.checkRealName(" 张三 "));
        assertEquals("请填写姓名", SysRules.checkRealName("  "));
        assertEquals("姓名最多 20 个字", SysRules.checkRealName("张".repeat(21)));
        assertEquals("请填写角色名称", SysRules.checkName("", 32, "角色名称"));
        assertNull(SysRules.checkRemark(null));
        assertNotNull(SysRules.checkRemark("x".repeat(256)));
    }

    @Test
    void iconsAreSimpleNames() {
        assertTrue(SysRules.isValidIcon(null));
        assertTrue(SysRules.isValidIcon("ChatDotRound"));
        assertFalse(SysRules.isValidIcon("<svg>"));
        assertFalse(SysRules.isValidIcon("el-icon-user"));
    }

    @Test
    void managementPagesCannotBeDisabledOrHidden() {
        assertFalse(SysRules.canDisableOrHide("MenuList", false));
        assertFalse(SysRules.canDisableOrHide("RoleList", false));
        assertFalse(SysRules.canDisableOrHide("SysUserList", false));
        assertFalse(SysRules.canDisableOrHide(null, true), "含受保护页面的目录");
        assertTrue(SysRules.canDisableOrHide("ArticleList", false));
        assertTrue(SysRules.canDisableOrHide(null, false));
    }
}
