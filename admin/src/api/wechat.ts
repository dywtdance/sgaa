// 微信配置接口（server：wechat.controller.AdminWechatConfigController，权限 wechat:config）。
// 密钥类字段只写不读：查看时只返回“设没设”，保存时留空表示不修改。
import { http } from './http'

export type EncryptMode = 'plain' | 'safe'

export interface WechatConfigView {
  appId: string | null
  appSecretSet: boolean
  tokenSet: boolean
  aesKeySet: boolean
  encryptMode: EncryptMode
  /** 填到公众号后台“服务器地址（URL）”的地址 */
  callbackUrl: string
  /** 服务器是否配了 SGAA_SECRET_KEY；没配不能保存密钥 */
  secretKeyReady: boolean
  /** 读取配置出错的原因，正常为 null */
  problem: string | null
  /** 最近一次收到微信推送的时间 */
  lastEventAt: string | null
}

export interface WechatConfigUpdate {
  appId: string
  /** 留空表示不修改 */
  appSecret: string
  token: string
  encodingAesKey: string
  encryptMode: EncryptMode
}

export interface WechatTestResult {
  ok: boolean
  message: string
  hint: string | null
}

export const wechatConfigApi = {
  get: () => http.get<WechatConfigView>('/admin/wechat/config'),
  update: (body: WechatConfigUpdate) => http.put<void>('/admin/wechat/config', body),
  test: () => http.post<WechatTestResult>('/admin/wechat/config/test'),
}
