<script setup lang="ts">
// 资料编辑（SPEC 4.8）：可改昵称、院系专业、手机号、个人简介；姓名与毕业年份只读，提示「如需修改请联系秘书处」。
// 请求只发送可编辑字段，不提交 realName 或 gradYear（后端亦显式拒绝只读字段变更）。
import { computed, onMounted, reactive, ref } from 'vue'
import { Button, CellGroup, Field, Form, Icon, Loading, Skeleton, showConfirmDialog, showToast } from 'vant'
import { errorMessage } from '@/api/http'
import { meApi, type MyProfile } from '@/api/me'
import { siteApi } from '@/api/site'
import EmptyState from '@/components/EmptyState.vue'
import MemberAvatar from '@/components/MemberAvatar.vue'
import TopBar from '@/components/TopBar.vue'
import { AVATAR_ACCEPT, useAvatarUpload } from '@/composables/useAvatarUpload'
import { useAuthStore } from '@/stores/auth'
import { checkBio, checkMajor, checkNickname, checkPhone } from '@/utils/profileRules'

const auth = useAuthStore()
const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
const { uploading: avatarUploading, uploadFile: uploadAvatarFile, removeAvatar } = useAvatarUpload()

const avatarInput = ref<HTMLInputElement | null>(null)

const loading = ref(true)
const loadError = ref(false)
const saving = ref(false)
const error = ref('')
const secretaryEmail = ref('')
const profile = ref<MyProfile | null>(null)
const currentAvatarUrl = computed(() => profile.value?.avatarUrl ?? auth.me?.avatarUrl ?? null)

function openAvatarPicker() {
  if (avatarUploading.value) return
  avatarInput.value?.click()
}

async function onAvatarChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  const res = await uploadAvatarFile(file)
  if (res && profile.value) {
    profile.value = { ...profile.value, avatarUrl: res.avatarUrl }
  }
}

async function onRemoveAvatar() {
  if (avatarUploading.value || !currentAvatarUrl.value) return
  try {
    await showConfirmDialog({
      title: '恢复默认头像',
      message: '恢复后将展示暖色首字圆形头像，确定继续？',
    })
  } catch {
    return
  }
  const ok = await removeAvatar()
  if (ok && profile.value) {
    profile.value = { ...profile.value, avatarUrl: null }
  }
}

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
      <section class="profile-avatar-card" aria-label="个人头像">
        <button
          type="button"
          class="profile-avatar-trigger"
          :disabled="avatarUploading"
          :aria-label="avatarUploading ? '正在上传头像' : '点击更换头像'"
          @click="openAvatarPicker"
        >
          <MemberAvatar
            :src="currentAvatarUrl"
            :name="form.nickname || profile.nickname"
            :size="72"
            :alt="`${profile.nickname}的头像`"
          />
          <span v-if="avatarUploading" class="profile-avatar-mask profile-avatar-mask--loading" aria-hidden="true">
            <Loading size="20" color="#fff" />
          </span>
          <span v-else class="profile-avatar-mask profile-avatar-mask--hover" aria-hidden="true">更换</span>
          <span class="profile-avatar-badge" aria-hidden="true">
            <Icon name="photograph" />
          </span>
        </button>
        <input
          ref="avatarInput"
          type="file"
          :accept="AVATAR_ACCEPT"
          class="profile-avatar-input"
          tabindex="-1"
          @change="onAvatarChange"
        />
        <div class="profile-avatar-info">
          <h2 class="profile-avatar-title">个人头像</h2>
          <p class="profile-avatar-hint">支持 JPEG、PNG 或 WebP 格式，不超过 5 MB</p>
          <div class="profile-avatar-actions">
            <Button
              size="small"
              type="primary"
              plain
              :loading="avatarUploading"
              loading-text="上传中..."
              @click="openAvatarPicker"
            >
              更换头像
            </Button>
            <Button
              v-if="currentAvatarUrl"
              size="small"
              plain
              :disabled="avatarUploading"
              @click="onRemoveAvatar"
            >
              恢复默认
            </Button>
          </div>
        </div>
      </section>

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
.profile-avatar-card {
  display: flex;
  align-items: center;
  gap: var(--space-4);
  margin: 0 var(--space-4) var(--space-4);
  padding: var(--space-4);
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
}

.profile-avatar-trigger {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 72px;
  width: 72px;
  height: 72px;
  padding: 0;
  border: 0;
  border-radius: 50%;
  background: transparent;
  cursor: pointer;
}

.profile-avatar-trigger:disabled {
  cursor: progress;
}

.profile-avatar-trigger:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 3px;
}

.profile-avatar-mask {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: rgba(28, 25, 23, 0.5);
  color: #fff;
  font-size: var(--fs-xs);
  font-weight: 600;
  pointer-events: none;
}

.profile-avatar-mask--hover {
  opacity: 0;
  transition: opacity 0.2s var(--ease-out);
}

@media (hover: hover) {
  .profile-avatar-trigger:hover:not(:disabled) .profile-avatar-mask--hover {
    opacity: 1;
  }
}

@media (prefers-reduced-motion: reduce) {
  .profile-avatar-mask--hover {
    transition: none;
  }
}

.profile-avatar-badge {
  position: absolute;
  right: 0;
  bottom: 0;
  display: grid;
  place-items: center;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  background: var(--paper);
  border: 1px solid var(--line2);
  color: var(--ink2);
  box-shadow: var(--sh1);
  font-size: 13px;
  line-height: 1;
  pointer-events: none;
}

.profile-avatar-input {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip: rect(0 0 0 0);
  clip-path: inset(50%);
  white-space: nowrap;
}

.profile-avatar-info {
  min-width: 0;
  flex: 1 1 auto;
}

.profile-avatar-title {
  margin: 0;
  font-size: var(--fs-base);
  font-weight: 700;
  color: var(--ink);
}

.profile-avatar-hint {
  margin: 4px 0 0;
  font-size: var(--fs-xs);
  color: var(--muted);
  line-height: 1.5;
}

.profile-avatar-actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  margin-top: var(--space-3);
}

.profile-avatar-actions :deep(.van-button) {
  min-height: 36px;
}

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
