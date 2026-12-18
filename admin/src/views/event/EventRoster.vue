<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { eventsApi, type EventItem, type Registration } from '@/api/events'
import { errorMessage } from '@/api/http'
import EmptyState from '@/components/EmptyState.vue'
import { useAuthStore } from '@/stores/auth'
import { formatTime } from '@/utils/labels'

const props = defineProps<{ event: EventItem; exporting: boolean }>()
const emit = defineEmits<{ close: []; export: [] }>()
const auth = useAuthStore()
const rows = ref<Registration[]>([])
const busy = ref(false)
const acting = ref<number>()
const error = ref('')
const total = computed(() => rows.value.reduce((sum, r) => sum + r.attendees, 0))
const present = computed(() => rows.value.reduce((sum, r) => sum + (r.checkedIn ? r.attendees : 0), 0))

async function load() {
  busy.value = true
  error.value = ''
  try {
    rows.value = await eventsApi.roster(props.event.id)
  } catch (e) {
    error.value = errorMessage(e)
    rows.value = []
  } finally {
    busy.value = false
  }
}

async function toggle(row: Registration) {
  if (acting.value || !auth.can('event:registration')) return
  acting.value = row.id
  try {
    await eventsApi.checkIn(props.event.id, row.id, !row.checkedIn)
    ElMessage.success(row.checkedIn ? '已撤销签到' : '签到成功')
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    await load()
    acting.value = undefined
  }
}

onMounted(load)
</script>

<template>
  <el-drawer :model-value="true" title="报名名单与签到" size="min(860px, 100%)" @closed="emit('close')">
    <h3 class="roster-title">{{ event.title }}</h3>
    <div class="roster-head">
      <p class="roster-stat" role="status">已签到 <strong class="num">{{ present }}</strong> / 共 <span class="num">{{ total }}</span> 人</p>
      <div class="row-actions">
        <el-button :disabled="busy" @click="load">刷新</el-button>
        <el-button v-if="auth.can('event:export')" type="primary" :loading="exporting" @click="emit('export')">
          导出名单（CSV）
        </el-button>
      </div>
    </div>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <div v-else v-loading="busy" class="entries">
      <EmptyState v-if="!rows.length && !busy" description="还没有人报名" compact />
      <section v-for="row in rows" :key="row.id">
        <div>
          <strong>{{ row.name }} · {{ row.attendees }} 人</strong>
          <div>{{ row.phone }}</div>
        </div>
        <div class="note">
          <span class="muted">{{ formatTime(row.createTime) }} 报名</span>
          <div>{{ row.remark || '无备注' }}</div>
        </div>
        <div>
          <el-switch :model-value="row.checkedIn" :aria-label="row.name + '的签到状态'"
            :active-text="row.checkedIn ? '已签到' : '未签到'" :loading="acting === row.id"
            :disabled="busy || !!acting || !auth.can('event:registration')" @change="toggle(row)" />
          <div v-if="row.checkedInAt" class="muted">{{ formatTime(row.checkedInAt) }}</div>
        </div>
      </section>
    </div>
  </el-drawer>
</template>

<style scoped>
.roster-title { margin: 0 0 12px; color: var(--ink); font-family: var(--serif); font-size: var(--fs-md); overflow-wrap: anywhere; }
.roster-head { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 12px;
  margin-bottom: 12px; padding: 12px 14px; border: 1px solid var(--line); border-radius: var(--r-md); background: var(--paper-2); }
.roster-stat { margin: 0; color: var(--ink2); }
.roster-stat strong { color: var(--accent); font-size: var(--fs-md); }
.entries { min-height: 96px; }
section { display: grid; grid-template-columns: 1fr 2fr 150px; align-items: center; gap: 12px;
  padding-block: 14px; line-height: 1.7; border-top: 1px solid var(--line-soft); overflow-wrap: anywhere; }
section strong { color: var(--ink); }
.note { white-space: pre-wrap; }
.el-switch { min-height: 44px; }
@media (max-width: 680px) {
  section { grid-template-columns: minmax(0, 1fr) auto; }
  .note { grid-row: 2; grid-column: 1 / -1; }
  .el-button { min-height: 44px; }
}
</style>
