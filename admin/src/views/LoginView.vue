<script setup lang="ts">
// 后台登录：登录名 + 密码 + 图形验证码（PHASE1_REQUIREMENTS 3.4）。
// 验证码校验一次即作废，所以登录失败后自动换一张。
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { FormInstance, FormRules } from 'element-plus'
import { authApi, type Captcha } from '@/api/auth'
import { errorMessage } from '@/api/http'
import { safeRedirect } from '@/router/redirect'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const formRef = ref<FormInstance>()
const form = reactive({ username: '', password: '', captchaCode: '' })
const captcha = ref<Captcha | null>(null)
const captchaError = ref(false)
const submitting = ref(false)
const error = ref('')

const rules: FormRules = {
  username: [{ required: true, message: '请输入登录名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
  captchaCode: [{ required: true, message: '请输入验证码', trigger: 'blur' }],
}

async function loadCaptcha() {
  form.captchaCode = ''
  captchaError.value = false
  try {
    captcha.value = await authApi.captcha()
  } catch (e) {
    captcha.value = null
    captchaError.value = true
    error.value = errorMessage(e)
  }
}

async function submit() {
  if (!formRef.value || submitting.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid || !captcha.value) return
  submitting.value = true
  error.value = ''
  try {
    const result = await auth.login({
      username: form.username.trim(),
      password: form.password,
      captchaId: captcha.value.captchaId,
      captchaCode: form.captchaCode.trim(),
    })
    form.password = ''
    if (result.mustChangePassword) {
      await router.replace({ name: 'ChangePassword' })
    } else {
      await router.replace(safeRedirect(route.query.redirect))
    }
  } catch (e) {
    error.value = errorMessage(e)
    await loadCaptcha()
  } finally {
    submitting.value = false
  }
}

onMounted(loadCaptcha)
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
        <el-form-item label="验证码" prop="captchaCode">
          <div class="login__captcha">
            <el-input v-model="form.captchaCode" autocomplete="off" maxlength="8" class="login__captcha-input" />
            <button type="button" class="login__captcha-image" title="看不清，换一张" @click="loadCaptcha">
              <img v-if="captcha" :src="captcha.image" alt="图形验证码，点击换一张" width="120" height="40" />
              <span v-else>{{ captchaError ? '加载失败，点击重试' : '加载中…' }}</span>
            </button>
          </div>
        </el-form-item>
        <el-button type="primary" native-type="submit" :loading="submitting" class="login__submit">登录</el-button>
      </el-form>
    </section>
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

.login__captcha {
  display: flex;
  gap: var(--space-2);
  width: 100%;
}

.login__captcha-input {
  flex: 1;
  min-width: 0;
}

.login__captcha-image {
  flex: 0 0 120px;
  height: 40px;
  padding: 0;
  overflow: hidden;
  border: 1px solid var(--border-strong);
  border-radius: var(--radius-sm);
  background: var(--bg-subtle);
  color: var(--text-muted);
  font-size: var(--fs-xs);
  cursor: pointer;
}

.login__captcha-image img {
  display: block;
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
