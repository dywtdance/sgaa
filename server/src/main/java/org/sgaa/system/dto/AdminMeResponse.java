package org.sgaa.system.dto;

import java.util.List;

import org.sgaa.system.rule.MenuTree;

/**
 * 当前后台账号。前端据此渲染侧边栏（menus）、拦截路由（routes）、控制按钮显示（permissions，v-perm 指令）。
 * 前端的这些控制只为体验，真正的权限校验在后端每个接口上。
 *
 * @param permissions 权限编码，已排序
 * @param menus       侧边栏菜单树
 * @param routes      可进入的页面路由 name（含不在侧边栏显示的）
 */
public record AdminMeResponse(long id, String username, String realName, boolean mustChangePassword,
        List<String> permissions, List<MenuTree.Node> menus, List<String> routes) {
}
