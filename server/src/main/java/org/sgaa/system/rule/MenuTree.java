package org.sgaa.system.rule;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.sgaa.system.entity.SysMenu;

/**
 * 由“全部启用的菜单”和“账号被授予的菜单”算出侧边栏与可进入的页面。纯函数，单元测试见 MenuTreeTest。
 *
 * <ul>
 *   <li>只看页面（type = menu）是否被授予；目录（dir）只用来分组，有被授予的页面时自动显示；</li>
 *   <li>页面及其所有上级目录都必须是启用状态：停用一个目录，整组页面都不可用；</li>
 *   <li>{@code visible = 0} 的页面能进入（出现在 routeNames），但不显示在侧边栏；</li>
 *   <li>同级按 sort、id 排序；没有可显示页面的目录不出现。</li>
 * </ul>
 */
public final class MenuTree {

    public static final String TYPE_DIR = "dir";
    public static final String TYPE_MENU = "menu";

    /**
     * 侧边栏节点。
     *
     * @param routeName 页面对应 admin 前端路由 name；目录为 null
     * @param children  目录的下级；页面为空列表
     */
    public record Node(long id, String type, String name, String icon, String routeName, List<Node> children) {
    }

    /**
     * @param sidebar    侧边栏
     * @param routeNames 可进入的页面路由 name（含不在侧边栏显示的），前端路由守卫据此放行
     */
    public record Result(List<Node> sidebar, List<String> routeNames) {
    }

    private static final Comparator<SysMenu> ORDER = Comparator
            .comparing((SysMenu m) -> m.getSort() == null ? 0 : m.getSort())
            .thenComparing(SysMenu::getId);

    private MenuTree() {
    }

    /**
     * @param enabledMenus 全部 status = enabled 的菜单
     * @param grantedIds   账号的启用角色被授予的菜单 id
     */
    public static Result build(List<SysMenu> enabledMenus, Set<Long> grantedIds) {
        Map<Long, SysMenu> byId = new HashMap<>();
        Map<Long, List<SysMenu>> childrenOf = new HashMap<>();
        for (SysMenu m : enabledMenus) {
            byId.put(m.getId(), m);
        }
        List<SysMenu> usablePages = new ArrayList<>();
        for (SysMenu m : enabledMenus) {
            if (TYPE_MENU.equals(m.getType()) && grantedIds.contains(m.getId()) && ancestorsEnabled(m, byId)) {
                usablePages.add(m);
            }
        }
        usablePages.sort(ORDER);
        List<String> routeNames = usablePages.stream().map(SysMenu::getRouteName).filter(Objects::nonNull).toList();

        // 把可显示的页面及其上级目录挂到各自的父节点下
        for (SysMenu page : usablePages) {
            if (!Boolean.TRUE.equals(page.getVisible())) {
                continue;
            }
            SysMenu node = page;
            while (node != null) {
                long parentId = parentId(node);
                List<SysMenu> siblings = childrenOf.computeIfAbsent(parentId, k -> new ArrayList<>());
                if (siblings.contains(node)) {
                    break;
                }
                siblings.add(node);
                node = parentId == 0 ? null : byId.get(parentId);
            }
        }
        return new Result(children(0L, childrenOf), routeNames);
    }

    private static List<Node> children(long parentId, Map<Long, List<SysMenu>> childrenOf) {
        List<SysMenu> list = new ArrayList<>(childrenOf.getOrDefault(parentId, List.of()));
        list.sort(ORDER);
        List<Node> nodes = new ArrayList<>();
        for (SysMenu m : list) {
            List<Node> sub = TYPE_DIR.equals(m.getType()) ? children(m.getId(), childrenOf) : List.of();
            if (TYPE_DIR.equals(m.getType()) && sub.isEmpty()) {
                continue;
            }
            nodes.add(new Node(m.getId(), m.getType(), m.getName(), m.getIcon(), m.getRouteName(), sub));
        }
        return nodes;
    }

    private static boolean ancestorsEnabled(SysMenu menu, Map<Long, SysMenu> byId) {
        long parentId = parentId(menu);
        int depth = 0;
        while (parentId != 0) {
            SysMenu parent = byId.get(parentId);
            if (parent == null || ++depth > 10) {
                // 上级停用（不在启用列表里）或数据成环
                return false;
            }
            parentId = parentId(parent);
        }
        return true;
    }

    private static long parentId(SysMenu menu) {
        return menu.getParentId() == null ? 0L : menu.getParentId();
    }
}
