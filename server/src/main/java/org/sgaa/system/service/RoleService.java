package org.sgaa.system.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.context.OperatorContext;
import org.sgaa.common.text.TextRules;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.system.dto.RoleDto;
import org.sgaa.system.entity.SysMenu;
import org.sgaa.system.entity.SysMenuPermission;
import org.sgaa.system.entity.SysPermission;
import org.sgaa.system.entity.SysRole;
import org.sgaa.system.entity.SysRoleMenu;
import org.sgaa.system.entity.SysRolePermission;
import org.sgaa.system.entity.SysUserRole;
import org.sgaa.system.mapper.SysMenuMapper;
import org.sgaa.system.mapper.SysMenuPermissionMapper;
import org.sgaa.system.mapper.SysPermissionMapper;
import org.sgaa.system.mapper.SysRoleMapper;
import org.sgaa.system.mapper.SysRoleMenuMapper;
import org.sgaa.system.mapper.SysRolePermissionMapper;
import org.sgaa.system.mapper.SysUserRoleMapper;
import org.sgaa.system.rule.MenuTree;
import org.sgaa.system.rule.SysConstants;
import org.sgaa.system.rule.SysRules;
import org.sgaa.system.security.AdminPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 角色管理：角色能看到哪些菜单（sys_role_menu）、能做哪些操作（sys_role_permission）。
 *
 * <ul>
 *   <li>内置角色（super_admin）不可删除，菜单、权限、状态不可修改，只能改名称、备注和排序；</li>
 *   <li>还有账号在用的角色不能删除，先取消分配；</li>
 *   <li>非超级管理员不能授出自己没有的权限（{@link SysPrivileges}）。</li>
 * </ul>
 * 菜单与权限本身由开发在迁移脚本里登记，这里只做勾选。勾选菜单时自动带上它的 :view 权限、勾选操作时自动带上所属菜单，
 * 由前端在勾选时完成；后端只校验 id 存在。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RoleService {

    private final SysRoleMapper roleMapper;
    private final SysMenuMapper menuMapper;
    private final SysPermissionMapper permissionMapper;
    private final SysMenuPermissionMapper menuPermissionMapper;
    private final SysRoleMenuMapper roleMenuMapper;
    private final SysRolePermissionMapper rolePermissionMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysPrivileges privileges;
    private final OperationLogService operationLog;
    private final Clock clock;

    public List<RoleDto.Item> list() {
        return roleMapper.selectList(new LambdaQueryWrapper<SysRole>().orderByAsc(SysRole::getSort).orderByAsc(SysRole::getId))
                .stream()
                .map(r -> new RoleDto.Item(r.getId(), r.getCode(), r.getName(), r.getRemark(),
                        Boolean.TRUE.equals(r.getBuiltin()), r.getStatus(), sortOf(r.getSort()), userCount(r.getId())))
                .toList();
    }

    public RoleDto.Detail detail(long id) {
        SysRole role = mustExist(id);
        return new RoleDto.Detail(role.getId(), role.getCode(), role.getName(), role.getRemark(),
                Boolean.TRUE.equals(role.getBuiltin()), role.getStatus(), sortOf(role.getSort()),
                menuIdsOf(id), permissionIdsOf(id));
    }

    public List<RoleDto.Option> options() {
        return roleMapper.selectList(new LambdaQueryWrapper<SysRole>()
                        .eq(SysRole::getStatus, SysConstants.STATUS_ENABLED)
                        .orderByAsc(SysRole::getSort).orderByAsc(SysRole::getId))
                .stream()
                .map(r -> new RoleDto.Option(r.getId(), r.getCode(), r.getName(), Boolean.TRUE.equals(r.getBuiltin())))
                .toList();
    }

    /** 勾选权限用的树：一级目录，二级页面，页面下挂操作权限。停用的菜单也列出（标记 enabled=false）。 */
    public List<RoleDto.PermissionNode> permissionTree() {
        Comparator<SysMenu> order = Comparator.comparing((SysMenu m) -> sortOf(m.getSort())).thenComparing(SysMenu::getId);
        List<SysMenu> menus = new ArrayList<>(menuMapper.selectList(null));
        menus.sort(order);
        Map<Long, SysPermission> permissions = new HashMap<>();
        for (SysPermission p : permissionMapper.selectList(null)) {
            permissions.put(p.getId(), p);
        }
        Map<Long, List<RoleDto.Permission>> byMenu = new HashMap<>();
        for (SysMenuPermission link : menuPermissionMapper.selectList(null)) {
            SysPermission p = permissions.get(link.getPermissionId());
            if (p != null) {
                byMenu.computeIfAbsent(link.getMenuId(), k -> new ArrayList<>())
                        .add(new RoleDto.Permission(p.getId(), p.getCode(), p.getName(), p.getRemark()));
            }
        }
        Map<Long, Integer> permissionSort = new HashMap<>();
        permissions.values().forEach(p -> permissionSort.put(p.getId(), sortOf(p.getSort())));
        byMenu.values().forEach(list -> list.sort(Comparator.comparing((RoleDto.Permission p) -> permissionSort.get(p.id()))
                .thenComparing(RoleDto.Permission::id)));

        Map<Long, List<SysMenu>> children = new LinkedHashMap<>();
        for (SysMenu m : menus) {
            children.computeIfAbsent(m.getParentId() == null ? 0L : m.getParentId(), k -> new ArrayList<>()).add(m);
        }
        return buildTree(0L, children, byMenu);
    }

    @Transactional
    public long create(AdminPrincipal me, RoleDto.SaveRequest request, ClientInfo client) {
        String code = request.code() == null ? null : request.code().trim();
        require(SysRules.checkRoleCode(code));
        validateBasics(request);
        if (roleMapper.exists(new LambdaQueryWrapper<SysRole>().eq(SysRole::getCode, code))) {
            throw BizException.conflict("角色编码已被使用");
        }
        Set<Long> menuIds = checkMenuIds(request.menuIds());
        Set<Long> permissionIds = checkPermissionIds(request.permissionIds());
        privileges.requireCanGrant(me, permissionCodes(permissionIds));

        SysRole role = new SysRole();
        role.setCode(code);
        role.setName(TextRules.trim(request.name()));
        role.setRemark(blankToNull(request.remark()));
        role.setBuiltin(false);
        role.setStatus(request.status());
        role.setSort(request.sort());
        roleMapper.insert(role);
        replaceLinks(role.getId(), menuIds, permissionIds);
        operationLog.record(me.id(), "role", "create", "sys_role", role.getId(),
                Map.of("code", code, "menus", menuIds.size(), "permissions", permissionIds.size()), client);
        log.info("新建角色 id={} code={}", role.getId(), code);
        return role.getId();
    }

    @Transactional
    public void update(AdminPrincipal me, long id, RoleDto.SaveRequest request, ClientInfo client) {
        SysRole role = mustExist(id);
        validateBasics(request);
        Set<Long> menuIds = checkMenuIds(request.menuIds());
        Set<Long> permissionIds = checkPermissionIds(request.permissionIds());
        boolean builtin = Boolean.TRUE.equals(role.getBuiltin());
        if (builtin) {
            boolean linksChanged = !menuIds.equals(new HashSet<>(menuIdsOf(id)))
                    || !permissionIds.equals(new HashSet<>(permissionIdsOf(id)));
            if (linksChanged || !SysConstants.STATUS_ENABLED.equals(request.status())) {
                throw BizException.badRequest("内置角色的菜单、权限和状态不可修改");
            }
        } else {
            privileges.requireCanGrant(me, permissionCodes(permissionIds));
        }

        String status = builtin ? role.getStatus() : request.status();
        roleMapper.update(null, new LambdaUpdateWrapper<SysRole>()
                .set(SysRole::getName, TextRules.trim(request.name()))
                .set(SysRole::getRemark, blankToNull(request.remark()))
                .set(SysRole::getSort, request.sort())
                .set(SysRole::getStatus, status)
                .set(SysRole::getUpdateUser, OperatorContext.adminUserId())
                .set(SysRole::getUpdateTime, LocalDateTime.now(clock))
                .eq(SysRole::getId, id));
        if (!builtin) {
            replaceLinks(id, menuIds, permissionIds);
        }
        operationLog.record(me.id(), "role", "update", "sys_role", id,
                Map.of("code", role.getCode(), "status", status, "menus", menuIds.size(),
                        "permissions", permissionIds.size()), client);
        log.info("修改角色 id={} code={}", id, role.getCode());
    }

    @Transactional
    public void delete(AdminPrincipal me, long id, ClientInfo client) {
        SysRole role = mustExist(id);
        if (Boolean.TRUE.equals(role.getBuiltin())) {
            throw BizException.badRequest("内置角色不可删除");
        }
        long users = userCount(id);
        if (users > 0) {
            throw BizException.conflict("还有 " + users + " 个后台账号在用这个角色，请先取消分配");
        }
        roleMenuMapper.delete(new LambdaQueryWrapper<SysRoleMenu>().eq(SysRoleMenu::getRoleId, id));
        rolePermissionMapper.delete(new LambdaQueryWrapper<SysRolePermission>().eq(SysRolePermission::getRoleId, id));
        roleMapper.deleteById(id);
        operationLog.record(me.id(), "role", "delete", "sys_role", id, Map.of("code", role.getCode()), client);
        log.info("删除角色 id={} code={}", id, role.getCode());
    }

    // ------------------------------------------------------------------ 内部

    private List<RoleDto.PermissionNode> buildTree(long parentId, Map<Long, List<SysMenu>> children,
            Map<Long, List<RoleDto.Permission>> byMenu) {
        List<RoleDto.PermissionNode> nodes = new ArrayList<>();
        for (SysMenu m : children.getOrDefault(parentId, List.of())) {
            List<RoleDto.PermissionNode> sub = MenuTree.TYPE_DIR.equals(m.getType())
                    ? buildTree(m.getId(), children, byMenu)
                    : List.of();
            nodes.add(new RoleDto.PermissionNode(m.getId(), m.getType(), m.getName(), m.getRouteName(),
                    SysConstants.STATUS_ENABLED.equals(m.getStatus()), byMenu.getOrDefault(m.getId(), List.of()), sub));
        }
        return nodes;
    }

    private void validateBasics(RoleDto.SaveRequest request) {
        require(SysRules.checkName(request.name(), SysRules.ROLE_NAME_MAX, "角色名称"));
        require(SysRules.checkRemark(request.remark()));
        if (!SysConstants.STATUS_ENABLED.equals(request.status()) && !SysConstants.STATUS_DISABLED.equals(request.status())) {
            throw BizException.badRequest("状态只能是启用或停用");
        }
    }

    private Set<Long> checkMenuIds(List<Long> ids) {
        Set<Long> set = toSet(ids);
        if (!set.isEmpty() && menuMapper.selectByIds(set).size() != set.size()) {
            throw BizException.badRequest("菜单不存在，请刷新后重试");
        }
        return set;
    }

    private Set<Long> checkPermissionIds(List<Long> ids) {
        Set<Long> set = toSet(ids);
        if (!set.isEmpty() && permissionMapper.selectByIds(set).size() != set.size()) {
            throw BizException.badRequest("权限不存在，请刷新后重试");
        }
        return set;
    }

    private List<String> permissionCodes(Set<Long> permissionIds) {
        return permissionIds.isEmpty() ? List.of()
                : permissionMapper.selectByIds(permissionIds).stream().map(SysPermission::getCode).toList();
    }

    private void replaceLinks(long roleId, Set<Long> menuIds, Set<Long> permissionIds) {
        roleMenuMapper.delete(new LambdaQueryWrapper<SysRoleMenu>().eq(SysRoleMenu::getRoleId, roleId));
        rolePermissionMapper.delete(new LambdaQueryWrapper<SysRolePermission>().eq(SysRolePermission::getRoleId, roleId));
        for (Long menuId : menuIds) {
            SysRoleMenu link = new SysRoleMenu();
            link.setRoleId(roleId);
            link.setMenuId(menuId);
            roleMenuMapper.insert(link);
        }
        for (Long permissionId : permissionIds) {
            SysRolePermission link = new SysRolePermission();
            link.setRoleId(roleId);
            link.setPermissionId(permissionId);
            rolePermissionMapper.insert(link);
        }
    }

    private List<Long> menuIdsOf(long roleId) {
        return roleMenuMapper.selectList(new LambdaQueryWrapper<SysRoleMenu>().eq(SysRoleMenu::getRoleId, roleId))
                .stream().map(SysRoleMenu::getMenuId).sorted().toList();
    }

    private List<Long> permissionIdsOf(long roleId) {
        return rolePermissionMapper.selectList(new LambdaQueryWrapper<SysRolePermission>().eq(SysRolePermission::getRoleId, roleId))
                .stream().map(SysRolePermission::getPermissionId).sorted().toList();
    }

    private long userCount(long roleId) {
        return userRoleMapper.selectCount(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getRoleId, roleId));
    }

    private SysRole mustExist(long id) {
        SysRole role = roleMapper.selectById(id);
        if (role == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "角色不存在");
        }
        return role;
    }

    private static Set<Long> toSet(List<Long> ids) {
        Set<Long> set = new HashSet<>();
        if (ids != null) {
            ids.stream().filter(Objects::nonNull).forEach(set::add);
        }
        return set;
    }

    private static int sortOf(Integer sort) {
        return sort == null ? 0 : sort;
    }

    private static String blankToNull(String s) {
        String t = TextRules.trim(s);
        return t.isEmpty() ? null : t;
    }

    private static void require(String error) {
        if (error != null) {
            throw BizException.badRequest(error);
        }
    }
}
