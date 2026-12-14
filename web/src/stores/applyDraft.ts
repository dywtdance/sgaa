// 认证申请表单的草稿：在站内跳转（看隐私政策、去登录页）再回来时，已填的内容还在。
// 只存在内存里，不写 localStorage / sessionStorage：刷新页面、关闭标签页即清空；提交成功、登录或退出时也清空（App.vue）。
// 邮箱验证码也保存：10 分钟内有效，去看隐私政策再回来还能接着用。
import { defineStore } from 'pinia'
import { reactive, ref } from 'vue'

export function emptyApplyForm() {
  return {
    realName: '',
    gradYear: '',
    major: '',
    studentNo: '',
    phone: '',
    email: '',
    emailCode: '',
    recommender: '',
    applyNote: '',
    username: '',
    password: '',
    confirm: '',
    privacyAgreed: false,
  }
}

export type ApplyForm = ReturnType<typeof emptyApplyForm>

export const useApplyDraftStore = defineStore('applyDraft', () => {
  /** 草稿属于谁：游客为 'guest'，被驳回后重新提交的会员为其 id */
  const owner = ref<string | number | null>(null)
  const form = reactive<ApplyForm>(emptyApplyForm())

  /** 进入申请页时调用：草稿不是这个人的就清空。返回 true 表示保留了之前填的内容。 */
  function claim(next: string | number): boolean {
    if (owner.value === next) return true
    clear()
    owner.value = next
    return false
  }

  function clear(): void {
    owner.value = null
    Object.assign(form, emptyApplyForm())
  }

  return { owner, form, claim, clear }
})
