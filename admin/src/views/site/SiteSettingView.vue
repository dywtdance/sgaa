<script setup lang="ts">
// 站点设置与品牌页内容（菜单 SiteSetting，权限 site:view / site:setting / banner:manage）。
// 复用第 03 步 ImageUpload 组件维护公众号二维码与首页轮播默认横幅图；仅提交 upload_file.id。
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { errorMessage } from '@/api/http'
import type { UploadedImage } from '@/api/images'
import {
  siteSettingApi,
  type BannerStyle,
  type ChapterItem,
  type MilestoneItem,
  type OrgItem,
} from '@/api/site'
import ImageUpload from '@/components/ImageUpload.vue'
import { useAuthStore } from '@/stores/auth'
import PageHeader from '@/components/PageHeader.vue'
import StatusTag from '@/components/StatusTag.vue'

const auth = useAuthStore()
const canViewSite = computed(() => auth.can('site:view'))
const canEditSite = computed(() => auth.can('site:setting'))
const canManageBanner = computed(() => auth.can('banner:manage'))
// AdminImageController 对 bizType=site 校验 site:setting
const canUploadBannerImage = computed(() => canManageBanner.value && canEditSite.value)

const activeTab = ref<'profile' | 'banner' | 'about' | 'join' | 'contact' | 'icp'>('profile')
const loading = ref(false)

// ---- 1. 基本信息 ----
const profileFormRef = ref<FormInstance>()
const profile = reactive({
  siteName: '',
  slogan: '',
  intro: '',
  secretaryEmail: '',
  reviewEtaText: '',
  showStats: true,
})
const qrImage = ref<UploadedImage | null>(null)
const savingProfile = ref(false)

const profileRules: FormRules = {
  siteName: [
    { required: true, message: '请填写网站名称', trigger: 'blur' },
    { max: 64, message: '网站名称最多 64 个字', trigger: 'blur' },
  ],
  slogan: [
    { required: true, message: '请填写校友会口号', trigger: 'blur' },
    { max: 120, message: '校友会口号最多 120 个字', trigger: 'blur' },
  ],
  intro: [
    { required: true, message: '请填写一句话简介', trigger: 'blur' },
    { max: 500, message: '一句话简介最多 500 个字', trigger: 'blur' },
  ],
  secretaryEmail: [
    {
      validator: (_rule, val: string, cb) => {
        const s = (val ?? '').trim()
        if (!s || /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(s)) cb()
        else cb(new Error('请输入有效的邮箱地址'))
      },
      trigger: 'blur',
    },
  ],
  reviewEtaText: [{ max: 100, message: '预计审核时长最多 100 个字', trigger: 'blur' }],
}

// ---- 2. 首页轮播 ----
const bannerFormRef = ref<FormInstance>()
const banner = reactive({
  enabled: true,
  style: 'ticker' as BannerStyle,
  autoplaySeconds: 4,
  headlinePrefix: '',
})
const bannerImage = ref<UploadedImage | null>(null)
const savingBanner = ref(false)

const bannerRules: FormRules = {
  autoplaySeconds: [{ type: 'number', required: true, min: 2, max: 30, message: '轮播间隔应在 2–30 秒之间', trigger: 'change' }],
  headlinePrefix: [{ max: 40, message: '消息条前缀最多 40 个字', trigger: 'blur' }],
}

// ---- 3. 品牌页：关于我们 / 加入我们 / 联系我们 ----
const about = reactive({
  mission: '',
  orgStructure: [] as OrgItem[],
  milestones: [] as MilestoneItem[],
})
const savingAbout = ref(false)

const join = reactive({
  conditions: [] as string[],
  steps: [] as string[],
  benefits: [] as string[],
})
const savingJoin = ref(false)

const contact = reactive({
  chapters: [] as ChapterItem[],
})
const savingContact = ref(false)

// ---- 4. 页脚备案 ----
const icpFormRef = ref<FormInstance>()
const icp = reactive({
  icpNumber: '',
  icpLink: 'https://beian.miit.gov.cn/',
})
const savingIcp = ref(false)

const icpRules: FormRules = {
  icpNumber: [{ max: 64, message: '备案号最多 64 个字', trigger: 'blur' }],
  icpLink: [
    {
      validator: (_rule, val: string, cb) => {
        const s = (val ?? '').trim()
        if (!s || s.startsWith('https://') || s.startsWith('http://')) cb()
        else cb(new Error('备案链接需以 http:// 或 https:// 开头'))
      },
      trigger: 'blur',
    },
  ],
}

function applyBanner(data: Awaited<ReturnType<typeof siteSettingApi.getBanner>>) {
  banner.enabled = data.enabled
  banner.style = data.style
  banner.autoplaySeconds = data.autoplaySeconds
  banner.headlinePrefix = data.headlinePrefix
  bannerImage.value = data.bannerImage
}

async function load() {
  loading.value = true
  try {
    if (!canViewSite.value && canManageBanner.value) {
      activeTab.value = 'banner'
      applyBanner(await siteSettingApi.getBanner())
      return
    }
    const all = await siteSettingApi.getAll()
    profile.siteName = all.profile.siteName
    profile.slogan = all.profile.slogan
    profile.intro = all.profile.intro
    profile.secretaryEmail = all.profile.secretaryEmail
    profile.reviewEtaText = all.profile.reviewEtaText
    profile.showStats = all.profile.showStats
    qrImage.value = all.profile.wechatQrImage

    applyBanner(all.banner)

    about.mission = all.about.mission
    about.orgStructure = all.about.orgStructure.map((i) => ({ ...i }))
    about.milestones = all.about.milestones.map((i) => ({ ...i }))

    join.conditions = [...all.join.conditions]
    join.steps = [...all.join.steps]
    join.benefits = [...all.join.benefits]

    contact.chapters = all.contact.chapters.map((i) => ({ ...i }))

    icp.icpNumber = all.icp.icpNumber
    icp.icpLink = all.icp.icpLink
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    loading.value = false
  }
}

function moveItem<T>(list: T[], index: number, delta: number) {
  const next = index + delta
  if (next < 0 || next >= list.length) return
  const item = list[index]
  list[index] = list[next]
  list[next] = item
}

async function saveProfile() {
  if (!profileFormRef.value || savingProfile.value) return
  if (!(await profileFormRef.value.validate().catch(() => false))) return
  savingProfile.value = true
  try {
    const saved = await siteSettingApi.updateProfile({
      siteName: profile.siteName.trim(),
      slogan: profile.slogan.trim(),
      intro: profile.intro.trim(),
      secretaryEmail: profile.secretaryEmail.trim(),
      wechatQrFileId: qrImage.value?.id ?? null,
      reviewEtaText: profile.reviewEtaText.trim(),
      showStats: profile.showStats,
    })
    qrImage.value = saved.wechatQrImage
    ElMessage.success('站点基本信息已保存')
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    savingProfile.value = false
  }
}

async function saveBanner() {
  if (!bannerFormRef.value || savingBanner.value) return
  if (!(await bannerFormRef.value.validate().catch(() => false))) return
  savingBanner.value = true
  try {
    const saved = await siteSettingApi.updateBanner({
      enabled: banner.enabled,
      style: banner.style,
      autoplaySeconds: banner.autoplaySeconds,
      headlinePrefix: banner.headlinePrefix.trim(),
      bannerFileId: bannerImage.value?.id ?? null,
    })
    applyBanner(saved)
    ElMessage.success('首页轮播配置已保存')
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    savingBanner.value = false
  }
}

async function saveAbout() {
  if (savingAbout.value) return
  savingAbout.value = true
  try {
    const saved = await siteSettingApi.updateAbout({
      mission: about.mission.trim(),
      orgStructure: about.orgStructure.map((i) => ({ name: i.name.trim(), desc: i.desc.trim() })),
      milestones: about.milestones.map((i) => ({ year: i.year.trim(), text: i.text.trim() })),
    })
    about.mission = saved.mission
    about.orgStructure = saved.orgStructure.map((i) => ({ ...i }))
    about.milestones = saved.milestones.map((i) => ({ ...i }))
    ElMessage.success('「关于我们」内容已保存')
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    savingAbout.value = false
  }
}

async function saveJoin() {
  if (savingJoin.value) return
  savingJoin.value = true
  try {
    const saved = await siteSettingApi.updateJoin({
      conditions: join.conditions.map((s) => s.trim()),
      steps: join.steps.map((s) => s.trim()),
      benefits: join.benefits.map((s) => s.trim()),
    })
    join.conditions = [...saved.conditions]
    join.steps = [...saved.steps]
    join.benefits = [...saved.benefits]
    ElMessage.success('「加入我们」内容已保存')
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    savingJoin.value = false
  }
}

async function saveContact() {
  if (savingContact.value) return
  savingContact.value = true
  try {
    const saved = await siteSettingApi.updateContact({
      chapters: contact.chapters.map((i) => ({ name: i.name.trim(), contact: i.contact.trim() })),
    })
    contact.chapters = saved.chapters.map((i) => ({ ...i }))
    ElMessage.success('「联系我们」内容已保存')
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    savingContact.value = false
  }
}

async function saveIcp() {
  if (!icpFormRef.value || savingIcp.value) return
  if (!(await icpFormRef.value.validate().catch(() => false))) return
  savingIcp.value = true
  try {
    const saved = await siteSettingApi.updateIcp({
      icpNumber: icp.icpNumber.trim(),
      icpLink: icp.icpLink.trim(),
    })
    icp.icpNumber = saved.icpNumber
    icp.icpLink = saved.icpLink
    ElMessage.success('页脚备案信息已保存')
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    savingIcp.value = false
  }
}

onMounted(load)
</script>

<template>
  <PageHeader title="站点设置" description="维护站点资料、首页轮播、品牌页与隐私政策等前台展示内容。">
    <StatusTag v-if="!canEditSite && !canManageBanner" status="readonly" label="只读权限" tone="info" />
  </PageHeader>

  <div v-loading="loading" class="panel site-panel">
    <el-tabs v-model="activeTab" class="site-tabs">
      <!-- 基本信息 -->
      <el-tab-pane v-if="canViewSite" label="基本信息" name="profile">
        <el-alert
          v-if="!canEditSite"
          type="info"
          show-icon
          :closable="false"
          class="site-alert"
          title="当前账号仅有查看权限，无法保存修改。"
        />
        <el-form
          ref="profileFormRef"
          :model="profile"
          :rules="profileRules"
          :disabled="!canEditSite"
          label-width="136px"
          class="site-form"
          @submit.prevent="saveProfile"
        >
          <el-form-item label="网站名称" prop="siteName">
            <el-input v-model="profile.siteName" maxlength="64" placeholder="如：SGAA 校友会" />
            <p class="site-tip">须与备案的网站名称一致。</p>
          </el-form-item>
          <el-form-item label="校友会口号" prop="slogan">
            <el-input v-model="profile.slogan" maxlength="120" placeholder="展示在首页品牌区与关于我们" />
          </el-form-item>
          <el-form-item label="一句话简介" prop="intro">
            <el-input
              v-model="profile.intro"
              type="textarea"
              :rows="3"
              maxlength="500"
              show-word-limit
              placeholder="简要介绍校友会定位与宗旨"
            />
          </el-form-item>
          <el-form-item label="秘书处邮箱" prop="secretaryEmail">
            <el-input v-model="profile.secretaryEmail" maxlength="128" placeholder="如：secretary@example.invalid" />
          </el-form-item>
          <el-form-item label="预计审核时长" prop="reviewEtaText">
            <el-input v-model="profile.reviewEtaText" maxlength="100" placeholder="如：一般在 1–2 个工作日内完成审核" />
          </el-form-item>
          <el-form-item label="显示侧边栏统计">
            <el-switch v-model="profile.showStats" active-text="显示" inactive-text="隐藏" />
            <p class="site-tip">控制首页侧边栏是否展示认证校友、照片、文章与留言统计。</p>
          </el-form-item>
          <el-form-item label="公众号二维码">
            <div class="site-upload">
              <ImageUpload v-model="qrImage" biz-type="site" :disabled="!canEditSite" />
              <el-button v-if="qrImage && canEditSite" text type="danger" class="site-clear-btn" @click="qrImage = null">
                移除二维码图片
              </el-button>
            </div>
          </el-form-item>
          <el-form-item v-if="canEditSite">
            <el-button type="primary" native-type="submit" :loading="savingProfile" class="site-save-btn">
              保存基本信息
            </el-button>
          </el-form-item>
        </el-form>
      </el-tab-pane>

      <!-- 首页轮播 -->
      <el-tab-pane v-if="canViewSite || canManageBanner" label="首页轮播" name="banner">
        <el-alert
          v-if="!canManageBanner"
          type="info"
          show-icon
          :closable="false"
          class="site-alert"
          title="当前账号没有「首页轮播配置」权限，仅可查看。"
        />
        <el-form
          ref="bannerFormRef"
          :model="banner"
          :rules="bannerRules"
          :disabled="!canManageBanner"
          label-width="136px"
          class="site-form"
          @submit.prevent="saveBanner"
        >
          <el-form-item label="启用首页轮播">
            <el-switch v-model="banner.enabled" active-text="开启" inactive-text="关闭" />
          </el-form-item>
          <el-form-item label="展示样式">
            <el-radio-group v-model="banner.style">
              <el-radio value="ticker">滚动消息条（Ticker）</el-radio>
              <el-radio value="banner">视觉横幅（Banner 大图）</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="轮播间隔（秒）" prop="autoplaySeconds">
            <el-input-number v-model="banner.autoplaySeconds" :min="2" :max="30" controls-position="right" />
            <p class="site-tip">2–30 秒之间，默认 4 秒。</p>
          </el-form-item>
          <el-form-item label="消息条前缀" prop="headlinePrefix">
            <el-input v-model="banner.headlinePrefix" maxlength="40" placeholder="如：校友活动快讯" />
          </el-form-item>
          <el-form-item label="默认横幅配图">
            <div class="site-upload">
              <ImageUpload v-model="bannerImage" biz-type="site" :disabled="!canUploadBannerImage" />
              <el-button
                v-if="bannerImage && canManageBanner"
                text
                type="danger"
                class="site-clear-btn"
                @click="bannerImage = null"
              >
                移除默认横幅图
              </el-button>
              <p v-if="canManageBanner && !canEditSite" class="site-tip">
                上传新图片需同时具备「修改站点设置与品牌页」权限。
              </p>
              <p v-else class="site-tip">选填。当选择视觉横幅样式且活动未单独配置封面时作为默认配图。</p>
            </div>
          </el-form-item>
          <el-form-item v-if="canManageBanner">
            <el-button type="primary" native-type="submit" :loading="savingBanner" class="site-save-btn">
              保存首页轮播
            </el-button>
          </el-form-item>
        </el-form>
      </el-tab-pane>

      <!-- 关于我们 -->
      <el-tab-pane v-if="canViewSite" label="关于我们" name="about">
        <el-alert
          v-if="!canEditSite"
          type="info"
          show-icon
          :closable="false"
          class="site-alert"
          title="当前账号仅有查看权限，无法保存修改。"
        />
        <el-form :disabled="!canEditSite" label-width="120px" class="site-form site-form--wide" @submit.prevent="saveAbout">
          <el-form-item label="校友会使命">
            <el-input
              v-model="about.mission"
              type="textarea"
              :rows="3"
              maxlength="1000"
              show-word-limit
              placeholder="阐述校友会成立初衷与长期使命"
            />
          </el-form-item>

          <el-form-item label="组织架构">
            <div class="list-editor">
              <div v-for="(item, idx) in about.orgStructure" :key="`org-${idx}`" class="list-row">
                <el-input v-model="item.name" maxlength="40" placeholder="机构名称（如：理事会）" class="list-row__short" />
                <el-input v-model="item.desc" maxlength="200" placeholder="职责说明" class="list-row__long" />
                <div v-if="canEditSite" class="list-row__ops">
                  <el-button size="small" :disabled="idx === 0" @click="moveItem(about.orgStructure, idx, -1)">上移</el-button>
                  <el-button size="small" :disabled="idx === about.orgStructure.length - 1" @click="moveItem(about.orgStructure, idx, 1)">下移</el-button>
                  <el-button size="small" type="danger" plain @click="about.orgStructure.splice(idx, 1)">删除</el-button>
                </div>
              </div>
              <el-button v-if="canEditSite" plain @click="about.orgStructure.push({ name: '', desc: '' })">
                添加组织架构
              </el-button>
            </div>
          </el-form-item>

          <el-form-item label="大事记">
            <div class="list-editor">
              <div v-for="(item, idx) in about.milestones" :key="`ms-${idx}`" class="list-row">
                <el-input v-model="item.year" maxlength="20" placeholder="年份（如：2026）" class="list-row__short" />
                <el-input v-model="item.text" maxlength="200" placeholder="事件内容" class="list-row__long" />
                <div v-if="canEditSite" class="list-row__ops">
                  <el-button size="small" :disabled="idx === 0" @click="moveItem(about.milestones, idx, -1)">上移</el-button>
                  <el-button size="small" :disabled="idx === about.milestones.length - 1" @click="moveItem(about.milestones, idx, 1)">下移</el-button>
                  <el-button size="small" type="danger" plain @click="about.milestones.splice(idx, 1)">删除</el-button>
                </div>
              </div>
              <el-button v-if="canEditSite" plain @click="about.milestones.push({ year: '', text: '' })">
                添加大事记
              </el-button>
            </div>
          </el-form-item>

          <el-form-item v-if="canEditSite">
            <el-button type="primary" native-type="submit" :loading="savingAbout" class="site-save-btn">
              保存关于我们
            </el-button>
          </el-form-item>
        </el-form>
      </el-tab-pane>

      <!-- 加入我们 -->
      <el-tab-pane v-if="canViewSite" label="加入我们" name="join">
        <el-alert
          v-if="!canEditSite"
          type="info"
          show-icon
          :closable="false"
          class="site-alert"
          title="当前账号仅有查看权限，无法保存修改。"
        />
        <el-form :disabled="!canEditSite" label-width="120px" class="site-form site-form--wide" @submit.prevent="saveJoin">
          <el-form-item label="认证条件">
            <div class="list-editor">
              <div v-for="(_item, idx) in join.conditions" :key="`cond-${idx}`" class="list-row">
                <el-input v-model="join.conditions[idx]" maxlength="200" placeholder="输入一条认证条件" class="list-row__long" />
                <div v-if="canEditSite" class="list-row__ops">
                  <el-button size="small" :disabled="idx === 0" @click="moveItem(join.conditions, idx, -1)">上移</el-button>
                  <el-button size="small" :disabled="idx === join.conditions.length - 1" @click="moveItem(join.conditions, idx, 1)">下移</el-button>
                  <el-button size="small" type="danger" plain @click="join.conditions.splice(idx, 1)">删除</el-button>
                </div>
              </div>
              <el-button v-if="canEditSite" plain @click="join.conditions.push('')">添加认证条件</el-button>
            </div>
          </el-form-item>

          <el-form-item label="申请流程">
            <div class="list-editor">
              <div v-for="(_item, idx) in join.steps" :key="`step-${idx}`" class="list-row">
                <el-input v-model="join.steps[idx]" maxlength="200" placeholder="输入一步申请流程" class="list-row__long" />
                <div v-if="canEditSite" class="list-row__ops">
                  <el-button size="small" :disabled="idx === 0" @click="moveItem(join.steps, idx, -1)">上移</el-button>
                  <el-button size="small" :disabled="idx === join.steps.length - 1" @click="moveItem(join.steps, idx, 1)">下移</el-button>
                  <el-button size="small" type="danger" plain @click="join.steps.splice(idx, 1)">删除</el-button>
                </div>
              </div>
              <el-button v-if="canEditSite" plain @click="join.steps.push('')">添加流程步骤</el-button>
            </div>
          </el-form-item>

          <el-form-item label="会员权益">
            <div class="list-editor">
              <div v-for="(_item, idx) in join.benefits" :key="`ben-${idx}`" class="list-row">
                <el-input v-model="join.benefits[idx]" maxlength="200" placeholder="输入一项会员权益" class="list-row__long" />
                <div v-if="canEditSite" class="list-row__ops">
                  <el-button size="small" :disabled="idx === 0" @click="moveItem(join.benefits, idx, -1)">上移</el-button>
                  <el-button size="small" :disabled="idx === join.benefits.length - 1" @click="moveItem(join.benefits, idx, 1)">下移</el-button>
                  <el-button size="small" type="danger" plain @click="join.benefits.splice(idx, 1)">删除</el-button>
                </div>
              </div>
              <el-button v-if="canEditSite" plain @click="join.benefits.push('')">添加会员权益</el-button>
            </div>
          </el-form-item>

          <el-form-item v-if="canEditSite">
            <el-button type="primary" native-type="submit" :loading="savingJoin" class="site-save-btn">
              保存加入我们
            </el-button>
          </el-form-item>
        </el-form>
      </el-tab-pane>

      <!-- 联系我们 -->
      <el-tab-pane v-if="canViewSite" label="联系我们" name="contact">
        <el-alert
          v-if="!canEditSite"
          type="info"
          show-icon
          :closable="false"
          class="site-alert"
          title="当前账号仅有查看权限，无法保存修改。"
        />
        <el-form :disabled="!canEditSite" label-width="120px" class="site-form site-form--wide" @submit.prevent="saveContact">
          <el-form-item label="分会联系人">
            <div class="list-editor">
              <div v-for="(item, idx) in contact.chapters" :key="`ch-${idx}`" class="list-row">
                <el-input v-model="item.name" maxlength="40" placeholder="分会名称（如：华东分会）" class="list-row__short" />
                <el-input v-model="item.contact" maxlength="120" placeholder="联系人与邮箱/微信号" class="list-row__long" />
                <div v-if="canEditSite" class="list-row__ops">
                  <el-button size="small" :disabled="idx === 0" @click="moveItem(contact.chapters, idx, -1)">上移</el-button>
                  <el-button size="small" :disabled="idx === contact.chapters.length - 1" @click="moveItem(contact.chapters, idx, 1)">下移</el-button>
                  <el-button size="small" type="danger" plain @click="contact.chapters.splice(idx, 1)">删除</el-button>
                </div>
              </div>
              <el-button v-if="canEditSite" plain @click="contact.chapters.push({ name: '', contact: '' })">
                添加分会联系人
              </el-button>
            </div>
          </el-form-item>
          <el-form-item v-if="canEditSite">
            <el-button type="primary" native-type="submit" :loading="savingContact" class="site-save-btn">
              保存联系我们
            </el-button>
          </el-form-item>
        </el-form>
      </el-tab-pane>

      <!-- 页脚备案 -->
      <el-tab-pane v-if="canViewSite" label="页脚备案" name="icp">
        <el-alert
          v-if="!canEditSite"
          type="info"
          show-icon
          :closable="false"
          class="site-alert"
          title="当前账号仅有查看权限，无法保存修改。"
        />
        <el-form
          ref="icpFormRef"
          :model="icp"
          :rules="icpRules"
          :disabled="!canEditSite"
          label-width="136px"
          class="site-form"
          @submit.prevent="saveIcp"
        >
          <el-form-item label="ICP 备案号" prop="icpNumber">
            <el-input v-model="icp.icpNumber" maxlength="64" placeholder="如：京ICP备2026000001号-1" />
          </el-form-item>
          <el-form-item label="备案查询链接" prop="icpLink">
            <el-input v-model="icp.icpLink" maxlength="255" placeholder="https://beian.miit.gov.cn/" />
          </el-form-item>
          <el-form-item v-if="canEditSite">
            <el-button type="primary" native-type="submit" :loading="savingIcp" class="site-save-btn">
              保存备案信息
            </el-button>
          </el-form-item>
        </el-form>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<style scoped>
.site-panel {
  padding: var(--space-4) var(--space-6) var(--space-6);
}

.site-alert {
  margin-bottom: var(--space-4);
}

.site-form {
  max-width: 720px;
  padding-top: var(--space-2);
}

.site-form--wide {
  max-width: 880px;
}

.site-tip {
  width: 100%;
  margin: var(--space-1) 0 0;
  font-size: var(--fs-xs);
  line-height: 1.6;
  color: var(--text-muted);
}

.site-upload {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--space-2);
  width: 100%;
  min-width: 0;
}

.site-clear-btn {
  padding-left: 0;
  min-height: 44px;
}

.site-save-btn {
  min-height: 44px;
}

.list-editor {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--space-3);
  width: 100%;
}

.list-row {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  width: 100%;
}

.list-row__short {
  flex: 0 0 180px;
}

.list-row__long {
  flex: 1;
  min-width: 0;
}

.list-row__ops {
  display: flex;
  flex: none;
  gap: var(--space-1);
}

.list-row__ops .el-button + .el-button {
  margin-left: 0;
}

@media (max-width: 680px) {
  .site-panel {
    padding: var(--space-3) var(--space-4) var(--space-5);
  }

  .site-form :deep(.el-form-item) {
    display: block;
  }

  .site-form :deep(.el-form-item__label) {
    justify-content: flex-start;
    width: auto !important;
  }

  .list-row {
    flex-direction: column;
    align-items: stretch;
    padding-bottom: var(--space-3);
    border-bottom: 1px solid var(--border-hairline);
  }

  .list-row__short {
    flex: auto;
  }

  .list-row__ops {
    flex-wrap: wrap;
  }

  .list-row__ops .el-button {
    min-height: 44px;
  }

  .site-save-btn {
    width: 100%;
  }
}
</style>
