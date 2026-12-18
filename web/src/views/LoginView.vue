<script setup lang="ts">
// 电脑端登录：账号（登录名或验证过的邮箱）+ 密码，点登录后弹出拼图滑块做安全验证（PHASE1_REQUIREMENTS 3.4）。
// 微信内静默登录、电脑端扫码登录在接通微信后加入。
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Button, CellGroup, Field, Form } from 'vant'
import { errorMessage } from '@/api/http'
import SliderCaptcha from '@/components/SliderCaptcha.vue'
import TopBar from '@/components/TopBar.vue'
import { safeRedirect } from '@/router/redirect'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const form = reactive({ account: '', password: '' })
const captchaRef = ref<InstanceType<typeof SliderCaptcha>>()
const submitting = ref(false)
const error = ref('')

async function submit() {
  if (submitting.value) return
  error.value = ''
  const captchaToken = await captchaRef.value?.ask()
  if (!captchaToken) return
  submitting.value = true
  try {
    const result = await auth.login({
      account: form.account.trim(),
      password: form.password,
      captchaToken,
    })
    form.password = ''
    await router.replace(result.mustChangePassword ? { name: 'change-password' } : safeRedirect(route.query.redirect, '/me'))
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <TopBar title="登录" max-width="480px" />
  <div class="auth-page">
    <Form @submit="submit">
      <CellGroup inset>
        <Field
          v-model="form.account"
          name="account"
          label="账号"
          placeholder="登录名或已验证的邮箱"
          autocomplete="username"
          maxlength="128"
          :rules="[{ required: true, message: '请输入登录名或邮箱' }]"
        />
        <Field
          v-model="form.password"
          name="password"
          type="password"
          label="密码"
          placeholder="请输入密码"
          autocomplete="current-password"
          maxlength="64"
          :rules="[{ required: true, message: '请输入密码' }]"
        />
      </CellGroup>
      <p v-if="error" class="auth-page__error" role="alert">{{ error }}</p>
      <div class="auth-page__actions">
        <Button block type="primary" native-type="submit" :loading="submitting">登录</Button>
      </div>
    </Form>
    <div class="login-links">
      <RouterLink to="/forgot-password">忘记密码</RouterLink>
      <span class="login-links__sep" aria-hidden="true">/</span>
      <RouterLink to="/apply">申请校友认证</RouterLink>
    </div>
    <p class="auth-page__hint auth-page__hint--muted">
      未验证邮箱或无法收到验证码时，请联系秘书处重置。
    </p>
    <SliderCaptcha ref="captchaRef" />
  </div>
</template>

<style scoped>
.login-links {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--space-3);
  margin: var(--space-3) var(--space-4) 0;
  font-size: var(--fs-sm);
}

.login-links a {
  padding: 0 var(--space-2);
}

.login-links__sep {
  color: var(--line2);
  user-select: none;
}
</style>
