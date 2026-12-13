<script setup lang="ts">
// 电脑端登录：账号（登录名或验证过的邮箱）+ 密码 + 图形验证码（PHASE1_REQUIREMENTS 3.4）。
// 微信内静默登录、电脑端扫码登录在接通微信后加入。
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Button, CellGroup, Field, Form } from 'vant'
import { errorMessage } from '@/api/http'
import CaptchaImage from '@/components/CaptchaImage.vue'
import TopBar from '@/components/TopBar.vue'
import { safeRedirect } from '@/router/redirect'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const form = reactive({ account: '', password: '', captchaCode: '' })
const captchaId = ref<string | null>(null)
const captchaRef = ref<InstanceType<typeof CaptchaImage>>()
const submitting = ref(false)
const error = ref('')

async function submit() {
  if (submitting.value || !captchaId.value) return
  submitting.value = true
  error.value = ''
  try {
    const result = await auth.login({
      account: form.account.trim(),
      password: form.password,
      captchaId: captchaId.value,
      captchaCode: form.captchaCode.trim(),
    })
    form.password = ''
    await router.replace(result.mustChangePassword ? { name: 'change-password' } : safeRedirect(route.query.redirect, '/me'))
  } catch (e) {
    error.value = errorMessage(e)
    form.captchaCode = ''
    await captchaRef.value?.reload()
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <TopBar title="登录" />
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
        <Field
          v-model="form.captchaCode"
          name="captchaCode"
          label="验证码"
          placeholder="右侧字符"
          autocomplete="off"
          maxlength="8"
          :rules="[{ required: true, message: '请输入验证码' }]"
        >
          <template #button>
            <CaptchaImage ref="captchaRef" @change="(id) => (captchaId = id)" />
          </template>
        </Field>
      </CellGroup>
      <p v-if="error" class="auth-page__error" role="alert">{{ error }}</p>
      <div class="auth-page__actions">
        <Button block type="primary" native-type="submit" :loading="submitting">登录</Button>
      </div>
    </Form>
    <p class="auth-page__hint">
      还不是认证会员？<RouterLink to="/apply">申请校友认证</RouterLink>
    </p>
    <p class="auth-page__hint auth-page__hint--muted">忘记密码请联系秘书处重置；微信扫码找回即将开放。</p>
  </div>
</template>
