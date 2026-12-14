<script setup lang="ts">
// 后台登录：登录名 + 密码，点登录后弹出拼图滑块做安全验证（PHASE1_REQUIREMENTS 3.4）。
// 通过凭证用一次即作废，登录失败后再点登录要重新验证。
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { FormInstance, FormRules } from 'element-plus'
import { errorMessage } from '@/api/http'
import SliderCaptcha from '@/components/SliderCaptcha.vue'
import { safeRedirect } from '@/router/redirect'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const formRef = ref<FormInstance>()
const form = reactive({ username: '', password: '' })
const captchaRef = ref<InstanceType<typeof SliderCaptcha>>()
const submitting = ref(false)
const error = ref('')

const rules: FormRules = {
  username: [{ required: true, message: '请输入登录名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
}

async function submit() {
  if (!formRef.value || submitting.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  error.value = ''
  const captchaToken = await captchaRef.value?.ask()
  if (!captchaToken) return
  submitting.value = true
  try {
    const result = await auth.login({
      username: form.username.trim(),
      password: form.password,
      captchaToken,
    })
    form.password = ''
    if (result.mustChangePassword) {
      await router.replace({ name: 'ChangePassword' })
    } else {
      await router.replace(safeRedirect(route.query.redirect))
    }
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="login">
    <section class="login__card" aria-labelledby="login-title">
      <h1 id="login-title" class="login__title">SGAA 管理后台</h1>
      <p class="login__subtitle">校友会工作人员登录</p>

      <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" class="login__error" />

      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" size="large" @submit.prevent="submit">
        <el-form-item label="登录名" prop="username">
          <el-input v-model="form.username" autocomplete="username" maxlength="32" autofocus />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input v-model="form.password" type="password" autocomplete="current-password" maxlength="64" show-password />
        </el-form-item>
        <el-button type="primary" native-type="submit" :loading="submitting" class="login__submit">登录</el-button>
      </el-form>
    </section>
    <SliderCaptcha ref="captchaRef" />
  </div>
</template>

<style scoped>
.login {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: var(--space-4);
  box-sizing: border-box;
}

.login__card {
  width: 100%;
  max-width: 380px;
  padding: var(--space-7) var(--space-6);
  box-sizing: border-box;
  background: var(--bg-surface);
  border: 1px solid var(--border-hairline);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
}

.login__title {
  margin: 0;
  font-size: var(--fs-xl);
  color: var(--text-strong);
}

.login__subtitle {
  margin: var(--space-1) 0 var(--space-6);
  color: var(--text-muted);
}

.login__error {
  margin-bottom: var(--space-4);
}

.login__submit {
  width: 100%;
  margin-top: var(--space-2);
}

@media (max-width: 680px) {
  .login__card {
    padding: var(--space-6) var(--space-4);
  }
}
</style>
