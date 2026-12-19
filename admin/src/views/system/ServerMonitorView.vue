<script setup lang="ts">
// 服务监控（菜单 ServerMonitor，权限 monitor:view）：服务器整机、后端进程（jar）、数据库连接池、MySQL / Redis / 邮件状态、磁盘。
// 数据来自 GET /api/admin/monitor（服务器部分用 OSHI，进程部分用 JDK 管理接口）。打开页面时每 10 秒自动刷新一次，
// 浏览器标签页切到后台时暂停。使用率 80% 起标黄、90% 起标红。
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { errorMessage } from '@/api/http'
import { monitorApi, type MonitorDependency, type MonitorSnapshot } from '@/api/system'
import PageHeader from '@/components/PageHeader.vue'

const REFRESH_MS = 10_000

const data = ref<MonitorSnapshot | null>(null)
const loading = ref(false)
const error = ref('')
const autoRefresh = ref(true)
let timer: number | undefined

async function load() {
  if (loading.value) return
  loading.value = true
  try {
    data.value = await monitorApi.snapshot()
    error.value = ''
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    loading.value = false
  }
}

function tick() {
  if (autoRefresh.value && document.visibilityState === 'visible') void load()
}

onMounted(() => {
  void load()
  timer = window.setInterval(tick, REFRESH_MS)
})
onBeforeUnmount(() => window.clearInterval(timer))

// ---- 格式化 ----
function bytes(n: number | null | undefined): string {
  if (n == null || n < 0) return '—'
  const units = ['B', 'KB', 'MB', 'GB', 'TB']
  let v = n
  let i = 0
  while (v >= 1024 && i < units.length - 1) {
    v /= 1024
    i++
  }
  return `${v >= 100 || i === 0 ? Math.round(v) : v.toFixed(1)} ${units[i]}`
}

function duration(seconds: number): string {
  if (seconds < 0) return '—'
  const d = Math.floor(seconds / 86400)
  const h = Math.floor((seconds % 86400) / 3600)
  const m = Math.floor((seconds % 3600) / 60)
  if (d > 0) return `${d} 天 ${h} 小时`
  if (h > 0) return `${h} 小时 ${m} 分`
  return `${m} 分钟`
}

function percent(ratio: number): number {
  return ratio < 0 ? 0 : Math.round(ratio * 1000) / 10
}

function percentText(ratio: number): string {
  return ratio < 0 ? '—' : `${percent(ratio)}%`
}

function ratioOf(used: number, total: number): number {
  return total > 0 ? used / total : -1
}

/** el-progress 的状态：80% 起标黄、90% 起标红 */
function level(ratio: number): '' | 'warning' | 'exception' {
  if (ratio >= 0.9) return 'exception'
  if (ratio >= 0.8) return 'warning'
  return ''
}

function load3(s: { load1: number; load5: number; load15: number }): string {
  return s.load1 < 0 ? '不支持' : `${s.load1} / ${s.load5} / ${s.load15}`
}

function time(value: string | null): string {
  return value ? value.replace('T', ' ').slice(0, 19) : '—'
}

const statusText: Record<MonitorDependency['status'], string> = { up: '正常', warn: '注意', down: '不可用' }

const server = computed(() => data.value?.server ?? null)
const proc = computed(() => data.value?.process ?? null)
const memoryRatio = computed(() => (server.value ? ratioOf(server.value.memoryUsed, server.value.memoryTotal) : -1))
const swapRatio = computed(() => (server.value ? ratioOf(server.value.swapUsed, server.value.swapTotal) : -1))
const heapRatio = computed(() => (proc.value ? ratioOf(proc.value.heapUsed, proc.value.heapMax) : -1))
const poolRatio = computed(() => {
  const p = data.value?.pool
  return p ? ratioOf(p.active, p.max) : -1
})
</script>

<template>
  <PageHeader title="服务监控" description="服务器资源与各项服务的运行状况，便于及时发现异常。">
    <div class="monitor__tools">
      <span v-if="data" class="muted monitor__time">采样于 {{ time(data.sampledAt).slice(11) }}</span>
      <el-switch v-model="autoRefresh" active-text="每 10 秒刷新" />
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>
  </PageHeader>

  <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" class="monitor__alert" />
  <el-alert v-if="data?.serverError" :title="data.serverError" type="warning" show-icon :closable="false"
    class="monitor__alert" />

  <div v-if="data" class="monitor__grid">
    <!-- 服务器 -->
    <section v-if="server" class="panel monitor__card" aria-labelledby="monitor-server">
      <h2 id="monitor-server" class="monitor__heading">服务器</h2>
      <div class="monitor__meter">
        <div class="monitor__meter-label"><span>CPU</span><span>{{ percentText(server.cpuUsage) }}</span></div>
        <el-progress :percentage="percent(server.cpuUsage)" :status="level(server.cpuUsage)" :show-text="false" :stroke-width="8" />
      </div>
      <div class="monitor__meter">
        <div class="monitor__meter-label">
          <span>内存</span><span>{{ bytes(server.memoryUsed) }} / {{ bytes(server.memoryTotal) }}</span>
        </div>
        <el-progress :percentage="percent(memoryRatio)" :status="level(memoryRatio)" :show-text="false" :stroke-width="8" />
      </div>
      <div v-if="server.swapTotal > 0" class="monitor__meter">
        <div class="monitor__meter-label">
          <span>交换分区</span><span>{{ bytes(server.swapUsed) }} / {{ bytes(server.swapTotal) }}</span>
        </div>
        <el-progress :percentage="percent(swapRatio)" :status="level(swapRatio)" :show-text="false" :stroke-width="8" />
      </div>
      <dl class="monitor__list">
        <dt>系统</dt><dd>{{ server.os }}</dd>
        <dt>CPU</dt><dd>{{ server.cpuModel }}（{{ server.logicalCores }} 线程）</dd>
        <dt>平均负载</dt><dd>{{ load3(server) }}<span class="muted">（1 / 5 / 15 分钟）</span></dd>
        <dt>已运行</dt><dd>{{ duration(server.uptime) }}</dd>
      </dl>
    </section>

    <!-- 后端进程 -->
    <section v-if="proc" class="panel monitor__card" aria-labelledby="monitor-process">
      <h2 id="monitor-process" class="monitor__heading">后端进程</h2>
      <div class="monitor__meter">
        <div class="monitor__meter-label">
          <span>堆内存</span><span>{{ bytes(proc.heapUsed) }} / {{ bytes(proc.heapMax) }}</span>
        </div>
        <el-progress :percentage="percent(heapRatio)" :status="level(heapRatio)" :show-text="false" :stroke-width="8" />
      </div>
      <dl class="monitor__list">
        <dt>版本</dt>
        <dd>{{ proc.version ?? '本地运行' }}<span v-if="proc.jarName" class="muted">（{{ proc.jarName }}）</span></dd>
        <dt>发布于</dt><dd>{{ time(proc.deployedAt) }}</dd>
        <dt>启动于</dt><dd>{{ time(proc.startedAt) }}<span class="muted">（已运行 {{ duration(proc.uptime) }}）</span></dd>
        <dt>环境</dt><dd>{{ proc.profiles.join(', ') || 'default' }} · Java {{ proc.javaVersion }} · PID {{ proc.pid }}</dd>
        <dt>进程 CPU</dt><dd>{{ percentText(proc.cpuUsage) }}</dd>
        <dt>物理内存</dt><dd>{{ bytes(proc.residentMemory) }}<span class="muted">（堆外 {{ bytes(proc.nonHeapUsed) }}）</span></dd>
        <dt>线程</dt><dd>{{ proc.threads }}<span class="muted">（峰值 {{ proc.peakThreads }}）</span></dd>
        <dt>垃圾回收</dt><dd>{{ proc.gcCount }} 次，共 {{ (proc.gcTimeMs / 1000).toFixed(1) }} 秒</dd>
      </dl>
    </section>

    <!-- 依赖服务 -->
    <section class="panel monitor__card" aria-labelledby="monitor-deps">
      <h2 id="monitor-deps" class="monitor__heading">依赖服务</h2>
      <ul class="monitor__deps">
        <li v-for="d in data.dependencies" :key="d.name">
          <div class="monitor__dep-head">
            <span class="monitor__dep-name">{{ d.name }}</span>
            <span class="monitor__badge" :class="`is-${d.status}`">{{ statusText[d.status] }}</span>
            <span v-if="d.latencyMs != null" class="muted">{{ d.latencyMs }} ms</span>
          </div>
          <p class="monitor__dep-detail">{{ d.detail }}</p>
        </li>
      </ul>
      <div v-if="data.pool" class="monitor__meter">
        <div class="monitor__meter-label">
          <span>数据库连接池</span><span>使用中 {{ data.pool.active }} / 上限 {{ data.pool.max }}</span>
        </div>
        <el-progress :percentage="percent(poolRatio)" :status="level(poolRatio)" :show-text="false" :stroke-width="8" />
        <p class="monitor__dep-detail">
          空闲 {{ data.pool.idle }}，排队等待 {{ data.pool.waiting }}<template v-if="data.pool.waiting > 0">（连接不够用）</template>
        </p>
      </div>
    </section>
  </div>

  <section v-if="data && data.disks.length" class="panel monitor__disks" aria-labelledby="monitor-disks">
    <h2 id="monitor-disks" class="monitor__heading">磁盘</h2>
    <el-table :data="data.disks" row-key="mount">
      <el-table-column label="挂载点" prop="mount" min-width="120" />
      <el-table-column label="类型" prop="type" width="90" />
      <el-table-column label="已用 / 总量" min-width="150">
        <template #default="{ row }">{{ bytes(row.used) }} / {{ bytes(row.total) }}</template>
      </el-table-column>
      <el-table-column label="可用" width="110">
        <template #default="{ row }">{{ bytes(row.available) }}</template>
      </el-table-column>
      <el-table-column label="使用率" min-width="180">
        <template #default="{ row }">
          <el-progress :percentage="percent(row.usage)" :status="level(row.usage)" :stroke-width="8" />
        </template>
      </el-table-column>
    </el-table>
  </section>

  <p v-if="!data && loading" class="muted">加载中…</p>
</template>

<style scoped>
.monitor__tools {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--space-3);
}

.monitor__time {
  font-family: var(--font-num);
  font-size: var(--fs-sm);
}

.monitor__alert {
  margin-bottom: var(--space-4);
}

.monitor__grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(300px, 1fr));
  gap: var(--space-4);
  margin-bottom: var(--space-4);
}

.monitor__card {
  padding: var(--space-4) var(--space-5);
}

.monitor__heading {
  margin: 0 0 var(--space-3);
  font-size: var(--fs-md);
  font-weight: 600;
  color: var(--text-strong);
}

.monitor__disks .monitor__heading {
  padding: var(--space-4) var(--space-5) 0;
}

.monitor__meter {
  margin-bottom: var(--space-3);
}

.monitor__meter-label {
  display: flex;
  justify-content: space-between;
  gap: var(--space-2);
  margin-bottom: var(--space-1);
  font-size: var(--fs-sm);
  color: var(--text-secondary);
  font-variant-numeric: tabular-nums;
}

.monitor__list {
  display: grid;
  grid-template-columns: max-content 1fr;
  gap: var(--space-2) var(--space-4);
  margin: var(--space-4) 0 0;
  font-size: var(--fs-sm);
}

.monitor__list dt {
  color: var(--text-muted);
}

.monitor__list dd {
  margin: 0;
  min-width: 0;
  overflow-wrap: anywhere;
  color: var(--text);
  font-variant-numeric: tabular-nums;
}

.monitor__deps {
  margin: 0 0 var(--space-4);
  padding: 0;
  list-style: none;
}

.monitor__deps li + li {
  margin-top: var(--space-3);
  padding-top: var(--space-3);
  border-top: 1px solid var(--border-hairline);
}

.monitor__dep-head {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  font-size: var(--fs-sm);
}

.monitor__dep-name {
  font-weight: 600;
  color: var(--text);
}

.monitor__dep-detail {
  margin: var(--space-1) 0 0;
  font-size: var(--fs-xs);
  color: var(--text-muted);
  overflow-wrap: anywhere;
}

/* 状态徽章，配色与 StatusTag 一致 */
.monitor__badge {
  padding: 0 var(--space-2);
  border-radius: var(--radius-pill);
  font-size: var(--fs-xs);
  line-height: 1.6;
}

.monitor__badge.is-up {
  color: var(--ok-text);
  background: var(--ok-bg);
}

.monitor__badge.is-warn {
  color: var(--warn-text);
  background: var(--warn-bg);
}

.monitor__badge.is-down {
  color: var(--accent);
  background: var(--accent-soft);
}

@media (max-width: 680px) {
  .monitor__card {
    padding: var(--space-4);
  }

  .monitor__grid {
    grid-template-columns: 1fr;
  }
}
</style>
