<script setup lang="ts">
// 图形验证码图片：点击换一张。父组件通过 ref 调用 reload()（登录或提交失败后验证码已作废，需要换新的）。
import { onMounted, ref } from 'vue'
import { authApi, type Captcha } from '@/api/auth'

const emit = defineEmits<{ change: [captchaId: string | null] }>()
const captcha = ref<Captcha | null>(null)
const failed = ref(false)

async function reload() {
  failed.value = false
  try {
    captcha.value = await authApi.captcha()
    emit('change', captcha.value.captchaId)
  } catch {
    captcha.value = null
    failed.value = true
    emit('change', null)
  }
}

defineExpose({ reload })
onMounted(reload)
</script>

<template>
  <button type="button" class="captcha" title="看不清，换一张" @click="reload">
    <img v-if="captcha" :src="captcha.image" alt="图形验证码，点击换一张" width="120" height="40" />
    <span v-else>{{ failed ? '点击重试' : '加载中…' }}</span>
  </button>
</template>

<style scoped>
.captcha {
  position: relative;
  width: 120px;
  height: 40px;
  padding: 0;
  overflow: hidden;
  border: 1px solid var(--border-hairline);
  border-radius: var(--radius-sm);
  background: var(--bg-subtle);
  color: var(--text-muted);
  font-size: var(--fs-xs);
  cursor: pointer;
}

/* 热区补足到 44px（design/mobile/README.md 第 3 节） */
.captcha::after {
  content: '';
  position: absolute;
  inset: -2px;
}

.captcha img {
  display: block;
}
</style>
