<script setup lang="ts">
// 资料编辑（SPEC 4.8）：可改昵称、院系专业、手机号、个人简介；姓名与毕业年份只读，提示「如需修改请联系秘书处」。
// 请求只发送可编辑字段，不提交 realName 或 gradYear（后端亦显式拒绝只读字段变更）。
import { onMounted, reactive, ref } from 'vue'
import { Button, CellGroup, Field, Form, Skeleton, showToast } from 'vant'
import { errorMessage } from '@/api/http'
import { meApi, type MyProfile } from '@/api/me'
import { siteApi } from '@/api/site'
import EmptyState from '@/components/EmptyState.vue'
import TopBar from '@/components/TopBar.vue'
import { useAuthStore } from '@/stores/auth'
import { checkBio, checkMajor, checkNickname, checkPhone } from '@/utils/profileRules'

const auth = useAuthStore()
const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches

const loading = ref(true)
const loadError = ref(false)
const saving = ref(false)
const error = ref('')
const secretaryEmail = ref('')
const profile = ref<MyProfile | null>(null)

const form = reactive({
  nickname: '',
  major: '',
  phone: '',
  bio: '',
})

async function load() {
  loading.value = true
  loadError.value = false
  error.value = ''
  try {
    const [data, brand] = await Promise.all([
      meApi.profile(),
      siteApi.brandCached().catch(() => null),
    ])
    profile.value = data
    form.nickname = data.nickname
    form.major = data.major
    form.phone = data.phone
    form.bio = data.bio
    secretaryEmail.value = brand?.secretaryEmail ?? ''
  } catch (e) {
    loadError.value = true
    showToast(errorMessage(e))
  } finally {
    loading.value = false
  }
}

async function onSubmit() {
  if (saving.value) return
  saving.value = true
  error.value = ''
  try {
    const updated = await meApi.updateProfile({
      nickname: form.nickname.trim(),
      major: form.major.trim(),
      phone: form.phone.trim(),
      bio: form.bio.trim(),
    })
    profile.value = updated
    form.nickname = updated.nickname
    form.major = updated.major
    form.phone = updated.phone
    form.bio = updated.bio
    await auth.loadMe().catch(() => {})
    showToast('资料已保存')
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <TopBar title="资料编辑" />
  <div class="auth-page">
    <div v-if="loading" class="profile-skeleton">
      <Skeleton :row="6" :animate="!reducedMotion" />
    </div>

    <EmptyState v-else-if="loadError" image="network" @retry="load" />

    <template v-else-if="profile">
      <div class="auth-page__notice profile-readonly-tip" role="note">
        姓名与毕业年份为校友认证信息，不可自行修改。如需更正请联系秘书处<template v-if="secretaryEmail">（{{ secretaryEmail }}）</template>，也可前往
        <RouterLink to="/contact" class="inline-link">联系我们</RouterLink>
        。
      </div>

      <CellGroup inset title="认证信息（不可自行修改）">
        <Field label="姓名" :model-value="profile.realName" readonly />
        <Field label="毕业年份" :model-value="`${profile.gradYear} 届`" readonly />
        <Field label="认证邮箱" :model-value="profile.email || '未绑定'" readonly />
      </CellGroup>

      <Form @submit="onSubmit">
        <CellGroup inset title="可编辑资料">
          <Field
            v-model="form.nickname"
            name="nickname"
            label="昵称"
            required
            maxlength="32"
            placeholder="前台显示为「昵称 · 届别」"
            :rules="[{ validator: checkNickname }]"
          />
          <Field
            v-model="form.major"
            name="major"
            label="院系专业"
            required
            maxlength="64"
            placeholder="例如：信息学院 · 计算机科学"
            :rules="[{ validator: checkMajor }]"
          />
          <Field
            v-model="form.phone"
            name="phone"
            label="手机号"
            type="tel"
            maxlength="11"
            placeholder="选填，11 位中国大陆手机号"
            :rules="[{ validator: checkPhone }]"
          />
          <Field
            v-model="form.bio"
            name="bio"
            label="个人简介"
            type="textarea"
            rows="4"
            autosize
            maxlength="500"
            show-word-limit
            placeholder="介绍一下你的行业方向、兴趣或想对校友说的话（选填）"
            :rules="[{ validator: checkBio }]"
          />
        </CellGroup>

        <p v-if="error" class="auth-page__error" role="alert">{{ error }}</p>

        <div class="auth-page__actions">
          <Button block type="primary" native-type="submit" :loading="saving">保存资料</Button>
          <Button block plain to="/me">返回个人中心</Button>
        </div>
      </Form>
    </template>
  </div>
</template>

<style scoped>
.profile-skeleton {
  margin: 0 var(--space-4);
  padding: var(--space-5);
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
}

.profile-readonly-tip {
  border: 1px solid var(--line);
  line-height: 1.7;
}

.inline-link {
  min-width: auto;
  min-height: 44px;
  padding-inline: 2px;
  font-weight: 600;
}
</style>
