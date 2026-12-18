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

export function label(map: Record<string, string>, code: string | null | undefined): string {
  if (!code) return ''
  return map[code] ?? code
}

/** 后端时间为 yyyy-MM-ddTHH:mm:ss（北京时间），显示为 yyyy-MM-dd HH:mm */
export function formatTime(value: string | null | undefined): string {
  if (!value) return ''
  return value.replace('T', ' ').slice(0, 16)
}
