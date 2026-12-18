<script setup lang="ts">
// 校友认证申请（SPEC 2.2）。
// 游客：填写资料、验证邮箱、设置登录名和密码，提交后为待审核并自动登录。已驳回的会员：回填上次的资料，修改后重新提交。
// 不需要微信：网站账号是会员的身份，关联微信是之后在“我的”里做的可选项（微信内免密登录、接收服务号通知），
// 见 docs/database.md 第 7 节 2026-12-14 的决定。
// 邮箱必填并验证，手机号选填（同一节 2026-12-14）：点“获取验证码”先过拼图滑块，再发邮件；提交时带上邮箱验证码。
// 重新提交时邮箱没改、且之前验证过，就不用再收验证码。
// 已填的内容存在内存草稿里（stores/applyDraft），去看隐私政策再回来不会丢。
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Button, CellGroup, Checkbox, Field, Form, showSuccessToast } from 'vant'
import { authApi } from '@/api/auth'
import { errorMessage } from '@/api/http'
import SliderCaptcha from '@/components/SliderCaptcha.vue'
import TopBar from '@/components/TopBar.vue'
import { useApplyDraftStore } from '@/stores/applyDraft'
import { useAuthStore } from '@/stores/auth'
import {
  checkEmail,
  checkEmailCode,
  checkGradYear,
  checkMajor,
  checkPassword,
  checkPhone,
  checkRealName,
  checkStudentNo,
  checkUsername,
  sameEmail,
} from '@/utils/profileRules'

const auth = useAuthStore()
const draft = useApplyDraftStore()
const router = useRouter()

/** guest 首次申请；resubmit 被驳回后重新提交；blocked 当前状态不能申请 */
const mode = computed(() => {
  if (!auth.me) return 'guest'
  return auth.me.status === 'rejected' ? 'resubmit' : 'blocked'
})

const form = draft.form
const rejectReason = ref<string | null>(null)
const submitting = ref(false)
const error = ref('')

// ---- 邮箱验证 ----
/** 重新提交时：上次提交、并且已经验证过的邮箱。改回这个邮箱就不用验证 */
const verifiedEmail = ref<string | null>(null)
const needsEmailCode = computed(() => mode.value === 'guest' || !sameEmail(form.email, verifiedEmail.value))

const captchaRef = ref<InstanceType<typeof SliderCaptcha>>()
const sending = ref(false)
const codeError = ref('')
const codeHint = ref('')
/** 距离可以再次获取还有几秒，0 表示现在就可以 */
const countdown = ref(0)
let timer: number | undefined

function startCountdown(seconds: number) {
  window.clearInterval(timer)
  countdown.value = seconds
  timer = window.setInterval(() => {
    countdown.value -= 1
    if (countdown.value <= 0) window.clearInterval(timer)
  }, 1000)
}

async function sendEmailCode() {
  if (sending.value || countdown.value > 0) return
  codeError.value = ''
  codeHint.value = ''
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
    const sent = await authApi.emailCode({ email, captchaToken })
    startCountdown(sent.cooldown)
    codeHint.value = `验证码已发送到 ${email}，${Math.round(sent.expiresIn / 60)} 分钟内有效。没收到请查看垃圾邮件。`
  } catch (e) {
    codeError.value = errorMessage(e)
  } finally {
    sending.value = false
  }
}

onBeforeUnmount(() => window.clearInterval(timer))

// ---- 提交 ----
function profile() {
  return {
    realName: form.realName.trim(),
    gradYear: Number(form.gradYear),
    major: form.major.trim(),
    studentNo: form.studentNo.trim(),
    phone: form.phone.trim(),
    email: form.email.trim(),
    recommender: form.recommender.trim(),
    applyNote: form.applyNote.trim(),
  }
}

async function submit() {
  if (submitting.value) return
  error.value = ''
  if (mode.value === 'guest' && !form.privacyAgreed) {
    error.value = '请阅读并同意隐私政策'
    return
  }
  submitting.value = true
  try {
    const emailCode = needsEmailCode.value ? form.emailCode.trim() : undefined
    if (mode.value === 'guest') {
      await auth.apply({
        ...profile(),
        username: form.username.trim(),
        password: form.password,
        emailCode: emailCode ?? '',
        privacyAgreed: form.privacyAgreed,
      })
    } else {
      await authApi.resubmit({ ...profile(), emailCode })
      await auth.loadMe()
    }
    draft.clear()
    showSuccessToast('已提交，请等待审核')
    await router.replace('/me')
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    submitting.value = false
  }
}

onMounted(async () => {
  if (mode.value === 'guest') {
    draft.claim('guest')
    return
  }
  if (mode.value !== 'resubmit' || !auth.me) return
  // 刚才填过（去看了别的页面又回来）就保留填的内容，只重新取驳回原因和邮箱验证状态
  const kept = draft.claim(auth.me.id)
  try {
    const app = await authApi.myApplication()
    rejectReason.value = app.rejectReason
    verifiedEmail.value = app.emailVerified ? app.email : null
    if (kept) return
    Object.assign(form, {
      realName: app.realName,
      gradYear: String(app.gradYear),
      major: app.major,
      studentNo: app.studentNo ?? '',
      phone: app.phone ?? '',
      email: app.email ?? '',
      recommender: app.recommender ?? '',
      applyNote: app.applyNote ?? '',
    })
  } catch (e) {
    error.value = errorMessage(e)
  }
})
</script>

<template>
  <TopBar title="校友认证" />
  <div class="auth-page">
    <template v-if="mode === 'blocked'">
      <p class="auth-page__notice">
        {{ auth.me?.status === 'approved' ? '你已经是认证会员了。' : '你的申请已提交，请在“我的”页面查看审核进度。' }}
      </p>
      <div class="auth-page__actions">
        <Button block type="primary" to="/me">去“我的”</Button>
      </div>
    </template>

    <template v-else>
      <div v-if="mode === 'resubmit' && rejectReason" class="auth-page__notice auth-page__notice--warn">
        上次未通过的原因：{{ rejectReason }}
      </div>

      <Form @submit="submit">
        <CellGroup inset title="校友信息">
          <Field v-model="form.realName" name="realName" label="姓名" placeholder="真实姓名" maxlength="20" required
            :rules="[{ validator: checkRealName }]" />
          <Field v-model="form.gradYear" name="gradYear" type="digit" label="毕业年份" placeholder="如 2016" maxlength="4" required
            :rules="[{ validator: checkGradYear }]" />
          <Field v-model="form.major" name="major" label="院系专业" placeholder="如 计算机系 · 软件工程" maxlength="64" required
            :rules="[{ validator: checkMajor }]" />
          <Field v-model="form.studentNo" name="studentNo" label="学号" placeholder="选填" maxlength="20"
            :rules="[{ validator: checkStudentNo }]" />
        </CellGroup>

        <CellGroup inset title="联系方式">
          <Field v-model="form.email" name="email" type="email" label="邮箱" placeholder="name@example.com" maxlength="128"
            autocomplete="email" required :rules="[{ validator: checkEmail }]">
            <template v-if="!needsEmailCode" #extra>
              <span class="apply-verified">已验证</span>
            </template>
          </Field>
          <Field v-if="needsEmailCode" v-model="form.emailCode" name="emailCode" type="digit" label="邮箱验证码"
            placeholder="6 位数字" maxlength="6" autocomplete="one-time-code" required
            :rules="[{ validator: checkEmailCode }]" :error-message="codeError">
            <template #button>
              <Button size="small" type="primary" plain native-type="button" class="apply-code-button"
                :loading="sending" :disabled="countdown > 0" @click="sendEmailCode">
                {{ countdown > 0 ? `${countdown} 秒后重发` : '获取验证码' }}
              </Button>
            </template>
          </Field>
          <Field v-model="form.phone" name="phone" type="tel" label="手机号" placeholder="选填" maxlength="11"
            autocomplete="tel" :rules="[{ validator: checkPhone }]" />
        </CellGroup>
        <p v-if="needsEmailCode" class="apply-hint" aria-live="polite">
          {{ codeHint || '邮箱用于接收审核结果；验证后也可以用邮箱登录。' }}
        </p>

        <CellGroup inset title="补充信息（选填）">
          <Field v-model="form.recommender" name="recommender" label="推荐人" placeholder="认识你的校友" maxlength="20" />
          <Field v-model="form.applyNote" name="applyNote" type="textarea" label="备注" placeholder="想对审核人说的话"
            rows="2" autosize maxlength="500" show-word-limit />
        </CellGroup>

        <template v-if="mode === 'guest'">
          <CellGroup inset title="登录账号">
            <Field v-model="form.username" name="username" label="登录名" placeholder="字母开头，4–32 位" maxlength="32"
              autocomplete="username" required :rules="[{ validator: checkUsername }]" />
            <Field v-model="form.password" name="password" type="password" label="密码" placeholder="8 位以上，含字母和数字"
              maxlength="64" autocomplete="new-password" required
              :rules="[{ validator: (v: string) => checkPassword(v, form.username) }]" />
            <Field v-model="form.confirm" name="confirm" type="password" label="确认密码" placeholder="再输入一次"
              maxlength="64" autocomplete="new-password" required
              :rules="[{ validator: (v: string) => v === form.password || '两次输入的密码不一致' }]" />
          </CellGroup>
          <div class="auth-page__agree">
            <Checkbox v-model="form.privacyAgreed" shape="square" icon-size="18px">
              我已阅读并同意<RouterLink to="/privacy" @click.stop>隐私政策</RouterLink>，同意网站保存以上资料用于校友认证与联络。
            </Checkbox>
          </div>
        </template>

        <p v-if="error" class="auth-page__error" role="alert">{{ error }}</p>
        <div class="auth-page__actions">
          <Button block type="primary" native-type="submit" :loading="submitting">
            {{ mode === 'resubmit' ? '重新提交' : '提交申请' }}
          </Button>
        </div>
      </Form>
      <p v-if="mode === 'guest'" class="auth-page__hint">已有账号？<RouterLink to="/login">去登录</RouterLink></p>
      <SliderCaptcha ref="captchaRef" />
    </template>
  </div>
</template>

<style scoped>
.apply-code-button {
  position: relative;
  min-width: 104px;
  font-size: var(--fs-xs);
}

/* 小号按钮 32px 高，热区补足到 44px（design/mobile/README.md 第 3 节） */
.apply-code-button::after {
  content: '';
  position: absolute;
  inset: -6px -2px;
}

.apply-hint {
  margin: var(--space-2) var(--space-4) 0;
  padding: 0 var(--space-4);
  font-size: var(--fs-xs);
  line-height: 1.6;
  color: var(--text-muted);
  overflow-wrap: anywhere;
}

.apply-verified {
  align-self: center;
  margin-left: var(--space-2);
  font-size: var(--fs-xs);
  color: var(--ok-text);
  white-space: nowrap;
}
</style>
