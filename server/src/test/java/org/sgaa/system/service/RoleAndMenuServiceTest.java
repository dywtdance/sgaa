package org.sgaa.system.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.support.MybatisPlusTestSupport;
import org.sgaa.support.TestAuth;
import org.sgaa.system.dto.MenuDto;
import org.sgaa.system.dto.RoleDto;
import org.sgaa.system.entity.SysMenu;
import org.sgaa.system.entity.SysMenuPermission;
import org.sgaa.system.entity.SysPermission;
import org.sgaa.system.entity.SysRole;
import org.sgaa.system.entity.SysRoleMenu;
import org.sgaa.system.entity.SysRolePermission;
import org.sgaa.system.entity.SysUserRole;
import org.sgaa.system.mapper.SysAuthorityMapper;
import org.sgaa.system.mapper.SysMenuMapper;
import org.sgaa.system.mapper.SysMenuPermissionMapper;
import org.sgaa.system.mapper.SysPermissionMapper;
import org.sgaa.system.mapper.SysRoleMapper;
import org.sgaa.system.mapper.SysRoleMenuMapper;
import org.sgaa.system.mapper.SysRolePermissionMapper;
import org.sgaa.system.mapper.SysUserRoleMapper;
import org.sgaa.system.security.AdminPrincipal;

class RoleAndMenuServiceTest {

    private static final ClientInfo CLIENT = new ClientInfo("10.0.0.1", "JUnit");
    private static final AdminPrincipal ME = new AdminPrincipal(1, "admin", "管理员", false, Set.of("role:edit", "menu:edit"));

    private final SysRoleMapper roleMapper = mock(SysRoleMapper.class);
    private final SysMenuMapper menuMapper = mock(SysMenuMapper.class);
    private final SysPermissionMapper permissionMapper = mock(SysPermissionMapper.class);
    private final SysMenuPermissionMapper menuPermissionMapper = mock(SysMenuPermissionMapper.class);
    private final SysRoleMenuMapper roleMenuMapper = mock(SysRoleMenuMapper.class);
    private final SysRolePermissionMapper rolePermissionMapper = mock(SysRolePermissionMapper.class);
    private final SysUserRoleMapper userRoleMapper = mock(SysUserRoleMapper.class);
    private final SysAuthorityMapper authorityMapper = mock(SysAuthorityMapper.class);
    private final OperationLogService operationLog = mock(OperationLogService.class);

    private final RoleService roles = new RoleService(roleMapper, menuMapper, permissionMapper, menuPermissionMapper,
            roleMenuMapper, rolePermissionMapper, userRoleMapper, new SysPrivileges(authorityMapper), operationLog,
            TestAuth.fixedClock());
    private final MenuService menus = new MenuService(menuMapper, permissionMapper, menuPermissionMapper, operationLog,
            TestAuth.fixedClock());

    @BeforeAll
    static void initTableInfo() {
        MybatisPlusTestSupport.init(SysRole.class, SysMenu.class, SysPermission.class, SysMenuPermission.class,
                SysRoleMenu.class, SysRolePermission.class, SysUserRole.class);
    }

    @BeforeEach
    void insertAssignsId() {
        when(roleMapper.insert(any(SysRole.class))).thenAnswer(inv -> {
            inv.<SysRole>getArgument(0).setId(20L);
            return 1;
        });
    }

    // ---------------------------------------------------------------- 角色

    @Test
    void builtinRoleKeepsItsMenusAndPermissions() {
        when(roleMapper.selectById(1L)).thenReturn(role(1, "super_admin", true));
        when(roleMenuMapper.selectList(any())).thenReturn(List.of(roleMenu(1, 11)));
        when(rolePermissionMapper.selectList(any())).thenReturn(List.of());
        when(menuMapper.selectByIds(any())).thenAnswer(inv -> List.of(new SysMenu(), new SysMenu()));
        BizException e = assertThrows(BizException.class,
                () -> roles.update(ME, 1, save("超级管理员", "enabled", List.of(11L, 21L), List.of()), CLIENT));
        assertEquals("内置角色的菜单、权限和状态不可修改", e.getMessage());

        when(menuMapper.selectByIds(any())).thenAnswer(inv -> List.of(new SysMenu()));
        roles.update(ME, 1, save("总管理员", "enabled", List.of(11L), List.of()), CLIENT);
        verify(roleMapper).update(isNull(), any());
        verify(roleMenuMapper, never()).delete(any());
    }

    @Test
    void builtinAndInUseRolesCannotBeDeleted() {
        when(roleMapper.selectById(1L)).thenReturn(role(1, "super_admin", true));
        assertEquals("内置角色不可删除", assertThrows(BizException.class, () -> roles.delete(ME, 1, CLIENT)).getMessage());

        when(roleMapper.selectById(5L)).thenReturn(role(5, "editor", false));
        when(userRoleMapper.selectCount(any())).thenReturn(2L);
        BizException e = assertThrows(BizException.class, () -> roles.delete(ME, 5, CLIENT));
        assertEquals(ErrorCode.CONFLICT, e.getErrorCode());
        verify(roleMapper, never()).deleteById(5L);
    }

    @Test
    void createRejectsBadOrTakenCodes() {
        assertThrows(BizException.class, () -> roles.create(ME, saveWithCode("Editor"), CLIENT));
        when(roleMapper.exists(any())).thenReturn(true);
        assertEquals("角色编码已被使用",
                assertThrows(BizException.class, () -> roles.create(ME, saveWithCode("editor"), CLIENT)).getMessage());
    }

    @Test
    void nonSuperAdminsCannotGrantPermissionsTheyLack() {
        SysPermission audit = new SysPermission();
        audit.setId(102L);
        audit.setCode("member:audit");
        when(permissionMapper.selectByIds(any())).thenReturn(List.of(audit));
        RoleDto.SaveRequest request = new RoleDto.SaveRequest("auditor", "审核员", null, 0, "enabled", List.of(), List.of(102L));
        assertEquals("不能授出自己没有的权限", assertThrows(BizException.class, () -> roles.create(ME, request, CLIENT)).getMessage());

        when(authorityMapper.countSuperAdminRole(1L)).thenReturn(1L);
        roles.create(ME, request, CLIENT);
        verify(rolePermissionMapper, times(1)).insert(any(SysRolePermission.class));
    }

    // ---------------------------------------------------------------- 菜单

    @Test
    void managementPagesCannotBeDisabledOrHidden() {
        when(menuMapper.selectById(53L)).thenReturn(menu(53, 5, "menu", "MenuList"));
        BizException e = assertThrows(BizException.class,
                () -> menus.update(ME, 53, new MenuDto.UpdateRequest("菜单管理", null, 30, false, "enabled", null, null), CLIENT));
        assertTrue(e.getMessage().contains("不能停用或隐藏"));

        when(menuMapper.selectById(5L)).thenReturn(menu(5, 0, "dir", null));
        when(menuMapper.selectList(any())).thenReturn(List.of(menu(53, 5, "menu", "MenuList")));
        assertThrows(BizException.class,
                () -> menus.update(ME, 5, new MenuDto.UpdateRequest("系统管理", "Setting", 90, true, "disabled", null, null), CLIENT));
        verify(menuMapper, never()).update(any(), any());
    }

    @Test
    void ordinaryMenusCanBeHiddenAndMovedBetweenDirectories() {
        when(menuMapper.selectById(21L)).thenReturn(menu(21, 2, "menu", "ArticleList"));
        when(menuMapper.selectById(4L)).thenReturn(menu(4, 0, "dir", null));
        menus.update(ME, 21, new MenuDto.UpdateRequest("文章", null, 10, false, "enabled", 4L, null), CLIENT);
        verify(menuMapper).update(isNull(), any());

        when(menuMapper.selectById(22L)).thenReturn(menu(22, 2, "menu", "PhotoList"));
        assertEquals("只能把页面放到目录下", assertThrows(BizException.class,
                () -> menus.update(ME, 22, new MenuDto.UpdateRequest("照片", null, 10, true, "enabled", 21L, null), CLIENT))
                .getMessage());
        when(menuMapper.selectById(2L)).thenReturn(menu(2, 0, "dir", null));
        assertEquals("目录只能放在第一级", assertThrows(BizException.class,
                () -> menus.update(ME, 2, new MenuDto.UpdateRequest("内容", "Document", 20, true, "enabled", 4L, null), CLIENT))
                .getMessage());
        assertFalse(assertThrows(BizException.class,
                () -> menus.update(ME, 2, new MenuDto.UpdateRequest("内容", "<b>", 20, true, "enabled", null, null), CLIENT))
                .getMessage().isEmpty());
    }

    // ---------------------------------------------------------------- 工具

    private static RoleDto.SaveRequest save(String name, String status, List<Long> menuIds, List<Long> permissionIds) {
        return new RoleDto.SaveRequest(null, name, null, 0, status, menuIds, permissionIds);
    }

    private static RoleDto.SaveRequest saveWithCode(String code) {
        return new RoleDto.SaveRequest(code, "编辑", null, 0, "enabled", List.of(), List.of());
    }

    private static SysRole role(long id, String code, boolean builtin) {
        SysRole r = new SysRole();
        r.setId(id);
        r.setCode(code);
        r.setName(code);
        r.setBuiltin(builtin);
        r.setStatus("enabled");
        return r;
    }

    private static SysRoleMenu roleMenu(long roleId, long menuId) {
        SysRoleMenu link = new SysRoleMenu();
        link.setRoleId(roleId);
        link.setMenuId(menuId);
        return link;
    }

    private static SysMenu menu(long id, long parentId, String type, String routeName) {
        SysMenu m = new SysMenu();
        m.setId(id);
        m.setParentId(parentId);
        m.setType(type);
        m.setName("菜单" + id);
        m.setRouteName(routeName);
        m.setSort(0);
        m.setVisible(true);
        m.setStatus("enabled");
        return m;
    }
}
