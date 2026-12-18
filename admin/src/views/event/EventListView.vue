<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { eventsApi, type EventItem, type EventStatus } from '@/api/events'
import { errorMessage } from '@/api/http'
import { siteSettingApi, type HomeBanner } from '@/api/site'
import { useAuthStore } from '@/stores/auth'
import { formatTime } from '@/utils/labels'
import EventEditor from './EventEditor.vue'
import EventRoster from './EventRoster.vue'

const auth = useAuthStore()
const statuses = { published: '已上架', closed: '手动截止', unpublished: '未上架' }
const query = reactive({ keyword: '', status: '', page: 1 })
const rows = ref<EventItem[]>([])
const total = ref(0)
const loading = ref(false)
const acting = ref<number>()
const editor = ref<number | null>()
const roster = ref<EventItem>()
const exporting = ref<number>()
const banner = ref<HomeBanner>()
const savingBanner = ref(false)
let generation = 0

async function load(page = 1) {
  if (!auth.can('event:view')) return
  query.page = page
  loading.value = true
  const current = ++generation
  try {
    const data = await eventsApi.page(query)
    if (current !== generation) return
    rows.value = data.records
    total.value = data.total
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    if (current === generation) loading.value = false
  }
}

async function change(row: EventItem, status: EventStatus) {
  const action = status === 'unpublished' ? '下架' : status === 'closed' ? '截止报名' :
    row.status === 'closed' ? '解除手动截止' : '上架'
  if (!(await ElMessageBox.confirm('《' + row.title + '》将' + action + '。', action, {
    confirmButtonText: action, cancelButtonText: '取消',
  }).catch(() => false))) return
  acting.value = row.id
  try {
    await eventsApi.status(row.id, status)
    ElMessage.success('活动状态已更新')
    await load(query.page)
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    acting.value = undefined
  }
}

async function exportCsv(id: number) {
  if (exporting.value || !auth.can('event:export')) return
  exporting.value = id
  try {
    const blob = await eventsApi.export(id)
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = '活动-' + id + '-报名名单.csv'
    link.click()
    window.setTimeout(() => URL.revokeObjectURL(link.href), 1000)
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    exporting.value = undefined
  }
}

async function openBanner() {
  try {
    banner.value = await siteSettingApi.getBanner()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  }
}

async function saveBanner() {
  if (!banner.value) return
  savingBanner.value = true
  try {
    const { enabled, style, autoplaySeconds, headlinePrefix, bannerFileId } = banner.value
    await siteSettingApi.updateBanner({ enabled, style, autoplaySeconds, headlinePrefix, bannerFileId })
    banner.value = undefined
    ElMessage.success('首页轮播已更新')
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    savingBanner.value = false
  }
}

onMounted(() => load())
</script>

<template>
  <header class="page-head">
    <h2 class="page-title">活动管理</h2>
    <div class="row-actions">
      <el-button v-if="auth.can('banner:manage')" @click="openBanner">首页轮播</el-button>
      <el-button v-if="auth.can('event:edit') && auth.can('event:view')" type="primary" @click="editor = null">
        新建活动
      </el-button>
    </div>
  </header>
  <el-empty v-if="!auth.can('event:view')" description="没有查看活动的权限" />
  <template v-else>
    <form class="filter-bar" @submit.prevent="load()">
      <el-input v-model="query.keyword" placeholder="搜索活动名称" clearable aria-label="活动名称" @clear="load()" />
      <el-select v-model="query.status" placeholder="全部状态" clearable aria-label="活动状态" @change="load()">
        <el-option v-for="(label, value) in statuses" :key="value" :value="value" :label="label" />
      </el-select>
      <el-button native-type="submit" :loading="loading">查询</el-button>
    </form>
    <div v-loading="loading" class="panel">
      <div class="line headings"><span>活动 / 地点</span><span>开始 / 报名截止</span><span>状态</span>
        <span>已报 / 名额</span><span>操作</span></div>
      <el-empty v-if="!rows.length && !loading" description="暂无活动" />
      <article v-for="row in rows" :key="row.id" class="line">
        <div class="title">
          <strong>{{ row.title }}</strong>
          <div class="muted">{{ row.categoryName }} · {{ row.location }}</div>
        </div>
        <div class="dates">{{ formatTime(row.startTime) }} 开始
          <div class="muted">{{ formatTime(row.regDeadline) }} 截止</div>
        </div>
        <div>
          <strong :class="{ open: row.phase === 'open' }">{{ row.phaseText }}</strong>
          <div class="muted">{{ statuses[row.status] }}{{ row.showInBanner && row.phase === 'open' ? ' · 首页' : '' }}</div>
        </div>
        <div><span class="mobile">已报 </span>{{ row.registeredCount }} / {{ row.capacity || '不限' }}</div>
        <div class="row-actions">
          <el-button v-if="auth.can('event:edit')" type="primary" link @click="editor = row.id">编辑</el-button>
          <template v-if="auth.can('event:publish')">
            <el-button v-if="row.status !== 'published'" type="primary" link :disabled="!!acting"
              @click="change(row, 'published')">{{ row.status === 'closed' ? '解除截止' : '上架' }}</el-button>
            <el-button v-if="row.status === 'published' && ['open', 'full'].includes(row.phase)"
              type="primary" link :disabled="!!acting" @click="change(row, 'closed')">截止报名</el-button>
            <el-button v-if="row.status !== 'unpublished'" type="primary" link :disabled="!!acting"
              @click="change(row, 'unpublished')">下架</el-button>
          </template>
          <el-button v-if="auth.can('event:registration')" type="primary" link @click="roster = row">报名名单</el-button>
          <el-button v-if="auth.can('event:export')" type="primary" link :loading="exporting === row.id"
            :disabled="!!exporting" @click="exportCsv(row.id)">导出 CSV</el-button>
        </div>
      </article>
      <div class="pager">
        <el-pagination :current-page="query.page" :total="total" :page-size="20" :pager-count="5"
          layout="prev, pager, next" @current-change="load" />
      </div>
    </div>
  </template>
  <EventEditor v-if="editor !== undefined" :id="editor" @close="editor = undefined"
    @saved="editor = undefined; load(query.page)" />
  <EventRoster v-if="roster" :event="roster" :exporting="!!exporting" @close="roster = undefined"
    @export="exportCsv(roster.id)" />
  <el-dialog v-if="banner" :model-value="true" title="首页轮播" width="min(460px, 94%)" @closed="banner = undefined">
    <el-form label-position="top">
      <el-form-item label="启用轮播"><el-switch v-model="banner.enabled" /></el-form-item>
      <el-form-item label="展示形态">
        <el-radio-group v-model="banner.style">
          <el-radio value="ticker">滚动消息条</el-radio><el-radio value="banner">视觉横幅</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="自动切换间隔（秒）">
        <el-input-number v-model="banner.autoplaySeconds" :min="2" :max="30" :precision="0" />
      </el-form-item>
      <el-form-item label="标题前缀"><el-input v-model="banner.headlinePrefix" maxlength="40" /></el-form-item>
    </el-form>
    <template #footer>
      <el-button type="primary" :loading="savingBanner" @click="saveBanner">保存配置</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.filter-bar .el-input { width: 245px; }
.filter-bar .el-select { width: 160px; }
.line {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 172px 108px 88px minmax(160px, 30%);
  align-items: center;
  gap: 12px;
  padding: 16px 20px;
  line-height: 1.8;
  overflow-wrap: anywhere;
}
.headings { background: var(--bg-subtle); font-weight: 600; padding-block: 10px; }
article { border-top: 1px solid var(--border-hairline); }
.title strong { font-size: var(--fs-base); }
.open { color: var(--ok-text); }
.mobile { display: none; }
@media (max-width: 1150px) {
  .line { grid-template-columns: minmax(0, 1fr) auto; gap: 8px; }
  .headings { display: none; }
  .mobile { display: inline; }
  .title, .dates, .line .row-actions { grid-column: 1 / -1; }
  .line .el-button { min-width: 44px; min-height: 44px; }
}
@media (max-width: 680px) {
  .line { padding: 16px; }
  .el-button, .filter-bar :deep(.el-input__wrapper), .filter-bar :deep(.el-select__wrapper) { min-height: 44px; }
  .filter-bar .el-input, .filter-bar .el-select { width: 100%; }
  .pager { padding-inline: 0; }
}
</style>
