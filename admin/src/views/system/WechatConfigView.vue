<script setup lang="ts">
// 微信配置（菜单 WechatConfig，权限 wechat:config）：公众号 AppID、AppSecret 与“服务器配置”的 Token、EncodingAESKey。
// 保存后立即生效；密钥只写不读，留空表示不修改（docs/database.md 第 7 节 2026-12-14）。
// 测试号只支持明文模式；正式服务号一律用安全模式。
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { errorMessage } from '@/api/http'
import { wechatConfigApi, type WechatConfigView, type WechatTestResult } from '@/api/wechat'
import { formatTime } from '@/utils/labels'
import PageHeader from '@/components/PageHeader.vue'

const view = ref<WechatConfigView | null>(null)
const loading = ref(false)
const saving = ref(false)
const testing = ref(false)
const testResult = ref<WechatTestResult | null>(null)
const formRef = ref<FormInstance>()
const form = reactive({ appId: '', appSecret: '', token: '', encodingAesKey: '', encryptMode: 'plain' as 'plain' | 'safe' })

const rules: FormRules = {
  appId: [
    { required: true, message: '请填写 AppID', trigger: 'blur' },
    { pattern: /^wx[0-9a-f]{16}$/, message: 'AppID 应为 wx 开头的 18 位', trigger: 'blur' },
  ],
  appSecret: [{ pattern: /^[0-9A-Za-z]{32}$/, message: 'AppSecret 应为 32 位字母或数字', trigger: 'blur' }],
  token: [{ pattern: /^[0-9A-Za-z]{3,32}$/, message: 'Token 应为 3–32 位英文或数字', trigger: 'blur' }],
  encodingAesKey: [{ pattern: /^[0-9A-Za-z]{43}$/, message: 'EncodingAESKey 应为 43 位英文或数字', trigger: 'blur' }],
}

const keepHint = '已设置；留空表示不修改'
const appIdChanged = computed(() => !!view.value?.appId && form.appId.trim() !== view.value.appId)

async function load() {
  loading.value = true
  try {
    view.value = await wechatConfigApi.get()
    form.appId = view.value.appId ?? ''
    form.encryptMode = view.value.encryptMode
    form.appSecret = ''
    form.token = ''
    form.encodingAesKey = ''
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    loading.value = false
  }
}

async function save() {
  if (!formRef.value || saving.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    await wechatConfigApi.update({
      appId: form.appId.trim(),
      appSecret: form.appSecret.trim(),
      token: form.token.trim(),
      encodingAesKey: form.encodingAesKey.trim(),
      encryptMode: form.encryptMode,
    })
    ElMessage.success('已保存，立即生效')
    testResult.value = null
    await load()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    saving.value = false
  }
}

async function test() {
  testing.value = true
  try {
    testResult.value = await wechatConfigApi.test()
  } catch (e) {
    testResult.value = { ok: false, message: errorMessage(e), hint: null }
  } finally {
    testing.value = false
  }
}

/** 随机生成 Token（32 位）或 EncodingAESKey（43 位），只含字母和数字 */
function randomText(length: number): string {
  const chars = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789'
  const bytes = crypto.getRandomValues(new Uint8Array(length * 2))
  let out = ''
  for (const b of bytes) {
    if (b < 248) out += chars[b % 62] // 丢掉 248–255，避免取模偏差
    if (out.length === length) break
  }
  return out.length === length ? out : randomText(length)
}

async function copy(text: string) {
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success('已复制')
  } catch {
    ElMessage.warning('复制失败，请手动选中复制')
  }
}

onMounted(load)
</script>

<template>
  <PageHeader title="微信配置" description="服务号接入参数，用于微信登录与消息推送；密钥加密保存。" />

  <el-alert v-if="view && !view.secretKeyReady" type="warning" show-icon :closable="false" class="wx__alert"
    title="服务器尚未配置密钥加密，暂时无法保存，请联系技术人员处理。" />
  <el-alert v-if="view?.problem" type="error" show-icon :closable="false" class="wx__alert" :title="view.problem" />

  <div v-loading="loading" class="panel wx__panel">
    <el-form ref="formRef" :model="form" :rules="rules" label-width="150px" class="wx__form" @submit.prevent="save">
      <h2 class="wx__heading">公众号</h2>
      <el-form-item label="AppID" prop="appId">
        <el-input v-model="form.appId" placeholder="wx 开头的 18 位" maxlength="18" autocomplete="off" />
      </el-form-item>
      <el-form-item label="AppSecret" prop="appSecret">
        <el-input v-model="form.appSecret" type="password" show-password autocomplete="new-password" maxlength="32"
          :placeholder="view?.appSecretSet && !appIdChanged ? keepHint : '32 位，公众号后台“基本配置”里获取'" />
        <p v-if="appIdChanged" class="wx__tip">换了 AppID，要同时填写这个公众号的 AppSecret。</p>
      </el-form-item>

      <h2 class="wx__heading">服务器配置（接收微信推送）</h2>
      <el-form-item label="服务器地址（URL）">
        <div class="wx__row">
          <el-input :model-value="view?.callbackUrl ?? ''" readonly />
          <el-button @click="copy(view?.callbackUrl ?? '')">复制</el-button>
        </div>
        <p class="wx__tip">填到测试号页面的“接口配置信息”，或正式服务号的“基本配置 → 服务器配置”。</p>
      </el-form-item>
      <el-form-item label="Token" prop="token">
        <div class="wx__row">
          <el-input v-model="form.token" maxlength="32" autocomplete="off"
            :placeholder="view?.tokenSet ? keepHint : '3–32 位英文或数字'" />
          <el-button @click="form.token = randomText(32)">随机生成</el-button>
        </div>
        <p class="wx__tip">与公众号后台填的 Token 一致。改了这里，公众号后台也要同时改。</p>
      </el-form-item>
      <el-form-item label="消息加解密方式">
        <el-radio-group v-model="form.encryptMode">
          <el-radio value="plain">明文模式（测试号）</el-radio>
          <el-radio value="safe">安全模式（正式服务号）</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item v-if="form.encryptMode === 'safe' || view?.aesKeySet" label="EncodingAESKey" prop="encodingAesKey">
        <div class="wx__row">
          <el-input v-model="form.encodingAesKey" maxlength="43" autocomplete="off"
            :placeholder="view?.aesKeySet ? keepHint : '43 位英文或数字'" />
          <el-button @click="form.encodingAesKey = randomText(43)">随机生成</el-button>
        </div>
      </el-form-item>
      <el-form-item label="最近收到推送">
        <span v-if="view?.lastEventAt">{{ formatTime(view.lastEventAt) }}</span>
        <span v-else class="muted">还没有收到过。在公众号后台保存服务器配置并关注一次公众号，这里就会更新。</span>
      </el-form-item>

      <el-form-item>
        <el-button type="primary" native-type="submit" :loading="saving">保存</el-button>
        <el-button :loading="testing" @click="test">测试连接</el-button>
      </el-form-item>
      <el-form-item v-if="testResult">
        <el-alert :type="testResult.ok ? 'success' : 'error'" :title="testResult.message" :description="testResult.hint ?? ''"
          show-icon :closable="false" />
      </el-form-item>
    </el-form>
  </div>
</template>

<style scoped>
.wx__alert {
  margin-bottom: var(--space-4);
}

.wx__panel {
  padding: var(--space-5) var(--space-6);
}

.wx__form {
  max-width: 720px;
}

.wx__heading {
  margin: 0 0 var(--space-4);
  font-size: var(--fs-md);
  font-weight: 600;
  color: var(--text-strong);
}

.wx__heading:not(:first-child) {
  margin-top: var(--space-6);
}

.wx__row {
  display: flex;
  gap: var(--space-2);
  width: 100%;
}

.wx__row .el-input {
  flex: 1;
  min-width: 0;
}

.wx__tip {
  margin: var(--space-1) 0 0;
  font-size: var(--fs-xs);
  line-height: 1.6;
  color: var(--text-muted);
}

@media (max-width: 680px) {
  .wx__panel {
    padding: var(--space-4);
  }

  .wx__form :deep(.el-form-item) {
    display: block;
  }

  .wx__form :deep(.el-form-item__label) {
    justify-content: flex-start;
    width: auto !important;
  }
}
</style>
