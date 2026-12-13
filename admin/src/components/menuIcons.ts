// 侧边栏可用的图标。sys_menu.icon 存 Element Plus 图标名；只登记用得到的，避免把整个图标库打包进来。
// 在菜单管理里给目录换图标时，只能从这里选。
import type { Component } from 'vue'
import {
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
