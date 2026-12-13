package org.sgaa.system.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.rule.CredentialRules;
import org.sgaa.auth.token.RefreshTokenService;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.member.entity.Member;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.support.MybatisPlusTestSupport;
import org.sgaa.support.TestAuth;
import org.sgaa.system.dto.SysUserDto;
import org.sgaa.system.entity.SysRole;
import org.sgaa.system.entity.SysUser;
import org.sgaa.system.entity.SysUserRole;
import org.sgaa.system.mapper.SysAuthorityMapper;
import org.sgaa.system.mapper.SysRoleMapper;
import org.sgaa.system.mapper.SysUserMapper;
import org.sgaa.system.mapper.SysUserRoleMapper;
import org.sgaa.system.security.AdminPrincipal;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

class SysUserServiceTest {

    private static final ClientInfo CLIENT = new ClientInfo("10.0.0.1", "JUnit");
    private static final PasswordEncoder ENCODER = PasswordEncoderFactories.createDelegatingPasswordEncoder();
    private static final long ME = 1L;
    private static final long OTHER = 2L;

    private final SysUserMapper userMapper = mock(SysUserMapper.class);
    private final SysRoleMapper roleMapper = mock(SysRoleMapper.class);
    private final SysUserRoleMapper userRoleMapper = mock(SysUserRoleMapper.class);
    private final MemberMapper memberMapper = mock(MemberMapper.class);
    private final SysAuthorityMapper authorityMapper = mock(SysAuthorityMapper.class);
    private final RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
    private final OperationLogService operationLog = mock(OperationLogService.class);

    private final SysUserService service = new SysUserService(userMapper, roleMapper, userRoleMapper, memberMapper,
            new SysPrivileges(authorityMapper), ENCODER, refreshTokenService, operationLog, TestAuth.fixedClock());

    @BeforeAll
    static void initTableInfo() {
        MybatisPlusTestSupport.init(SysUser.class, SysUserRole.class, SysRole.class, Member.class);
    }

    @BeforeEach
    void insertAssignsId() {
        when(userMapper.insert(any(SysUser.class))).thenAnswer(inv -> {
            inv.<SysUser>getArgument(0).setId(10L);
            return 1;
        });
    }

    // ---------------------------------------------------------------- 新建

    @Test
    void createReturnsATemporaryPasswordThatMustBeChanged() {
        when(roleMapper.selectByIds(List.of(5L))).thenReturn(List.of(role(5, "editor", "enabled")));
        when(authorityMapper.selectPermissionCodesByRole(5L)).thenReturn(List.of("article:view"));

        SysUserDto.TempPasswordResponse r = service.create(admin(ME, "sys-user:edit", "role:assign", "article:view"),
                new SysUserDto.CreateRequest(" editor1 ", " 李编辑 ", "13800000000", null, List.of(5L, 5L)), CLIENT);

        assertEquals("editor1", r.username());
        assertNull(CredentialRules.checkPassword(r.tempPassword(), r.username()));
        assertEquals(LocalDateTime.now(TestAuth.fixedClock()).plusHours(72), r.expiresAt());
        ArgumentCaptor<SysUser> saved = ArgumentCaptor.forClass(SysUser.class);
        verify(userMapper).insert(saved.capture());
        assertEquals("李编辑", saved.getValue().getRealName());
        assertTrue(saved.getValue().getMustChangePassword());
        assertTrue(ENCODER.matches(r.tempPassword(), saved.getValue().getPasswordHash()));
        verify(userRoleMapper).insert(any(SysUserRole.class));
    }

    @Test
    void createWithRolesNeedsRoleAssignPermission() {
        BizException e = assertThrows(BizException.class, () -> service.create(admin(ME, "sys-user:edit"),
                new SysUserDto.CreateRequest("editor1", "李编辑", null, null, List.of(5L)), CLIENT));
        assertEquals(ErrorCode.FORBIDDEN, e.getErrorCode());
    }

    @Test
    void createRejectsTakenUsernameAndBadPhone() {
        when(userMapper.exists(any())).thenReturn(true);
        assertEquals("登录名已被使用", assertThrows(BizException.class, () -> service.create(admin(ME, "sys-user:edit"),
                new SysUserDto.CreateRequest("editor1", "李编辑", null, null, List.of()), CLIENT)).getMessage());
        assertEquals("请输入 11 位中国大陆手机号", assertThrows(BizException.class, () -> service.create(admin(ME, "sys-user:edit"),
                new SysUserDto.CreateRequest("editor2", "李编辑", "12345", null, List.of()), CLIENT)).getMessage());
    }

    @Test
    void onlySuperAdminsGrantSuperAdmin() {
        when(roleMapper.selectByIds(List.of(1L))).thenReturn(List.of(role(1, "super_admin", "enabled")));
        when(authorityMapper.countSuperAdminRole(ME)).thenReturn(0L);
        BizException e = assertThrows(BizException.class, () -> service.create(admin(ME, "sys-user:edit", "role:assign"),
                new SysUserDto.CreateRequest("boss2", "王", null, null, List.of(1L)), CLIENT));
        assertEquals("只有超级管理员可以授予超级管理员角色", e.getMessage());
    }

    @Test
    void cannotGrantPermissionsYouDoNotHave() {
        when(roleMapper.selectByIds(List.of(6L))).thenReturn(List.of(role(6, "auditor", "enabled")));
        when(authorityMapper.selectPermissionCodesByRole(6L)).thenReturn(List.of("member:view", "member:audit"));
        BizException e = assertThrows(BizException.class, () -> service.create(
                admin(ME, "sys-user:edit", "role:assign", "member:view"),
                new SysUserDto.CreateRequest("auditor1", "赵", null, null, List.of(6L)), CLIENT));
        assertEquals("不能授出自己没有的权限", e.getMessage());

        when(authorityMapper.countSuperAdminRole(ME)).thenReturn(1L);
        service.create(admin(ME, "sys-user:edit", "role:assign"),
                new SysUserDto.CreateRequest("auditor2", "赵", null, null, List.of(6L)), CLIENT);
    }

    @Test
    void disabledRolesCannotBeAssigned() {
        when(roleMapper.selectByIds(List.of(7L))).thenReturn(List.of(role(7, "old", "disabled")));
        assertEquals("不能分配已停用的角色", assertThrows(BizException.class, () -> service.create(
                admin(ME, "sys-user:edit", "role:assign"),
                new SysUserDto.CreateRequest("someone", "钱", null, null, List.of(7L)), CLIENT)).getMessage());
    }

    // ---------------------------------------------------------------- 停用、重置、角色

    @Test
    void cannotDisableYourselfOrTheLastSuperAdmin() {
        assertThrows(BizException.class, () -> service.setEnabled(admin(ME), ME, false, CLIENT));

        when(userMapper.selectById(OTHER)).thenReturn(user(OTHER, "enabled"));
        when(authorityMapper.countSuperAdminRole(anyLong())).thenReturn(1L);
        when(authorityMapper.countEnabledSuperAdmins()).thenReturn(1L);
        assertEquals("不能停用最后一名超级管理员",
                assertThrows(BizException.class, () -> service.setEnabled(admin(ME), OTHER, false, CLIENT)).getMessage());
    }

    @Test
    void onlySuperAdminsDisableSuperAdmins() {
        when(userMapper.selectById(OTHER)).thenReturn(user(OTHER, "enabled"));
        when(authorityMapper.countSuperAdminRole(OTHER)).thenReturn(1L);
        when(authorityMapper.countSuperAdminRole(ME)).thenReturn(0L);
        assertEquals(ErrorCode.FORBIDDEN,
                assertThrows(BizException.class, () -> service.setEnabled(admin(ME), OTHER, false, CLIENT)).getErrorCode());
    }

    @Test
    void disablingRevokesAllRefreshTokens() {
        when(userMapper.selectById(OTHER)).thenReturn(user(OTHER, "enabled"));
        service.setEnabled(admin(ME), OTHER, false, CLIENT);
        verify(userMapper).update(isNull(), any());
        verify(refreshTokenService).revokeAll(TokenRealm.ADMIN, OTHER, RefreshTokenService.REASON_DISABLED);
        verify(operationLog).record(ME, "sys_user", "disable", "sys_user", OTHER, null, CLIENT);
    }

    @Test
    void resetPasswordIssuesTemporaryPasswordAndRevokesTokens() {
        when(userMapper.selectById(OTHER)).thenReturn(user(OTHER, "enabled"));
        SysUserDto.TempPasswordResponse r = service.resetPassword(admin(ME), OTHER, CLIENT);
        assertEquals(12, r.tempPassword().length());
        verify(refreshTokenService).revokeAll(TokenRealm.ADMIN, OTHER, RefreshTokenService.REASON_PASSWORD_RESET);
        assertThrows(BizException.class, () -> service.resetPassword(admin(ME), ME, CLIENT));
    }

    @Test
    void cannotChangeYourOwnRolesOrRemoveTheLastSuperAdmin() {
        assertThrows(BizException.class, () -> service.assignRoles(admin(ME, "role:assign"), ME, List.of(), CLIENT));

        when(userMapper.selectById(OTHER)).thenReturn(user(OTHER, "enabled"));
        when(authorityMapper.countSuperAdminRole(anyLong())).thenReturn(1L);
        when(authorityMapper.countEnabledSuperAdmins()).thenReturn(1L);
        assertEquals("不能撤销最后一名超级管理员", assertThrows(BizException.class,
                () -> service.assignRoles(admin(ME, "role:assign"), OTHER, List.of(), CLIENT)).getMessage());
        verify(userRoleMapper, never()).delete(any());
    }

    @Test
    void assignRolesReplacesTheLinks() {
        when(userMapper.selectById(OTHER)).thenReturn(user(OTHER, "enabled"));
        when(roleMapper.selectByIds(List.of(5L))).thenReturn(List.of(role(5, "editor", "enabled")));
        when(authorityMapper.selectPermissionCodesByRole(5L)).thenReturn(List.of("article:view"));
        service.assignRoles(admin(ME, "role:assign", "article:view"), OTHER, List.of(5L), CLIENT);
        verify(userRoleMapper).delete(any());
        verify(userRoleMapper).insert(any(SysUserRole.class));
    }

    @Test
    void memberLinkMustExistAndBeUnique() {
        when(userMapper.selectById(OTHER)).thenReturn(user(OTHER, "enabled"));
        assertEquals("关联的会员不存在", assertThrows(BizException.class,
                () -> service.update(admin(ME), OTHER, new SysUserDto.UpdateRequest("周", null, 99L), CLIENT)).getMessage());
        when(memberMapper.selectById(99L)).thenReturn(new Member());
        when(userMapper.exists(any())).thenReturn(true);
        assertEquals(ErrorCode.CONFLICT, assertThrows(BizException.class,
                () -> service.update(admin(ME), OTHER, new SysUserDto.UpdateRequest("周", null, 99L), CLIENT)).getErrorCode());
    }

    // ---------------------------------------------------------------- 工具

    private static AdminPrincipal admin(long id, String... permissions) {
        return new AdminPrincipal(id, "admin" + id, "管理员" + id, false, Set.of(permissions));
    }

    private static SysUser user(long id, String status) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setUsername("user" + id);
        u.setRealName("用户" + id);
        u.setStatus(status);
        return u;
    }

    private static SysRole role(long id, String code, String status) {
        SysRole r = new SysRole();
        r.setId(id);
        r.setCode(code);
        r.setName(code);
        r.setStatus(status);
        r.setBuiltin("super_admin".equals(code));
        return r;
    }
}
