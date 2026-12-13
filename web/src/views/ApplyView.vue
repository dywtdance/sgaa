<script setup lang="ts">
// 校友认证申请（SPEC 2.2；一期流程见 PHASE1_REQUIREMENTS 3.4）。
// 游客：先关联微信，再填写资料、设置登录名和密码，提交后为待审核并自动登录。
// 已驳回的会员：回填上次的资料，修改后重新提交。
// 关联微信：电脑上扫带参数二维码、微信内静默授权，在接通微信测试号后加入；
// 在此之前，本机开发可打开后端的扫码模拟（SGAA_WECHAT_SIMULATE=true）走通流程。
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Button, CellGroup, Checkbox, Field, Form, showSuccessToast } from 'vant'
import { authApi } from '@/api/auth'
import { errorMessage } from '@/api/http'
import CaptchaImage from '@/components/CaptchaImage.vue'
import TopBar from '@/components/TopBar.vue'
import { useAuthStore } from '@/stores/auth'
import {
  checkContact,
  checkGradYear,
  checkMajor,
  checkPassword,
  checkRealName,
  checkStudentNo,
  checkUsername,
} from '@/utils/profileRules'

const auth = useAuthStore()
const router = useRouter()

/** guest 首次申请；resubmit 被驳回后重新提交；blocked 当前状态不能申请 */
const mode = computed(() => {
  if (!auth.me) return 'guest'
  return auth.me.status === 'rejected' ? 'resubmit' : 'blocked'
})

const form = reactive({
  realName: '',
  gradYear: '',
  major: '',
  studentNo: '',
  phone: '',
  email: '',
  recommender: '',
  applyNote: '',
  username: '',
  password: '',
  confirm: '',
  privacyAgreed: false,
  captchaCode: '',
})
const rejectReason = ref<string | null>(null)
const wechatTicket = ref<string | null>(null)
const wechatError = ref('')
const captchaId = ref<string | null>(null)
const captchaRef = ref<InstanceType<typeof CaptchaImage>>()
const submitting = ref(false)
const error = ref('')

async function linkWechat() {
  wechatError.value = ''
  try {
    wechatTicket.value = (await authApi.simulateWechat()).wechatTicket
  } catch {
    wechatError.value = '微信关联暂未开放，请稍后再来'
  }
}

const contactRule = { validator: () => checkContact(form.phone, form.email) }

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
    if (mode.value === 'guest') {
      if (!wechatTicket.value || !captchaId.value) return
      await auth.apply({
        ...profile(),
        wechatTicket: wechatTicket.value,
        username: form.username.trim(),
        password: form.password,
        privacyAgreed: form.privacyAgreed,
        captchaId: captchaId.value,
        captchaCode: form.captchaCode.trim(),
      })
    } else {
      await authApi.resubmit(profile())
      await auth.loadMe()
    }
    showSuccessToast('已提交，请等待审核')
    await router.replace('/me')
  } catch (e) {
    error.value = errorMessage(e)
    if (mode.value === 'guest') {
      form.captchaCode = ''
      await captchaRef.value?.reload()
    }
  } finally {
    submitting.value = false
  }
}

onMounted(async () => {
  if (mode.value !== 'resubmit') return
  try {
    const app = await authApi.myApplication()
    rejectReason.value = app.rejectReason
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
      <section v-if="mode === 'guest'" class="auth-step" aria-labelledby="step-wechat">
        <h2 id="step-wechat" class="auth-step__title">第一步 · 关联微信</h2>
        <p class="auth-step__text">微信是校友身份的依据，一个微信只能绑定一个账号。认证通过后，在微信中打开网站可免密登录。</p>
        <p v-if="wechatTicket" class="auth-step__done">✓ 微信已关联，请在 30 分钟内完成下面的申请</p>
        <template v-else>
          <Button block plain type="primary" @click="linkWechat">关联微信</Button>
          <p v-if="wechatError" class="auth-page__error" role="alert">{{ wechatError }}</p>
        </template>
      </section>

      <div v-if="mode === 'resubmit' && rejectReason" class="auth-page__notice auth-page__notice--warn">
        上次未通过的原因：{{ rejectReason }}
      </div>

      <Form :class="{ 'auth-form--locked': mode === 'guest' && !wechatTicket }" @submit="submit">
        <h2 v-if="mode === 'guest'" class="auth-step__title auth-step__title--form">第二步 · 填写资料</h2>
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

        <CellGroup inset title="联系方式（至少填一项）">
          <Field v-model="form.phone" name="phone" type="tel" label="手机号" placeholder="11 位手机号" maxlength="11"
            :rules="[contactRule]" />
          <Field v-model="form.email" name="email" type="email" label="邮箱" placeholder="name@example.com" maxlength="128" />
        </CellGroup>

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
            <Field v-model="form.captchaCode" name="captchaCode" label="验证码" placeholder="右侧字符" maxlength="8"
              autocomplete="off" required :rules="[{ required: true, message: '请输入验证码' }]">
              <template #button>
                <CaptchaImage ref="captchaRef" @change="(id) => (captchaId = id)" />
              </template>
            </Field>
          </CellGroup>
          <div class="auth-page__agree">
            <Checkbox v-model="form.privacyAgreed" shape="square" icon-size="18px">
              我已阅读并同意<RouterLink to="/privacy" @click.stop>隐私政策</RouterLink>，同意网站保存我的微信标识和以上资料用于校友认证与联络。
            </Checkbox>
          </div>
        </template>

        <p v-if="error" class="auth-page__error" role="alert">{{ error }}</p>
        <div class="auth-page__actions">
          <Button block type="primary" native-type="submit" :loading="submitting" :disabled="mode === 'guest' && !wechatTicket">
            {{ mode === 'resubmit' ? '重新提交' : '提交申请' }}
          </Button>
        </div>
      </Form>
      <p v-if="mode === 'guest'" class="auth-page__hint">已有账号？<RouterLink to="/login">去登录</RouterLink></p>
    </template>
  </div>
</template>
