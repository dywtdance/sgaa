<script setup lang="ts">
// 会员审核（菜单 MemberList）：列表、详情（含每次提交的资料快照与审核记录）、通过、驳回、停用与恢复、重置密码。
// 驳回必须填原因，原因会通过站内通知发给申请人。重置密码的临时密码同时以站内信发给会员（docs/spec/PHASE1_REQUIREMENTS.md 3.4）。
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { errorMessage } from '@/api/http'
import {
  memberActionLabels,
  memberApi,
  memberStatusLabels,
  type MemberContact,
  type MemberDetail,
  type MemberItem,
  type MemberStatus,
} from '@/api/members'
import type { TempPassword } from '@/api/system'
import TempPasswordDialog from '@/components/TempPasswordDialog.vue'
import { useAuthStore } from '@/stores/auth'
import { formatTime, label } from '@/utils/labels'

const auth = useAuthStore()
const route = useRoute()

const initialStatus = typeof route.query.status === 'string' ? route.query.status : ''
const query = reactive({ keyword: '', status: initialStatus, gradYear: null as number | null | undefined, page: 1, size: 20 })
const rows = ref<MemberItem[]>([])
const total = ref(0)
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const result = await memberApi.page({ ...query, keyword: query.keyword.trim(), gradYear: query.gradYear ?? undefined })
    rows.value = result.records
    total.value = result.total
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  void load()
}

// 已经在本页时点通知里的“待审核”链接：组件不会重建，按新的筛选条件重新查询
watch(
  () => route.query.status,
  (status) => {
    query.status = typeof status === 'string' ? status : ''
    search()
  },
)

// ---------------------------------------------------------------- 详情

const detail = ref<MemberDetail | null>(null)
const drawerOpen = ref(false)
const acting = ref(false)
const contact = ref<MemberContact | null>(null)
const contactLoading = ref(false)
const canViewContact = computed(() => auth.can('member:view') && auth.can('member:view-contact'))

watch([drawerOpen, detail, canViewContact], () => {
  contact.value = null
})

async function toggleContact() {
  const current = detail.value
  if (!current || !canViewContact.value || contactLoading.value) return
  if (contact.value) {
    contact.value = null
    return
  }
  contactLoading.value = true
  try {
    const result = await memberApi.contact(current.id)
    // 切换、刷新或关闭抽屉后，丢弃上一次查看的迟到响应。
    if (drawerOpen.value && detail.value === current && canViewContact.value) contact.value = result
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    contactLoading.value = false
  }
}

async function openDetail(row: MemberItem) {
  try {
    detail.value = await memberApi.detail(row.id)
    drawerOpen.value = true
  } catch (e) {
    ElMessage.error(errorMessage(e))
  }
}

async function refreshDetail() {
  if (detail.value) detail.value = await memberApi.detail(detail.value.id)
  await load()
}

const can = computed(() => ({
  audit: auth.can('member:audit') && detail.value?.status === 'pending',
  disable: auth.can('member:disable') && detail.value !== null && detail.value.status !== 'disabled',
  restore: auth.can('member:disable') && detail.value?.status === 'disabled',
  resetPassword: auth.can('member:reset-password') && detail.value !== null,
}))

const tempPassword = ref<TempPassword | null>(null)
const TEMP_NOTE = '临时密码已通过站内信发给对方，登录后可以看到。对方忘了密码、登录不了时，请当面或电话把临时密码告诉本人。'

async function run(action: () => Promise<void>, success: string) {
  acting.value = true
  try {
    await action()
    ElMessage.success(success)
    await refreshDetail()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    acting.value = false
  }
}

async function approve() {
  const d = detail.value
  if (!d) return
  try {
    await ElMessageBox.confirm(`确认「${d.realName}」（${d.gradYear} 届 · ${d.major}）为本会校友？`, '通过认证', {
      confirmButtonText: '通过',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  await run(() => memberApi.approve(d.id), '已通过，已通知申请人')
}

async function reject() {
  const d = detail.value
  if (!d) return
  let reason: string
  try {
    const result = await ElMessageBox.prompt('原因会通过站内通知发给申请人，对方可修改后重新提交。', '驳回申请', {
      confirmButtonText: '驳回',
      cancelButtonText: '取消',
      inputType: 'textarea',
      inputPlaceholder: '如：毕业年份与学号不符，请核对',
      inputValidator: (v: string) => (v && v.trim() ? (v.trim().length <= 255 ? true : '最多 255 个字') : '请填写驳回原因'),
    })
    reason = result.value.trim()
  } catch {
    return
  }
  await run(() => memberApi.reject(d.id, reason), '已驳回，已通知申请人')
}

async function disable() {
  const d = detail.value
  if (!d) return
  let reason: string
  try {
    const result = await ElMessageBox.prompt('停用后对方的互动权限与游客相同，并会退出登录。可以填写原因（选填）。', `停用「${d.realName}」`, {
      confirmButtonText: '停用',
      cancelButtonText: '取消',
      inputType: 'textarea',
      inputValidator: (v: string) => (!v || v.trim().length <= 255 ? true : '最多 255 个字'),
    })
    reason = (result.value ?? '').trim()
  } catch {
    return
  }
  await run(() => memberApi.disable(d.id, reason || null), '已停用')
}

async function restore() {
  const d = detail.value
  if (!d) return
  await run(() => memberApi.restore(d.id), '已恢复')
}

async function resetPassword() {
  const d = detail.value
  if (!d) return
  try {
    await ElMessageBox.confirm(
      `将为「${d.realName}」生成临时密码（72 小时内有效）。原密码立即失效，已登录的设备会退出；对方用临时密码登录后需要先设置新密码。`,
      '重置密码',
      { type: 'warning', confirmButtonText: '重置', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  acting.value = true
  try {
    tempPassword.value = await memberApi.resetPassword(d.id)
    await refreshDetail()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    acting.value = false
  }
}

function snapshotLines(snapshot: string | null): string[] {
  if (!snapshot) return []
  try {
    const s = JSON.parse(snapshot) as Record<string, string | number | null>
    const names: Record<string, string> = {
      gradYear: '毕业年份',
      major: '院系专业',
    }
    return Object.entries(names)
      .filter(([key]) => s[key] !== null && s[key] !== undefined && s[key] !== '')
      .map(([key, name]) => `${name}：${s[key]}`)
  } catch {
    return []
  }
}

const statusClass = (s: MemberStatus) => `member-status member-status--${s}`

onMounted(load)
</script>

<template>
  <div class="page-head">
    <h1 class="page-title">会员审核</h1>
  </div>

  <form class="filter-bar" @submit.prevent="search">
    <el-input v-model="query.keyword" :placeholder="canViewContact ? '姓名、登录名、手机号、邮箱或学号' : '姓名、登录名或昵称'" clearable style="width: 260px" @clear="search" />
    <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="search">
      <el-option v-for="(text, code) in memberStatusLabels" :key="code" :label="text" :value="code" />
    </el-select>
    <el-input-number v-model="query.gradYear" placeholder="毕业年份" :min="1950" :max="2100" :controls="false" style="width: 120px" />
    <el-button native-type="submit">查询</el-button>
  </form>

  <div class="panel">
    <el-table v-loading="loading" :data="rows" row-key="id" empty-text="没有符合条件的会员" @row-click="openDetail">
      <el-table-column label="姓名" min-width="100">
        <template #default="{ row }">
          {{ row.realName }}
          <div class="muted">{{ row.username }}</div>
        </template>
      </el-table-column>
      <el-table-column label="届别 · 专业" min-width="180">
        <template #default="{ row }">{{ row.gradYear }} 届 · {{ row.major }}</template>
      </el-table-column>
      <el-table-column label="联系方式" min-width="170">
        <template #default="{ row }">
          <div v-if="row.phone">{{ row.phone }}</div>
          <div v-if="row.email" class="muted">{{ row.email }}</div>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <span :class="statusClass(row.status)">{{ memberStatusLabels[row.status as MemberStatus] }}</span>
        </template>
      </el-table-column>
      <el-table-column label="提交时间" width="150">
        <template #default="{ row }">{{ formatTime(row.submittedAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="90">
        <template #default="{ row }">
          <el-button link type="primary" @click.stop="openDetail(row)">{{ row.status === 'pending' && auth.can('member:audit') ? '审核' : '查看' }}</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.size"
        :total="total"
        :page-sizes="[20, 50, 100]"
        layout="total, sizes, prev, pager, next"
        background
        @current-change="load"
        @size-change="search"
      />
    </div>
  </div>

  <el-drawer v-model="drawerOpen" :title="detail ? `${detail.realName} · ${detail.gradYear} 届` : ''" size="min(560px, 100vw)">
    <template v-if="detail">
      <div class="detail-status">
        <span :class="statusClass(detail.status)">{{ memberStatusLabels[detail.status] }}</span>
        <span v-if="detail.status === 'rejected' && detail.rejectReason" class="muted">原因：{{ detail.rejectReason }}</span>
      </div>

      <div v-if="canViewContact" class="contact-access">
        <el-button plain :loading="contactLoading" @click="toggleContact">
          {{ contact ? '隐藏联系方式与学号' : '查看完整联系方式与学号' }}
        </el-button>
        <span class="muted">每次查看都会记录在操作日志中</span>
      </div>

      <el-descriptions :column="1" border class="detail-block" label-width="96px">
        <el-descriptions-item label="姓名">{{ detail.realName }}</el-descriptions-item>
        <el-descriptions-item label="显示名">{{ detail.nickname }}</el-descriptions-item>
        <el-descriptions-item label="登录名">{{ detail.username }}</el-descriptions-item>
        <el-descriptions-item label="毕业年份">{{ detail.gradYear }}</el-descriptions-item>
        <el-descriptions-item label="院系专业">{{ detail.major }}</el-descriptions-item>
        <el-descriptions-item label="学号">{{ (contact ?? detail).studentNo || '—' }}</el-descriptions-item>
        <el-descriptions-item label="手机号">{{ (contact ?? detail).phone || '—' }}</el-descriptions-item>
        <el-descriptions-item label="邮箱">
          {{ (contact ?? detail).email || '—' }}<span v-if="detail.email" class="muted email-status">{{ detail.emailVerified ? '（已验证）' : '（未验证）' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="推荐人">{{ detail.recommender || '—' }}</el-descriptions-item>
        <el-descriptions-item label="备注">{{ detail.applyNote || '—' }}</el-descriptions-item>
        <el-descriptions-item label="微信">
          <template v-if="detail.wechat">已绑定（{{ formatTime(detail.wechat.boundAt) }}）{{ detail.wechat.subscribed ? '· 已关注服务号' : '· 未关注服务号' }}</template>
          <template v-else>未绑定</template>
        </el-descriptions-item>
        <el-descriptions-item label="最近登录">{{ formatTime(detail.lastLoginTime) || '—' }}</el-descriptions-item>
      </el-descriptions>

      <div class="detail-actions">
        <el-button v-if="can.audit" type="primary" :loading="acting" @click="approve">通过</el-button>
        <el-button v-if="can.audit" :loading="acting" @click="reject">驳回</el-button>
        <el-button v-if="can.disable" type="danger" plain :loading="acting" @click="disable">停用</el-button>
        <el-button v-if="can.restore" :loading="acting" @click="restore">恢复</el-button>
        <el-button v-if="can.resetPassword" :loading="acting" @click="resetPassword">重置密码</el-button>
      </div>

      <h3 class="detail-title">审核记录</h3>
      <el-timeline class="detail-block">
        <el-timeline-item v-for="log in detail.logs" :key="log.id" :timestamp="formatTime(log.createTime)" placement="top">
          <div class="log-head">
            {{ label(memberActionLabels, log.action) }}
            <span class="muted">· {{ log.operator ?? '申请人' }}</span>
          </div>
          <div v-if="log.reason" class="muted">原因：{{ log.reason }}</div>
          <ul v-if="log.snapshot" class="log-snapshot">
            <li v-for="line in snapshotLines(log.snapshot)" :key="line">{{ line }}</li>
          </ul>
        </el-timeline-item>
      </el-timeline>
    </template>
  </el-drawer>

  <TempPasswordDialog :value="tempPassword" title="密码已重置" :note="TEMP_NOTE" @close="tempPassword = null" />
</template>

<style scoped>
.member-status {
  display: inline-block;
  padding: 2px var(--space-2);
  border-radius: var(--radius-pill);
  font-size: var(--fs-xs);
  line-height: 1.5;
  white-space: nowrap;
}

.member-status--pending {
  color: var(--warn-text);
  background: var(--warn-bg);
}

.member-status--approved {
  color: var(--ok-text);
  background: var(--ok-bg);
}

.member-status--rejected {
  color: var(--accent);
  background: var(--accent-soft);
}

.member-status--disabled {
  color: var(--off-text);
  background: var(--off-bg);
}

.detail-status {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  flex-wrap: wrap;
  margin-bottom: var(--space-4);
}

.contact-access {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--space-2) var(--space-3);
  margin-bottom: var(--space-3);
  font-size: var(--fs-xs);
}

.contact-access .el-button {
  min-height: 44px;
}

.email-status {
  white-space: nowrap;
}

.detail-block :deep(.el-descriptions__content) {
  overflow-wrap: anywhere;
}

.detail-block {
  margin-bottom: var(--space-5);
}

.detail-actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  margin-bottom: var(--space-6);
}

.detail-actions .el-button + .el-button {
  margin-left: 0;
}

.detail-title {
  margin: 0 0 var(--space-3);
  font-size: var(--fs-base);
  color: var(--text-strong);
}

.log-head {
  font-weight: 600;
}

.log-snapshot {
  margin: var(--space-2) 0 0;
  padding-left: var(--space-4);
  color: var(--text-secondary);
  font-size: var(--fs-xs);
}
</style>
