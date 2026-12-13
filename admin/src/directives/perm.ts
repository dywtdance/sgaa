// v-perm：没有权限就不渲染该元素。用法：<el-button v-perm="'member:audit'">通过</el-button>
// 也可传数组，有其中任意一个即显示：v-perm="['member:audit', 'member:disable']"
// 只在挂载时判断，适合页面上固定的按钮；表格行里、或需要随数据变化的，用 v-if="auth.can('...')"。
// 只为体验，后端每个接口仍会校验权限（AGENTS.md 3.2）。
import type { Directive } from 'vue'
import { useAuthStore } from '@/stores/auth'

export type PermValue = string | readonly string[]

export const vPerm: Directive<HTMLElement, PermValue> = {
  mounted(el, binding) {
    if (!useAuthStore().can(binding.value)) {
      el.remove()
    }
  },
}

declare module 'vue' {
  interface GlobalDirectives {
    vPerm: typeof vPerm
  }
}
