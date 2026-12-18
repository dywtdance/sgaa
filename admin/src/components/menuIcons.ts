// 侧边栏可用的图标。sys_menu.icon 存 Element Plus 图标名；只登记用得到的，避免把整个图标库打包进来。
// 在菜单管理里给目录换图标时，只能从这里选。
import type { Component } from 'vue'
import {
  Avatar,
  Brush,
  ChatLineSquare,
  CollectionTag,
  Grid,
  Key,
  Bell,
  Calendar,
  ChatDotRound,
  DataAnalysis,
  Document,
  Folder,
  House,
  Picture,
  Setting,
  Tickets,
  User,
} from '@element-plus/icons-vue'

export const menuIcons: Record<string, Component> = {
  Bell,
  Calendar,
  ChatDotRound,
  DataAnalysis,
  Document,
  Folder,
  House,
  Picture,
  Setting,
  Tickets,
  User,
}

export function menuIcon(name: string | null | undefined): Component {
  return (name && menuIcons[name]) || Folder
}

/**
 * 页面级菜单在库里不存图标（只有目录有）。侧边栏按路由名补一个前端图标，
 * 收起侧边栏时仍能凭图标辨认；没有登记的页面沿用所在目录的图标。
 */
const routeIcons: Record<string, Component> = {
  MemberList: User,
  ArticleList: Document,
  PhotoList: Picture,
  EventList: Calendar,
  CategoryList: CollectionTag,
  ModerationCenter: ChatDotRound,
  SiteSetting: Brush,
  SysUserList: Avatar,
  RoleList: Key,
  MenuList: Grid,
  OperationLog: Tickets,
  ServerMonitor: DataAnalysis,
  WechatConfig: ChatLineSquare,
}

export function routeIcon(routeName: string | null | undefined, fallback?: string | null): Component {
  return (routeName && routeIcons[routeName]) || menuIcon(fallback)
}
