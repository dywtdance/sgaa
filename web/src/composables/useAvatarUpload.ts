// 会员头像选择校验、上传与恢复默认（MeView 与 ProfileEditView 共用）。
import { ref } from 'vue'
import { showConfirmDialog, showToast } from 'vant'
import { errorMessage } from '@/api/http'
import { meApi, type AvatarResult } from '@/api/me'
import { useAuthStore } from '@/stores/auth'

export const AVATAR_ACCEPT = 'image/jpeg,image/png,image/webp,.jpg,.jpeg,.png,.webp'
export const AVATAR_MAX_BYTES = 5 * 1024 * 1024

const ALLOWED_TYPES = new Set(['image/jpeg', 'image/png', 'image/webp'])
const ALLOWED_EXT = /\.(jpe?g|png|webp)$/i

/** 前端前置校验：仅允许 JPEG / PNG / WebP 且大小不超过 5 MB。 */
export function validateAvatarFile(file: File): string | null {
  if (file.size <= 0) {
    return '请选择非空图片文件'
  }
  const type = file.type.toLowerCase().trim()
  const nameHasExt = file.name.includes('.')
  const validType = type ? ALLOWED_TYPES.has(type) : ALLOWED_EXT.test(file.name)
  const validExt = !nameHasExt || ALLOWED_EXT.test(file.name)
  if (!validType || !validExt) {
    return '仅支持 JPEG、PNG 或 WebP 格式图片'
  }
  if (file.size > AVATAR_MAX_BYTES) {
    return '头像图片不能超过 5 MB，请压缩后重试'
  }
  return null
}

export function useAvatarUpload() {
  const auth = useAuthStore()
  const uploading = ref(false)

  async function uploadFile(file: File): Promise<AvatarResult | null> {
    if (uploading.value) return null
    const err = validateAvatarFile(file)
    if (err) {
      showToast(err)
      return null
    }
    uploading.value = true
    try {
      const result = await meApi.uploadAvatar(file)
      auth.setAvatarUrl(result.avatarUrl)
      showToast('头像已更新')
      return result
    } catch (e) {
      showToast(errorMessage(e))
      return null
    } finally {
      uploading.value = false
    }
  }

  async function removeAvatar(): Promise<boolean> {
    if (uploading.value) return false
    uploading.value = true
    try {
      await meApi.deleteAvatar()
      auth.setAvatarUrl(null)
      showToast('已恢复默认头像')
      return true
    } catch (e) {
      showToast(errorMessage(e))
      return false
    } finally {
      uploading.value = false
    }
  }

  async function confirmRemoveAvatar(): Promise<boolean> {
    if (uploading.value) return false
    try {
      await showConfirmDialog({
        title: '恢复默认头像',
        message: '恢复后将显示昵称首字头像，确定继续？',
      })
    } catch {
      return false
    }
    return removeAvatar()
  }

  return { uploading, uploadFile, removeAvatar, confirmRemoveAvatar }
}
