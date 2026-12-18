// 后端编码到中文的对照。没有登记的原样显示。

export const moduleLabels: Record<string, string> = {
  auth: '登录',
  sys_user: '后台账号',
  role: '角色',
  menu: '菜单',
  member: '会员',
  article: '文章',
  photo: '照片',
  event: '活动',
  category: '分类',
  comment: '留言与评论',
  sensitive_word: '敏感词',
  notice: '通知',
  site: '站点设置',
  wechat: '微信配置',
}

export const actionLabels: Record<string, string> = {
  login: '登录',
  change_password: '修改密码',
  create: '新建',
  update: '修改',
  delete: '删除',
  enable: '启用',
  disable: '停用',
  reset_password: '重置密码',
  view_contact: '查看完整联系方式与学号',
  assign_role: '分配角色',
  approve: '审核通过',
  reject: '驳回',
  review: '复核通过',
  hide: '下架',
  restore: '恢复',
  publish: '上架',
  unpublish: '下架',
  close: '截止报名',
  check_in: '活动签到',
  undo_check_in: '撤销签到',
  export: '导出名单',
  pin: '置顶',
  unpin: '取消置顶',
}

export const permissionLabels: Record<string, string> = {
  'member:view': '查看会员',
  'member:audit': '审核认证申请',
  'member:disable': '停用 / 恢复会员',
  'member:reset-password': '重置会员密码',
  'member:rebind-wechat': '换绑会员微信',
  'member:view-contact': '查看完整联系方式与学号',
  'article:view': '查看文章',
  'article:edit': '新建 / 编辑文章',
  'article:publish': '上架 / 下架 / 置顶文章',
  'photo:view': '查看照片',
  'photo:edit': '上传 / 编辑照片',
  'photo:publish': '上架 / 下架照片',
  'event:view': '查看活动',
  'event:edit': '新建 / 编辑活动',
  'event:publish': '发布 / 截止 / 下架活动',
  'event:registration': '查看报名名单与签到',
  'event:export': '导出报名名单',
  'banner:manage': '首页轮播配置',
  'category:view': '查看分类',
  'category:manage': '维护分类',
  'comment:view': '查看留言与评论',
  'comment:moderate': '复核 / 下架 / 恢复',
  'sensitive-word:manage': '维护敏感词',
  'notice:view': '查看通知',
  'notice:publish': '发布全站公告',
  'site:view': '查看站点设置',
  'site:setting': '修改站点设置与品牌页',
  'sys-user:view': '查看后台账号',
  'sys-user:edit': '新建 / 编辑后台账号',
  'sys-user:disable': '停用 / 启用后台账号',
  'sys-user:reset-password': '重置后台账号密码',
  'role:assign': '分配角色',
  'role:view': '查看角色',
  'role:edit': '维护角色与权限',
  'menu:view': '查看菜单',
  'menu:edit': '调整菜单配置',
  'operation-log:view': '查看操作日志',
  'monitor:view': '查看服务监控',
  'wechat:config': '配置公众号参数',
}

export function label(map: Record<string, string>, code: string | null | undefined): string {
  if (!code) return ''
  return map[code] ?? code
}

/** 后端时间为 yyyy-MM-ddTHH:mm:ss（北京时间），显示为 yyyy-MM-dd HH:mm */
export function formatTime(value: string | null | undefined): string {
  if (!value) return ''
  return value.replace('T', ' ').slice(0, 16)
}
