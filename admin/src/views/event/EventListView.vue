<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { eventsApi, type EventItem, type EventStatus } from '@/api/events'
import { errorMessage } from '@/api/http'
import { siteSettingApi, type HomeBanner } from '@/api/site'
import ActionMenu from '@/components/ActionMenu.vue'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusTag, { type StatusTone } from '@/components/StatusTag.vue'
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

/** 低频与危险操作收进「更多」；下架标红，处理函数里仍有二次确认 */
function moreActions(row: EventItem) {
  const publish = auth.can('event:publish')
  return [
    { key: 'publish', label: row.status === 'closed' ? '解除截止' : '上架', show: publish && row.status !== 'published' },
    { key: 'close', label: '截止报名', show: publish && row.status === 'published' && ['open', 'full'].includes(row.phase) },
    { key: 'export', label: '导出 CSV', show: auth.can('event:export'), disabled: !!exporting.value },
    { key: 'unpublish', label: '下架', danger: true, show: publish && row.status !== 'unpublished' },
  ]
}

function onMore(row: EventItem, key: string) {
  if (key === 'publish') void change(row, 'published')
  else if (key === 'close') void change(row, 'closed')
  else if (key === 'unpublish') void change(row, 'unpublished')
  else if (key === 'export') void exportCsv(row.id)
}

const PHASE_TONES: Record<string, StatusTone> = { open: 'ok', full: 'warn', deadline: 'info', ended: 'off', unpublished: 'off' }

onMounted(() => load())
</script>

<template>
  <PageHeader title="活动管理" description="发布与编辑校友活动，查看报名名单、签到与导出。">
    <el-button v-if="auth.can('banner:manage')" @click="openBanner">首页轮播</el-button>
    <el-button v-if="auth.can('event:edit') && auth.can('event:view')" type="primary" @click="editor = null">
      发布活动
    </el-button>
  </PageHeader>
  <div v-if="!auth.can('event:view')" class="panel"><EmptyState image="lock" description="当前账号没有查看活动的权限" /></div>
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
      <EmptyState v-if="!rows.length && !loading" description="还没有符合条件的活动" compact />
      <article v-for="row in rows" :key="row.id" class="line">
        <div class="title">
          <strong>{{ row.title }}</strong>
          <div class="muted">{{ row.categoryName }} · {{ row.location }}</div>
        </div>
        <div class="dates">{{ formatTime(row.startTime) }} 开始
          <div class="muted">{{ formatTime(row.regDeadline) }} 截止</div>
        </div>
        <div class="phase">
          <StatusTag :status="row.phase" :label="row.phaseText" :tone="PHASE_TONES[row.phase]" />
          <div class="muted">{{ statuses[row.status] }}{{ row.showInBanner && row.phase === 'open' ? ' · 首页展示' : '' }}</div>
        </div>
        <div class="num"><span class="mobile">已报 </span>{{ row.registeredCount }} / {{ row.capacity || '不限' }}</div>
        <div class="row-actions">
          <el-button v-if="auth.can('event:edit')" type="primary" link @click="editor = row.id">编辑</el-button>
          <el-button v-if="auth.can('event:registration')" type="primary" link @click="roster = row">报名名单</el-button>
          <ActionMenu :items="moreActions(row)" :disabled="!!acting || exporting === row.id" @select="onMore(row, $event)" />
        </div>
      </article>
      <div class="pager">
        <el-pagination :current-page="query.page" :total="total" :page-size="20" :pager-count="5"
          layout="prev, pager, next" background @current-change="load" />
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
  grid-template-columns: minmax(0, 1fr) 176px 132px 96px 196px;
  align-items: center;
  gap: 16px;
  min-height: 52px;
  padding: 14px 20px;
  line-height: 1.6;
  overflow-wrap: anywhere;
}
.headings {
  min-height: 44px;
  padding-block: 0;
  background: var(--el-table-header-bg-color);
  color: var(--ink2);
  font-size: var(--fs-xs);
  font-weight: 600;
  letter-spacing: 0.02em;
  border-bottom: 1px solid var(--line-soft);
}
article { transition: background-color 0.15s var(--ease-out); }
article + article { border-top: 1px solid var(--line-soft); }
article:hover { background: var(--el-table-row-hover-bg-color); }
.title strong { color: var(--ink); font-size: var(--fs-base); }
.title .muted, .dates .muted, .phase .muted { font-size: var(--fs-xs); }
.dates { font-family: var(--num); font-variant-numeric: tabular-nums; }
.phase { display: flex; flex-direction: column; align-items: flex-start; gap: 4px; }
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
