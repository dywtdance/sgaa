<script setup lang="ts">
// 修改密码。管理员重置后的临时密码必须先改密，此时路由守卫只放行本页（后端也只放行少数接口）。
import { computed, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Button, CellGroup, Field, Form, showSuccessToast } from 'vant'
import { errorMessage } from '@/api/http'
import TopBar from '@/components/TopBar.vue'
import { useAuthStore } from '@/stores/auth'
import { checkPassword } from '@/utils/profileRules'

const auth = useAuthStore()
const router = useRouter()
const forced = computed(() => auth.me?.mustChangePassword === true)

const form = reactive({ oldPassword: '', newPassword: '', confirm: '' })
const submitting = ref(false)
const error = ref('')

function newPasswordRule(v: string): string | true {
  if (v === form.oldPassword) return '新密码不能与原密码相同'
  return checkPassword(v, auth.me?.username ?? '')
}

async function submit() {
  if (submitting.value) return
  submitting.value = true
  error.value = ''
  try {
    await auth.changePassword({ oldPassword: form.oldPassword, newPassword: form.newPassword })
    showSuccessToast('密码已修改')
    await router.replace('/me')
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    submitting.value = false
  }
}

async function logout() {
  await auth.logout()
  await router.replace('/')
}
</script>

<template>
  <TopBar title="修改密码" max-width="480px" />
  <div class="auth-page">
    <p class="auth-page__notice" :class="{ 'auth-page__notice--warn': forced }">
      {{ forced ? '当前是临时密码，请先设置自己的密码再继续使用。' : '修改后，其他设备上的登录会退出。' }}
      <template v-if="forced">
        <br />管理员重置的临时密码在<RouterLink to="/me/notifications">我的通知</RouterLink>里。
      </template>
    </p>
    <Form @submit="submit">
      <CellGroup inset>
        <Field v-model="form.oldPassword" name="oldPassword" type="password" label="原密码" maxlength="64"
          autocomplete="current-password" :rules="[{ required: true, message: '请输入原密码' }]" />
        <Field v-model="form.newPassword" name="newPassword" type="password" label="新密码" placeholder="8 位以上，含字母和数字"
          maxlength="64" autocomplete="new-password" :rules="[{ validator: newPasswordRule }]" />
        <Field v-model="form.confirm" name="confirm" type="password" label="确认新密码" maxlength="64"
          autocomplete="new-password" :rules="[{ validator: (v: string) => v === form.newPassword || '两次输入的新密码不一致' }]" />
      </CellGroup>
      <p v-if="error" class="auth-page__error" role="alert">{{ error }}</p>
      <div class="auth-page__actions">
        <Button block type="primary" native-type="submit" :loading="submitting">确认修改</Button>
        <Button v-if="forced" block plain @click="logout">退出登录</Button>
      </div>
    </Form>
  </div>
</template>
