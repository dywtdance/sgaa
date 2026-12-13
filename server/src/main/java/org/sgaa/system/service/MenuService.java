package org.sgaa.system.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.context.OperatorContext;
import org.sgaa.common.text.TextRules;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.system.dto.MenuDto;
import org.sgaa.system.entity.SysMenu;
import org.sgaa.system.entity.SysMenuPermission;
import org.sgaa.system.entity.SysPermission;
import org.sgaa.system.mapper.SysMenuMapper;
import org.sgaa.system.mapper.SysMenuPermissionMapper;
import org.sgaa.system.mapper.SysPermissionMapper;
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
 * 菜单管理：只调整名称、图标、排序、分组、是否显示、是否启用。菜单与权限由开发在迁移脚本里登记，后台不能新建或删除。
 * 管理账号、角色、菜单的三个页面及其所在目录不能停用或隐藏（{@link SysRules#PROTECTED_ROUTES}），防止后台被改到无法恢复。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MenuService {

    private final SysMenuMapper menuMapper;
    private final SysPermissionMapper permissionMapper;
    private final SysMenuPermissionMapper menuPermissionMapper;
    private final OperationLogService operationLog;
    private final Clock clock;

    public List<MenuDto.Node> tree() {
        List<SysMenu> menus = new ArrayList<>(menuMapper.selectList(null));
        menus.sort(Comparator.comparing((SysMenu m) -> m.getSort() == null ? 0 : m.getSort()).thenComparing(SysMenu::getId));
        Map<Long, String> codes = new HashMap<>();
        for (SysPermission p : permissionMapper.selectList(null)) {
            codes.put(p.getId(), p.getCode());
        }
        Map<Long, List<String>> permissionsByMenu = new HashMap<>();
        for (SysMenuPermission link : menuPermissionMapper.selectList(null)) {
            String code = codes.get(link.getPermissionId());
            if (code != null) {
                permissionsByMenu.computeIfAbsent(link.getMenuId(), k -> new ArrayList<>()).add(code);
            }
        }
        permissionsByMenu.values().forEach(list -> list.sort(String::compareTo));
        Map<Long, List<SysMenu>> children = new HashMap<>();
        for (SysMenu m : menus) {
            children.computeIfAbsent(parentOf(m), k -> new ArrayList<>()).add(m);
        }
        return build(0L, children, permissionsByMenu);
    }

    @Transactional
    public void update(AdminPrincipal me, long id, MenuDto.UpdateRequest request, ClientInfo client) {
        SysMenu menu = menuMapper.selectById(id);
        if (menu == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "菜单不存在");
        }
        require(SysRules.checkName(request.name(), SysRules.MENU_NAME_MAX, "菜单名称"));
        require(SysRules.checkRemark(request.remark()));
        String icon = blankToNull(request.icon());
        if (!SysRules.isValidIcon(icon)) {
            throw BizException.badRequest("图标名称不正确");
        }
        String status = request.status();
        if (!SysConstants.STATUS_ENABLED.equals(status) && !SysConstants.STATUS_DISABLED.equals(status)) {
            throw BizException.badRequest("状态只能是启用或停用");
        }
        boolean isDir = MenuTree.TYPE_DIR.equals(menu.getType());
        long parentId = resolveParent(menu, isDir, request.parentId());

        boolean hiding = SysConstants.STATUS_DISABLED.equals(status) || !request.visible();
        if (hiding && !SysRules.canDisableOrHide(menu.getRouteName(), isDir && containsProtected(id))) {
            throw BizException.badRequest("这个菜单用于管理账号、角色和菜单，不能停用或隐藏");
        }
        if (!isDir && SysRules.PROTECTED_ROUTES.contains(menu.getRouteName()) && parentId != 0) {
            SysMenu parent = menuMapper.selectById(parentId);
            if (!SysConstants.STATUS_ENABLED.equals(parent.getStatus()) || !Boolean.TRUE.equals(parent.getVisible())) {
                throw BizException.badRequest("这个菜单用于管理账号、角色和菜单，不能移到已停用或隐藏的目录");
            }
        }

        menuMapper.update(null, new LambdaUpdateWrapper<SysMenu>()
                .set(SysMenu::getName, TextRules.trim(request.name()))
                .set(SysMenu::getIcon, icon)
                .set(SysMenu::getSort, request.sort())
                .set(SysMenu::getVisible, request.visible())
                .set(SysMenu::getStatus, status)
                .set(SysMenu::getParentId, parentId)
                .set(SysMenu::getRemark, blankToNull(request.remark()))
                .set(SysMenu::getUpdateUser, OperatorContext.adminUserId())
                .set(SysMenu::getUpdateTime, LocalDateTime.now(clock))
                .eq(SysMenu::getId, id));
        operationLog.record(me.id(), "menu", "update", "sys_menu", id,
                Map.of("name", TextRules.trim(request.name()), "status", status, "visible", request.visible(),
                        "parentId", parentId), client);
        log.info("修改菜单 id={} status={} visible={}", id, status, request.visible());
    }

    /** 目录固定在第一级；页面可以放在第一级（0）或某个目录下。 */
    private long resolveParent(SysMenu menu, boolean isDir, Long requested) {
        if (requested == null) {
            return parentOf(menu);
        }
        if (isDir) {
            if (requested != 0) {
                throw BizException.badRequest("目录只能放在第一级");
            }
            return 0;
        }
        if (requested == 0) {
            return 0;
        }
        SysMenu parent = menuMapper.selectById(requested);
        if (parent == null || !MenuTree.TYPE_DIR.equals(parent.getType())) {
            throw BizException.badRequest("只能把页面放到目录下");
        }
        return requested;
    }

    private boolean containsProtected(long dirId) {
        return menuMapper.selectList(new LambdaQueryWrapper<SysMenu>()
                        .eq(SysMenu::getParentId, dirId))
                .stream().anyMatch(m -> m.getRouteName() != null && SysRules.PROTECTED_ROUTES.contains(m.getRouteName()));
    }

    private List<MenuDto.Node> build(long parentId, Map<Long, List<SysMenu>> children, Map<Long, List<String>> permissions) {
        List<MenuDto.Node> nodes = new ArrayList<>();
        for (SysMenu m : children.getOrDefault(parentId, List.of())) {
            boolean isDir = MenuTree.TYPE_DIR.equals(m.getType());
            List<MenuDto.Node> sub = isDir ? build(m.getId(), children, permissions) : List.of();
            boolean locked = !SysRules.canDisableOrHide(m.getRouteName(),
                    isDir && children.getOrDefault(m.getId(), List.of()).stream()
                            .anyMatch(c -> c.getRouteName() != null && SysRules.PROTECTED_ROUTES.contains(c.getRouteName())));
            nodes.add(new MenuDto.Node(m.getId(), parentOf(m), m.getType(), m.getName(), m.getIcon(), m.getRouteName(),
                    m.getSort() == null ? 0 : m.getSort(), Boolean.TRUE.equals(m.getVisible()), m.getStatus(), m.getRemark(),
                    permissions.getOrDefault(m.getId(), List.of()), locked, sub));
        }
        return nodes;
    }

    private static long parentOf(SysMenu m) {
        return m.getParentId() == null ? 0L : m.getParentId();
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
