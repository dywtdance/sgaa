package org.sgaa.system.rule;

import java.util.Set;
import java.util.regex.Pattern;

import org.sgaa.common.text.TextRules;

/**
 * 后台账号、角色、菜单的格式规则与防锁死规则（docs/database.md“后台账号与权限”）。纯函数，单元测试见 SysRulesTest。
 * 返回 null 表示通过，否则为直接显示给用户的提示。
 */
public final class SysRules {

    public static final int REAL_NAME_MAX = 20;
    public static final int ROLE_NAME_MAX = 32;
    public static final int MENU_NAME_MAX = 32;
    public static final int REMARK_MAX = 255;

    /**
     * 受保护的页面：管理账号、角色、菜单的三个页面。它们及其所在目录不能停用或隐藏，
     * 否则可能再也无法从后台把它们改回来。
     */
    public static final Set<String> PROTECTED_ROUTES = Set.of("SysUserList", "RoleList", "MenuList");

    private static final Pattern ROLE_CODE = Pattern.compile("^[a-z][a-z0-9_]{1,31}$");
    private static final Pattern ICON = Pattern.compile("^[A-Za-z][A-Za-z0-9]{0,63}$");

    private SysRules() {
    }

    public static String checkRealName(String realName) {
        int len = TextRules.length(TextRules.trim(realName));
        if (len == 0) {
            return "请填写姓名";
        }
        return len > REAL_NAME_MAX ? "姓名最多 " + REAL_NAME_MAX + " 个字" : null;
    }

    /** 角色编码：小写字母开头，只含小写字母、数字、下划线，2–32 位，如 content_editor。 */
    public static String checkRoleCode(String code) {
        if (code == null || !ROLE_CODE.matcher(code).matches()) {
            return "角色编码以小写字母开头，只能包含小写字母、数字和下划线，2–32 位";
        }
        return null;
    }

    public static String checkName(String name, int max, String label) {
        int len = TextRules.length(TextRules.trim(name));
        if (len == 0) {
            return "请填写" + label;
        }
        return len > max ? label + "最多 " + max + " 个字" : null;
    }

    public static String checkRemark(String remark) {
        return TextRules.length(remark) > REMARK_MAX ? "备注最多 " + REMARK_MAX + " 个字" : null;
    }

    /** Element Plus 图标名，如 User、ChatDotRound；可为空。 */
    public static boolean isValidIcon(String icon) {
        return icon == null || ICON.matcher(icon).matches();
    }

    /**
     * 菜单能否被停用或隐藏。
     *
     * @param routeName       页面的路由名；目录为 null
     * @param containsProtected 目录下是否有受保护的页面；页面传 false
     */
    public static boolean canDisableOrHide(String routeName, boolean containsProtected) {
        return !(routeName != null && PROTECTED_ROUTES.contains(routeName)) && !containsProtected;
    }
}
