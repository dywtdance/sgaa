package org.sgaa.system.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.rule.CredentialRules;
import org.sgaa.auth.rule.TempPasswords;
import org.sgaa.auth.token.RefreshTokenService;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.PageResult;
import org.sgaa.common.context.OperatorContext;
import org.sgaa.common.text.TextRules;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.rule.MemberProfileRules;
import org.sgaa.system.dto.SysUserDto;
import org.sgaa.system.entity.SysRole;
import org.sgaa.system.entity.SysUser;
import org.sgaa.system.entity.SysUserRole;
import org.sgaa.system.mapper.SysRoleMapper;
import org.sgaa.system.mapper.SysUserMapper;
import org.sgaa.system.mapper.SysUserRoleMapper;
import org.sgaa.system.rule.SysConstants;
import org.sgaa.system.rule.SysRules;
import org.sgaa.system.security.AdminPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 后台账号管理：新建、修改、停用与启用、重置密码、分配角色。
 *
 * <p>新建账号和重置密码都生成临时密码（{@link TempPasswords}），只返回给操作人一次，72 小时内有效，
 * 对方登录后必须修改。停用、重置密码会作废对方的全部 refresh token。
 * 防越权与防锁死见 {@link SysPrivileges}；另外不能停用自己、不能改自己的角色、不能重置自己的密码（请用“修改密码”）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysUserService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final MemberMapper memberMapper;
    private final SysPrivileges privileges;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final OperationLogService operationLog;
    private final Clock clock;

    public PageResult<SysUserDto.Item> page(String keyword, String status, long page, long size) {
        String kw = TextRules.trim(keyword);
        Page<SysUser> result = userMapper.selectPage(new Page<>(page, size), new LambdaQueryWrapper<SysUser>()
                .and(!kw.isEmpty(), w -> w.like(SysUser::getUsername, kw).or().like(SysUser::getRealName, kw))
                .eq(!TextRules.isBlank(status), SysUser::getStatus, status)
                .orderByDesc(SysUser::getId));
        Map<Long, List<SysUserDto.RoleRef>> roles = rolesOf(result.getRecords().stream().map(SysUser::getId).toList());
        return PageResult.of(result, u -> toItem(u, roles.getOrDefault(u.getId(), List.of())));
    }

    public SysUserDto.Item detail(long id) {
        SysUser user = mustExist(id);
        return toItem(user, rolesOf(List.of(id)).getOrDefault(id, List.of()));
    }

    @Transactional
    public SysUserDto.TempPasswordResponse create(AdminPrincipal me, SysUserDto.CreateRequest request, ClientInfo client) {
        String username = TextRules.trim(request.username());
        require(CredentialRules.checkUsername(username));
        require(SysRules.checkRealName(request.realName()));
        String phone = normalizePhone(request.phone());
        List<Long> roleIds = distinct(request.roleIds());
        if (!roleIds.isEmpty() && !me.hasPermission("role:assign")) {
            throw new BizException(ErrorCode.FORBIDDEN, "没有给账号分配角色的权限");
        }
        if (userMapper.exists(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username))) {
            throw BizException.conflict("登录名已被使用");
        }
        checkMember(request.memberId(), null);
        checkAssignableRoles(me, roleIds);

        String tempPassword = TempPasswords.generate(RANDOM);
        LocalDateTime expiresAt = LocalDateTime.now(clock).plus(TempPasswords.VALIDITY);
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(tempPassword));
        user.setRealName(TextRules.trim(request.realName()));
        user.setPhone(phone);
        user.setMemberId(request.memberId());
        user.setStatus(SysConstants.STATUS_ENABLED);
        user.setMustChangePassword(true);
        user.setTempPasswordExpiresAt(expiresAt);
        userMapper.insert(user);
        insertRoles(user.getId(), roleIds);

        operationLog.record(me.id(), "sys_user", "create", "sys_user", user.getId(),
                detail("username", username, "roleIds", roleIds), client);
        log.info("新建后台账号 id={} username={} roles={}", user.getId(), username, roleIds);
        return new SysUserDto.TempPasswordResponse(user.getId(), username, tempPassword, expiresAt);
    }

    @Transactional
    public void update(AdminPrincipal me, long id, SysUserDto.UpdateRequest request, ClientInfo client) {
        mustExist(id);
        require(SysRules.checkRealName(request.realName()));
        String phone = normalizePhone(request.phone());
        checkMember(request.memberId(), id);
        updateUser(id, w -> w
                .set(SysUser::getRealName, TextRules.trim(request.realName()))
                .set(SysUser::getPhone, phone)
                .set(SysUser::getMemberId, request.memberId()));
        operationLog.record(me.id(), "sys_user", "update", "sys_user", id, null, client);
    }

    @Transactional
    public void setEnabled(AdminPrincipal me, long id, boolean enabled, ClientInfo client) {
        if (id == me.id()) {
            throw BizException.badRequest("不能停用或启用自己的账号");
        }
        SysUser user = mustExist(id);
        String target = enabled ? SysConstants.STATUS_ENABLED : SysConstants.STATUS_DISABLED;
        if (target.equals(user.getStatus())) {
            return;
        }
        privileges.requireSuperAdminIfTargetIs(me, id, "只有超级管理员可以停用或启用超级管理员");
        if (!enabled && privileges.isSuperAdmin(id) && privileges.enabledSuperAdmins() <= 1) {
            throw BizException.badRequest("不能停用最后一名超级管理员");
        }
        updateUser(id, w -> w.set(SysUser::getStatus, target));
        if (!enabled) {
            refreshTokenService.revokeAll(TokenRealm.ADMIN, id, RefreshTokenService.REASON_DISABLED);
        }
        operationLog.record(me.id(), "sys_user", enabled ? "enable" : "disable", "sys_user", id, null, client);
        log.info("后台账号已{} id={}", enabled ? "启用" : "停用", id);
    }

    @Transactional
    public SysUserDto.TempPasswordResponse resetPassword(AdminPrincipal me, long id, ClientInfo client) {
        if (id == me.id()) {
            throw BizException.badRequest("请在右上角的“修改密码”里修改自己的密码");
        }
        SysUser user = mustExist(id);
        privileges.requireSuperAdminIfTargetIs(me, id, "只有超级管理员可以重置超级管理员的密码");
        String tempPassword = TempPasswords.generate(RANDOM);
        LocalDateTime expiresAt = LocalDateTime.now(clock).plus(TempPasswords.VALIDITY);
        updateUser(id, w -> w
                .set(SysUser::getPasswordHash, passwordEncoder.encode(tempPassword))
                .set(SysUser::getMustChangePassword, true)
                .set(SysUser::getTempPasswordExpiresAt, expiresAt));
        refreshTokenService.revokeAll(TokenRealm.ADMIN, id, RefreshTokenService.REASON_PASSWORD_RESET);
        operationLog.record(me.id(), "sys_user", "reset_password", "sys_user", id, null, client);
        log.info("已重置后台账号密码 id={}", id);
        return new SysUserDto.TempPasswordResponse(id, user.getUsername(), tempPassword, expiresAt);
    }

    @Transactional
    public void assignRoles(AdminPrincipal me, long id, List<Long> requestedRoleIds, ClientInfo client) {
        if (id == me.id()) {
            throw BizException.badRequest("不能修改自己的角色，请让其他管理员操作");
        }
        SysUser user = mustExist(id);
        List<Long> roleIds = distinct(requestedRoleIds);
        privileges.requireSuperAdminIfTargetIs(me, id, "只有超级管理员可以调整超级管理员的角色");
        List<SysRole> roles = checkAssignableRoles(me, roleIds);
        boolean keepsSuperAdmin = roles.stream().anyMatch(r -> SysConstants.ROLE_SUPER_ADMIN.equals(r.getCode()));
        if (!keepsSuperAdmin && privileges.isSuperAdmin(id)
                && SysConstants.STATUS_ENABLED.equals(user.getStatus()) && privileges.enabledSuperAdmins() <= 1) {
            throw BizException.badRequest("不能撤销最后一名超级管理员");
        }
        List<Long> before = userRoleMapper.selectList(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, id))
                .stream().map(SysUserRole::getRoleId).sorted().toList();
        userRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, id));
        insertRoles(id, roleIds);
        operationLog.record(me.id(), "sys_user", "assign_role", "sys_user", id,
                detail("before", before, "after", roleIds.stream().sorted().toList()), client);
        log.info("已调整后台账号角色 id={} before={} after={}", id, before, roleIds);
    }

    // ------------------------------------------------------------------ 内部

    /** 角色必须存在且启用；授予 super_admin 要求操作人是超级管理员；非超级管理员不能授出自己没有的权限。 */
    private List<SysRole> checkAssignableRoles(AdminPrincipal me, List<Long> roleIds) {
        if (roleIds.isEmpty()) {
            return List.of();
        }
        List<SysRole> roles = roleMapper.selectByIds(roleIds);
        if (roles.size() != roleIds.size()) {
            throw BizException.badRequest("角色不存在，请刷新后重试");
        }
        if (roles.stream().anyMatch(r -> !SysConstants.STATUS_ENABLED.equals(r.getStatus()))) {
            throw BizException.badRequest("不能分配已停用的角色");
        }
        boolean grantsSuperAdmin = roles.stream().anyMatch(r -> SysConstants.ROLE_SUPER_ADMIN.equals(r.getCode()));
        if (grantsSuperAdmin && !privileges.isSuperAdmin(me.id())) {
            throw new BizException(ErrorCode.FORBIDDEN, "只有超级管理员可以授予超级管理员角色");
        }
        Set<String> codes = new LinkedHashSet<>();
        for (SysRole role : roles) {
            codes.addAll(privileges.permissionCodesOfRole(role.getId()));
        }
        privileges.requireCanGrant(me, codes);
        return roles;
    }

    private void checkMember(Long memberId, Long selfId) {
        if (memberId == null) {
            return;
        }
        if (memberMapper.selectById(memberId) == null) {
            throw BizException.badRequest("关联的会员不存在");
        }
        boolean taken = userMapper.exists(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getMemberId, memberId)
                .ne(selfId != null, SysUser::getId, selfId));
        if (taken) {
            throw BizException.conflict("这个会员已关联其他后台账号");
        }
    }

    private void insertRoles(long userId, Collection<Long> roleIds) {
        for (Long roleId : roleIds) {
            SysUserRole link = new SysUserRole();
            link.setUserId(userId);
            link.setRoleId(roleId);
            userRoleMapper.insert(link);
        }
    }

    /** 用条件更新改指定列（可以改成 null），并显式写入修改人与修改时间。 */
    private void updateUser(long id, Consumer<LambdaUpdateWrapper<SysUser>> sets) {
        LambdaUpdateWrapper<SysUser> wrapper = new LambdaUpdateWrapper<SysUser>().eq(SysUser::getId, id);
        sets.accept(wrapper);
        wrapper.set(SysUser::getUpdateUser, OperatorContext.adminUserId())
                .set(SysUser::getUpdateTime, LocalDateTime.now(clock));
        userMapper.update(null, wrapper);
    }

    private SysUser mustExist(long id) {
        SysUser user = userMapper.selectById(id);
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "后台账号不存在");
        }
        return user;
    }

    private Map<Long, List<SysUserDto.RoleRef>> rolesOf(List<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        List<SysUserRole> links = userRoleMapper.selectList(new LambdaQueryWrapper<SysUserRole>()
                .in(SysUserRole::getUserId, userIds));
        if (links.isEmpty()) {
            return Map.of();
        }
        Map<Long, SysRole> roles = new HashMap<>();
        for (SysRole role : roleMapper.selectByIds(links.stream().map(SysUserRole::getRoleId).distinct().toList())) {
            roles.put(role.getId(), role);
        }
        Map<Long, List<SysUserDto.RoleRef>> result = new HashMap<>();
        for (SysUserRole link : links) {
            SysRole role = roles.get(link.getRoleId());
            if (role != null) {
                result.computeIfAbsent(link.getUserId(), k -> new ArrayList<>())
                        .add(new SysUserDto.RoleRef(role.getId(), role.getCode(), role.getName()));
            }
        }
        return result;
    }

    private static SysUserDto.Item toItem(SysUser u, List<SysUserDto.RoleRef> roles) {
        return new SysUserDto.Item(u.getId(), u.getUsername(), u.getRealName(), u.getPhone(), u.getMemberId(),
                u.getStatus(), Boolean.TRUE.equals(u.getMustChangePassword()), u.getLastLoginTime(), u.getLastLoginIp(),
                roles, u.getCreateTime());
    }

    private static String normalizePhone(String phone) {
        String p = TextRules.trim(phone);
        if (p.isEmpty()) {
            return null;
        }
        if (!MemberProfileRules.isMainlandPhone(p)) {
            throw BizException.badRequest("请输入 11 位中国大陆手机号");
        }
        return p;
    }

    private static List<Long> distinct(List<Long> ids) {
        if (ids == null) {
            return List.of();
        }
        return ids.stream().filter(Objects::nonNull).distinct().toList();
    }

    private static void require(String error) {
        if (error != null) {
            throw BizException.badRequest(error);
        }
    }

    private static Map<String, Object> detail(Object... keyValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            map.put((String) keyValues[i], keyValues[i + 1]);
        }
        return map;
    }
}
