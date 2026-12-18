// 后台页面。name 必须与 sys_menu.route_name 一致（server 的 V2__seed_base_data.sql 及之后的迁移脚本）：
// 后端按账号的角色返回可进入的 name 列表，路由守卫据此放行，侧边栏也按它生成。
// 新增页面：在这里加路由，同时在新的迁移脚本里登记 sys_menu 与 sys_permission（并授予 super_admin）。
import type { RouteRecordRaw } from 'vue-router'

const placeholder = () => import('@/views/PlaceholderView.vue')

export const pageRoutes: RouteRecordRaw[] = [
  {
    path: 'members',
    name: 'MemberList',
    component: () => import('@/views/member/MemberListView.vue'),
    meta: { title: '会员审核', menu: true },
  },
  { path: 'articles', name: 'ArticleList', component: () => import('@/views/article/ArticleListView.vue'), meta: { title: '文章与富文本', menu: true } },
  { path: 'photos', name: 'PhotoList', component: placeholder, meta: { title: '照片墙管理', menu: true } },
  { path: 'events', name: 'EventList', component: () => import('@/views/event/EventListView.vue'), meta: { title: '活动管理', menu: true } },
  {
    path: 'categories',
    name: 'CategoryList',
    component: () => import('@/views/site/CategoryListView.vue'),
    meta: { title: '分类管理', menu: true },
  },
  {
    path: 'moderation',
    name: 'ModerationCenter',
    component: () => import('@/views/moderation/ModerationCenterView.vue'),
    meta: { title: '留言与评论管理', menu: true },
  },
  { path: 'notices', name: 'NoticeList', component: placeholder, meta: { title: '系统与审核通知', menu: true } },
  {
    path: 'settings',
    name: 'SiteSetting',
    component: () => import('@/views/site/SiteSettingView.vue'),
    meta: { title: '站点设置', menu: true },
  },
  {
    path: 'system/users',
    name: 'SysUserList',
    component: () => import('@/views/system/SysUserListView.vue'),
    meta: { title: '后台账号', menu: true },
  },
  {
    path: 'system/roles',
    name: 'RoleList',
    component: () => import('@/views/system/RoleListView.vue'),
    meta: { title: '角色管理', menu: true },
  },
  {
    path: 'system/menus',
    name: 'MenuList',
    component: () => import('@/views/system/MenuListView.vue'),
    meta: { title: '菜单管理', menu: true },
  },
  {
    path: 'system/logs',
    name: 'OperationLog',
    component: () => import('@/views/system/OperationLogView.vue'),
    meta: { title: '操作日志', menu: true },
  },
  {
    path: 'system/monitor',
    name: 'ServerMonitor',
    component: () => import('@/views/system/ServerMonitorView.vue'),
    meta: { title: '服务监控', menu: true },
  },
  {
    path: 'system/wechat',
    name: 'WechatConfig',
    component: () => import('@/views/system/WechatConfigView.vue'),
    meta: { title: '微信配置', menu: true },
  },
]
