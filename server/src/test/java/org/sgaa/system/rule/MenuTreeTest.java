package org.sgaa.system.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.sgaa.system.entity.SysMenu;

class MenuTreeTest {

    // 与 V2 种子数据同构的一小部分
    private static final List<SysMenu> MENUS = List.of(
            dir(1, "会员管理", 10),
            page(11, 1, "会员审核", "MemberList", 10, true),
            dir(2, "内容管理", 20),
            page(21, 2, "文章与富文本", "ArticleList", 10, true),
            page(22, 2, "照片墙管理", "PhotoList", 20, true),
            page(25, 2, "文章编辑", "ArticleEdit", 30, false),
            dir(5, "系统管理", 90),
            page(51, 5, "后台账号", "SysUserList", 10, true));

    @Test
    void onlyGrantedPagesAndTheirDirectoriesAppear() {
        MenuTree.Result r = MenuTree.build(MENUS, Set.of(21L, 22L));
        assertEquals(1, r.sidebar().size());
        MenuTree.Node content = r.sidebar().get(0);
        assertEquals("内容管理", content.name());
        assertEquals("dir", content.type());
        assertEquals(List.of("ArticleList", "PhotoList"), content.children().stream().map(MenuTree.Node::routeName).toList());
        assertEquals(List.of("ArticleList", "PhotoList"), r.routeNames());
    }

    @Test
    void directoriesAreOrderedBySortAndGrantingADirAloneShowsNothing() {
        MenuTree.Result r = MenuTree.build(MENUS, Set.of(51L, 11L, 2L));
        assertEquals(List.of("会员管理", "系统管理"), r.sidebar().stream().map(MenuTree.Node::name).toList());
        assertEquals(List.of("MemberList", "SysUserList"), r.routeNames());
    }

    @Test
    void hiddenPagesAreRoutableButNotInSidebar() {
        MenuTree.Result r = MenuTree.build(MENUS, Set.of(25L));
        assertTrue(r.sidebar().isEmpty());
        assertEquals(List.of("ArticleEdit"), r.routeNames());
    }

    @Test
    void disabledDirectoryDisablesItsPages() {
        // 目录 2 停用：不在启用列表里
        List<SysMenu> enabled = MENUS.stream().filter(m -> m.getId() != 2L).toList();
        MenuTree.Result r = MenuTree.build(enabled, Set.of(21L, 11L));
        assertEquals(List.of("会员管理"), r.sidebar().stream().map(MenuTree.Node::name).toList());
        assertEquals(List.of("MemberList"), r.routeNames());
    }

    @Test
    void topLevelPageAndEmptyGrant() {
        SysMenu dashboard = page(99, 0, "首页", "Dashboard", 0, true);
        List<SysMenu> menus = new java.util.ArrayList<>(MENUS);
        menus.add(dashboard);
        MenuTree.Result r = MenuTree.build(menus, Set.of(99L, 11L));
        assertEquals(List.of("首页", "会员管理"), r.sidebar().stream().map(MenuTree.Node::name).toList());
        assertTrue(r.sidebar().get(0).children().isEmpty());
        assertTrue(MenuTree.build(MENUS, Set.of()).sidebar().isEmpty());
    }

    private static SysMenu dir(long id, String name, int sort) {
        SysMenu m = new SysMenu();
        m.setId(id);
        m.setParentId(0L);
        m.setType("dir");
        m.setName(name);
        m.setIcon("Folder");
        m.setSort(sort);
        m.setVisible(true);
        m.setStatus("enabled");
        return m;
    }

    private static SysMenu page(long id, long parentId, String name, String route, int sort, boolean visible) {
        SysMenu m = new SysMenu();
        m.setId(id);
        m.setParentId(parentId);
        m.setType("menu");
        m.setName(name);
        m.setRouteName(route);
        m.setSort(sort);
        m.setVisible(visible);
        m.setStatus("enabled");
        return m;
    }
}
