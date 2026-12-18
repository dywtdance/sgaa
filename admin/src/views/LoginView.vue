<script setup lang="ts">
// 后台登录：登录名 + 密码，点登录后弹出拼图滑块做安全验证（PHASE1_REQUIREMENTS 3.4）。
// 通过凭证用一次即作废，登录失败后再点登录要重新验证。
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { FormInstance, FormRules } from 'element-plus'
import { errorMessage } from '@/api/http'
import BrandMark from '@/components/BrandMark.vue'
import ContourRings from '@/components/ContourRings.vue'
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
    <div class="login__decor" aria-hidden="true">
      <ContourRings class="login__rings login__rings--a" :rings="13" :seed="0.9" />
      <ContourRings class="login__rings login__rings--b" :rings="9" :seed="2.4" />
    </div>

    <section class="login__card" aria-labelledby="login-title">
      <header class="login__head">
        <BrandMark :size="44" />
        <h1 id="login-title" class="login__title">SGAA 管理后台</h1>
        <p class="login__subtitle">校友会工作人员登录</p>
      </header>

      <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" class="login__error" />

      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" size="large" class="login__form" @submit.prevent="submit">
        <el-form-item label="登录名" prop="username">
          <el-input v-model="form.username" autocomplete="username" maxlength="32" autofocus placeholder="请输入登录名" />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input v-model="form.password" type="password" autocomplete="current-password" maxlength="64" show-password placeholder="请输入密码" />
        </el-form-item>
        <el-button type="primary" native-type="submit" :loading="submitting" class="login__submit">登录</el-button>
      </el-form>
      <p class="login__foot">登录需完成滑块验证；忘记密码请联系系统管理员。</p>
    </section>
    <SliderCaptcha ref="captchaRef" />
  </div>
</template>

<style scoped>
.login {
  position: relative;
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: var(--space-6) var(--space-4);
  box-sizing: border-box;
  overflow: hidden;
  background:
    radial-gradient(60% 50% at 88% 8%, rgba(179, 54, 31, 0.07), transparent 70%),
    radial-gradient(55% 45% at 6% 96%, rgba(138, 88, 28, 0.07), transparent 70%),
    radial-gradient(40% 40% at 50% 50%, rgba(255, 255, 255, 0.6), transparent 80%),
    var(--bg);
}

.login__decor {
  position: absolute;
  inset: 0;
  pointer-events: none;
}

.login__rings {
  position: absolute;
}

.login__rings--a {
  top: -36vmax;
  right: -30vmax;
  width: 92vmax;
  height: 92vmax;
}

.login__rings--b {
  bottom: -34vmax;
  left: -28vmax;
  width: 66vmax;
  height: 66vmax;
  opacity: 0.8;
}

.login__card {
  position: relative;
  width: 100%;
  max-width: 400px;
  padding: 36px 32px 28px;
  box-sizing: border-box;
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: 20px;
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.9), var(--sh2);
}

.login__head {
  display: flex;
  flex-direction: column;
  align-items: center;
  margin-bottom: var(--space-6);
  text-align: center;
}

.login__title {
  margin: 14px 0 0;
  color: var(--ink);
  font-family: var(--serif);
  font-size: 26px;
  font-weight: 700;
  letter-spacing: 0.04em;
}

.login__subtitle {
  margin: 6px 0 0;
  color: var(--ink2);
  font-size: var(--fs-sm);
}

.login__error {
  margin-bottom: var(--space-4);
}

.login__form :deep(.el-form-item) {
  margin-bottom: 20px;
}

.login__form :deep(.el-input__wrapper) {
  border-radius: 10px;
  background: #fffefb;
}

.login__submit {
  width: 100%;
  height: 46px;
  margin-top: var(--space-2);
  border-radius: 10px;
  font-size: var(--fs-base);
  letter-spacing: 0.3em;
  text-indent: 0.3em;
}

.login__foot {
  margin: var(--space-5) 0 0;
  color: var(--muted);
  font-size: var(--fs-xs);
  line-height: 1.6;
  text-align: center;
}

@media (max-width: 680px) {
  .login__card {
    padding: 28px 20px 22px;
  }
}
</style>
