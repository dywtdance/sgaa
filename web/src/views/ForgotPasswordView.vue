<script setup lang="ts">
// 通过已验证邮箱的 6 位验证码找回密码（PHASE1_REQUIREMENTS 3.4、docs/plan/11-password-recovery.md）。
// 获取验证码前先过拼图滑块；未注册或未验证邮箱后端会返回与正常发送相同的响应并计入限流，避免探测账号。
// 重置成功后旧密码及全部设备的 refresh token 均失效，需用新密码重新登录。
import { onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Button, CellGroup, Field, Form, Icon } from 'vant'
import { authApi } from '@/api/auth'
import { ApiError, ErrorCodes, errorMessage } from '@/api/http'
import SliderCaptcha from '@/components/SliderCaptcha.vue'
import TopBar from '@/components/TopBar.vue'
import { useAuthStore } from '@/stores/auth'
import { checkEmail, checkEmailCode, checkPassword } from '@/utils/profileRules'

const router = useRouter()
const auth = useAuthStore()

const form = reactive({
  email: '',
  emailCode: '',
  newPassword: '',
  confirm: '',
})

const captchaRef = ref<InstanceType<typeof SliderCaptcha>>()
const sending = ref(false)
const submitting = ref(false)
const done = ref(false)

const codeError = ref('')
const codeHint = ref('')
const rateLimitMessage = ref('')
const error = ref('')

const countdown = ref(0)
let timer: number | undefined

function stopCountdown() {
  window.clearInterval(timer)
  timer = undefined
  countdown.value = 0
}

function startCountdown(seconds: number) {
  if (seconds <= 0) return
  stopCountdown()
  countdown.value = seconds
  timer = window.setInterval(() => {
    countdown.value -= 1
    if (countdown.value <= 0) stopCountdown()
  }, 1000)
}

function parseWaitSeconds(message: string): number {
  const match = message.match(/请\s*(\d+)\s*秒/)
  return match ? Number(match[1]) : 0
}

watch(
  () => form.email,
  () => {
    codeError.value = ''
    codeHint.value = ''
    rateLimitMessage.value = ''
  },
)

watch(
  () => form.emailCode,
  () => {
    codeError.value = ''
    error.value = ''
  },
)

async function sendEmailCode() {
  if (sending.value || countdown.value > 0) return
  codeError.value = ''
  codeHint.value = ''
  rateLimitMessage.value = ''
  error.value = ''

  const emailCheck = checkEmail(form.email)
  if (emailCheck !== true) {
    codeError.value = emailCheck
    return
  }
  const captchaToken = await captchaRef.value?.ask()
  if (!captchaToken) return

  sending.value = true
  const email = form.email.trim()
  try {
    const sent = await authApi.passwordResetEmailCode({ email, captchaToken })
    startCountdown(sent.cooldown)
    codeHint.value = `如果 ${email} 已绑定并完成验证，验证码已发送，${Math.round(sent.expiresIn / 60)} 分钟内有效。没收到请查看垃圾邮件或核对邮箱地址。`
  } catch (e) {
    if (e instanceof ApiError && e.code === ErrorCodes.TOO_MANY_REQUESTS) {
      rateLimitMessage.value = e.message
      const wait = parseWaitSeconds(e.message)
      if (wait > 0) startCountdown(wait)
    } else {
      codeError.value = errorMessage(e)
    }
  } finally {
    sending.value = false
  }
}

async function submit() {
  if (submitting.value) return
  error.value = ''
  codeError.value = ''
  rateLimitMessage.value = ''

  submitting.value = true
  try {
    await authApi.resetPassword({
      email: form.email.trim(),
      emailCode: form.emailCode.trim(),
      newPassword: form.newPassword,
    })
    form.emailCode = ''
    form.newPassword = ''
    form.confirm = ''
    stopCountdown()
    if (auth.loggedIn) auth.clear()
    done.value = true
  } catch (e) {
    if (e instanceof ApiError && e.code === ErrorCodes.TOO_MANY_REQUESTS) {
      rateLimitMessage.value = e.message
    } else if (e instanceof ApiError && e.code === ErrorCodes.EMAIL_CODE_INVALID) {
      codeError.value = e.message
    } else {
      error.value = errorMessage(e)
    }
  } finally {
    submitting.value = false
  }
}

function goLogin() {
  void router.replace({ name: 'login' })
}

onBeforeUnmount(stopCountdown)
</script>

<template>
  <TopBar title="找回密码" />
  <div class="auth-page">
    <section v-if="done" class="reset-success" aria-live="polite">
      <div class="reset-success__icon" aria-hidden="true">
        <Icon name="checked" size="36" />
      </div>
      <h2 class="reset-success__title">密码已重置</h2>
      <p class="reset-success__desc">
        新密码已生效。旧密码以及全部设备上原有的登录状态均已失效，请使用新密码重新登录。
      </p>
      <div class="reset-success__actions">
        <Button block type="primary" @click="goLogin">去登录</Button>
        <RouterLink to="/">返回首页</RouterLink>
      </div>
    </section>

    <template v-else>
      <p class="auth-page__notice">
        输入已验证的账号邮箱并获取 6 位验证码。重置后，旧密码以及全部设备上的登录状态会立即失效。
      </p>

      <div v-if="rateLimitMessage" class="auth-page__notice auth-page__notice--warn reset-alert" role="alert">
        <Icon name="warning-o" size="18" class="reset-alert__icon" aria-hidden="true" />
        <span>{{ rateLimitMessage }}</span>
      </div>

      <Form @submit="submit">
        <CellGroup inset>
          <Field
            v-model="form.email"
            name="email"
            type="email"
            label="邮箱"
            placeholder="name@example.com"
            maxlength="128"
            autocomplete="email"
            required
            :rules="[{ validator: checkEmail }]"
          />
          <Field
            v-model="form.emailCode"
            name="emailCode"
            type="digit"
            label="邮箱验证码"
            placeholder="6 位数字"
            maxlength="6"
            autocomplete="one-time-code"
            required
            class="reset-code-field"
            :rules="[{ validator: checkEmailCode }]"
            :error-message="codeError"
          >
            <template #button>
              <Button
                size="small"
                type="primary"
                plain
                native-type="button"
                class="reset-code-button"
                :loading="sending"
                :disabled="countdown > 0"
                @click="sendEmailCode"
              >
                {{ countdown > 0 ? `${countdown} 秒后重发` : '获取验证码' }}
              </Button>
            </template>
          </Field>
          <Field
            v-model="form.newPassword"
            name="newPassword"
            type="password"
            label="新密码"
            placeholder="8 位以上，含字母和数字"
            maxlength="64"
            autocomplete="new-password"
            required
            :rules="[{ validator: (v: string) => checkPassword(v) }]"
          />
          <Field
            v-model="form.confirm"
            name="confirm"
            type="password"
            label="确认新密码"
            placeholder="再输入一次"
            maxlength="64"
            autocomplete="new-password"
            required
            :rules="[{ validator: (v: string) => v === form.newPassword || '两次输入的新密码不一致' }]"
          />
        </CellGroup>

        <p class="reset-hint" aria-live="polite">
          {{ codeHint || '验证码 10 分钟内有效且仅可使用一次；新密码不能与登录名或原密码相同。' }}
        </p>

        <p v-if="error" class="auth-page__error" role="alert">{{ error }}</p>

        <div class="auth-page__actions">
          <Button block type="primary" native-type="submit" :loading="submitting">重置密码</Button>
        </div>
      </Form>

      <p class="auth-page__hint">
        想起密码了？<RouterLink to="/login">返回登录</RouterLink>
      </p>
      <p class="auth-page__hint auth-page__hint--muted">
        未验证邮箱或无法收信，请联系秘书处重置。
      </p>
      <SliderCaptcha ref="captchaRef" />
    </template>
  </div>
</template>

<style scoped>
.reset-alert {
  display: flex;
  align-items: flex-start;
  gap: var(--space-2);
  border: 1px solid #f0d7a8;
  line-height: 1.55;
}

.reset-alert__icon {
  flex: none;
  margin-top: 2px;
}

.reset-code-button {
  min-width: 108px;
  font-size: var(--fs-xs);
}

.reset-code-button:disabled {
  color: var(--muted);
  border-color: var(--line2);
  background: var(--bg);
}

.reset-hint {
  margin: var(--space-2) var(--space-4) 0;
  padding: 0 var(--space-4);
  font-size: var(--fs-xs);
  line-height: 1.6;
  color: var(--text-muted);
  overflow-wrap: anywhere;
}

.reset-success {
  margin: var(--space-4);
  padding: var(--space-7) var(--space-5) var(--space-5);
  border: 1px solid var(--border-hairline);
  border-radius: var(--radius-lg);
  background: var(--bg-surface);
  box-shadow: var(--shadow-sm);
  text-align: center;
}

.reset-success__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 64px;
  height: 64px;
  border-radius: var(--radius-pill);
  background: var(--ok-bg);
  color: var(--ok-text);
}

.reset-success__title {
  margin: var(--space-4) 0 var(--space-2);
  font-family: var(--serif);
  font-size: var(--fs-lg);
  font-weight: 700;
  line-height: 1.3;
  color: var(--text-strong);
}

.reset-success__desc {
  margin: 0 auto;
  max-width: 26em;
  font-size: var(--fs-sm);
  line-height: 1.65;
  color: var(--text-secondary);
  text-wrap: balance;
}

.reset-success__actions {
  display: grid;
  justify-items: stretch;
  gap: var(--space-2);
  margin-top: var(--space-6);
}

@media (max-width: 380px) {
  .reset-code-field :deep(.van-field__label) {
    width: auto;
    margin-bottom: var(--space-1);
  }
}
</style>
