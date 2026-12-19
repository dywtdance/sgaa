<script setup lang="ts">
// 修改密码。首次登录（初始密码）或管理员重置后（临时密码）必须先改密，此时后端只放行
// “当前用户”“修改密码”“退出”三个接口，路由守卫也只放行本页。
// 规则与后端 auth.rule.CredentialRules 一致：8–64 位，含字母和数字，不含空格，不能与登录名相同。
import { computed, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormItemRule, type FormRules } from 'element-plus'
import { errorMessage } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import BrandMark from '@/components/BrandMark.vue'
import ContourRings from '@/components/ContourRings.vue'

const auth = useAuthStore()
const router = useRouter()

const forced = computed(() => auth.me?.mustChangePassword === true)
const formRef = ref<FormInstance>()
const form = reactive({ oldPassword: '', newPassword: '', confirm: '' })
const submitting = ref(false)
const error = ref('')

function checkPassword(value: string): string | null {
  if (value.length < 8 || value.length > 64) return '密码长度为 8–64 位'
  if (/\s/.test(value)) return '密码不能包含空格'
  if (!/[A-Za-z]/.test(value) || !/[0-9]/.test(value)) return '密码至少包含一个字母和一个数字'
  if (auth.me && value.toLowerCase() === auth.me.username.toLowerCase()) return '密码不能与登录名相同'
  if (value === form.oldPassword) return '新密码不能与原密码相同'
  return null
}

const newPasswordRule: FormItemRule = {
  trigger: 'blur',
  validator: (_rule, value: string, callback) => {
    const message = checkPassword(value ?? '')
    callback(message ? new Error(message) : undefined)
  },
}

const confirmRule: FormItemRule = {
  trigger: 'blur',
  validator: (_rule, value: string, callback) => {
    callback(value === form.newPassword ? undefined : new Error('两次输入的新密码不一致'))
  },
}

const rules: FormRules = {
  oldPassword: [{ required: true, message: '请输入原密码', trigger: 'blur' }],
  newPassword: [{ required: true, message: '请输入新密码', trigger: 'blur' }, newPasswordRule],
  confirm: [{ required: true, message: '请再次输入新密码', trigger: 'blur' }, confirmRule],
}

async function submit() {
  if (!formRef.value || submitting.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  submitting.value = true
  error.value = ''
  try {
    await auth.changePassword({ oldPassword: form.oldPassword, newPassword: form.newPassword })
    form.oldPassword = form.newPassword = form.confirm = ''
    ElMessage.success('密码已修改，其他设备上的登录已退出')
    await router.replace({ name: 'Home' })
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    submitting.value = false
  }
}

async function logout() {
  await auth.logout()
  await router.replace({ name: 'Login' })
}
</script>

<template>
  <div class="password">
    <div class="password__decor" aria-hidden="true">
      <ContourRings class="password__rings" :rings="12" :seed="1.6" />
    </div>
    <section class="password__card" aria-labelledby="password-title">
      <BrandMark :size="36" />
      <h1 id="password-title" class="password__title">修改密码</h1>
      <p v-if="forced" class="password__hint">当前是初始密码或临时密码，请先设置自己的密码再继续使用。</p>
      <p v-else class="password__hint">修改后，其他设备上的登录会退出。</p>

      <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" class="password__error" />

      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" size="large" @submit.prevent="submit">
        <el-form-item label="原密码" prop="oldPassword">
          <el-input v-model="form.oldPassword" type="password" autocomplete="current-password" maxlength="64" show-password />
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword">
          <el-input v-model="form.newPassword" type="password" autocomplete="new-password" maxlength="64" show-password />
          <div class="password__rule">8–64 位，至少包含一个字母和一个数字，不能与登录名相同</div>
        </el-form-item>
        <el-form-item label="确认新密码" prop="confirm">
          <el-input v-model="form.confirm" type="password" autocomplete="new-password" maxlength="64" show-password />
        </el-form-item>
        <el-button type="primary" native-type="submit" :loading="submitting" class="password__submit">确认修改</el-button>
      </el-form>

      <div class="password__footer">
        <el-button v-if="forced" text @click="logout">退出登录</el-button>
        <el-button v-else text @click="router.back()">返回</el-button>
      </div>
    </section>
  </div>
</template>

<style scoped>
.password {
  position: relative;
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: var(--space-6) var(--space-4);
  box-sizing: border-box;
  overflow: hidden;
  background:
    radial-gradient(60% 50% at 88% 8%, rgba(179, 54, 31, 0.06), transparent 70%),
    radial-gradient(55% 45% at 6% 96%, rgba(138, 88, 28, 0.06), transparent 70%),
    var(--bg);
}

.password__decor {
  position: absolute;
  inset: 0;
  pointer-events: none;
}

.password__rings {
  position: absolute;
  top: -34vmax;
  right: -30vmax;
  width: 88vmax;
  height: 88vmax;
}

.password__card {
  position: relative;
  width: 100%;
  max-width: 420px;
  padding: 32px 32px 24px;
  box-sizing: border-box;
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: 20px;
  box-shadow: var(--sh2);
}

.password__title {
  margin: 12px 0 0;
  color: var(--ink);
  font-family: var(--serif);
  font-size: var(--fs-xl);
  font-weight: 700;
}

.password__hint {
  margin: var(--space-2) 0 var(--space-6);
  color: var(--text-secondary);
  line-height: 1.6;
}

.password__error {
  margin-bottom: var(--space-4);
}

.password__rule {
  margin-top: var(--space-1);
  font-size: var(--fs-xs);
  line-height: 1.5;
  color: var(--text-muted);
}

.password__submit {
  width: 100%;
  margin-top: var(--space-2);
}

.password__footer {
  margin-top: var(--space-4);
  text-align: center;
}

@media (max-width: 680px) {
  .password__card {
    padding: var(--space-6) var(--space-4);
  }
}
</style>
