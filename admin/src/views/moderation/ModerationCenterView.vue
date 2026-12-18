<script setup lang="ts">
// 留言与评论管理（菜单 ModerationCenter）：
// 权限：查看 comment:view；复核/下架/恢复 comment:moderate；敏感词维护 sensitive-word:manage。
// 下架后内容从所有非管理员前台接口彻底不可见并通知作者，恢复后重新可见；全部写操作写入操作日志。
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { errorMessage } from '@/api/http'
import {
  HIDE_REASON_MAX,
  REVIEW_LABELS,
  SENSITIVE_WORD_MAX,
  SOURCE_LABELS,
  STATUS_LABELS,
  moderationApi,
  type ModerationItem,
  type ModerationSource,
  type ModerationStatus,
  type ReviewStatus,
  type SensitiveWordItem,
} from '@/api/moderation'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusTag from '@/components/StatusTag.vue'
import { useMediaQuery } from '@/composables/useMediaQuery'
import { useAuthStore } from '@/stores/auth'
import { formatTime } from '@/utils/labels'

const auth = useAuthStore()
const route = useRoute()
const canViewQueue = computed(() => auth.can('comment:view'))
const canModerate = computed(() => auth.can('comment:moderate'))
const canViewWords = computed(() => auth.can('comment:view') || auth.can('sensitive-word:manage'))
const canManageWords = computed(() => auth.can('sensitive-word:manage'))
const narrow = useMediaQuery('(max-width: 680px)')
const compact = useMediaQuery('(max-width: 960px)')

const activeTab = ref<'queue' | 'words'>(canViewQueue.value ? 'queue' : 'words')

// ---- 复核队列
const query = reactive({
  source: '' as '' | ModerationSource,
  status: '' as '' | ModerationStatus,
  // 工作台的「待复核」入口带 ?review=pending 进来，直接只看待复核
  reviewStatus: (route.query.review === 'pending' ? 'pending' : '') as '' | ReviewStatus,
  keyword: '',
  page: 1,
  size: 20,
})
const rows = ref<ModerationItem[]>([])
const total = ref(0)
const pendingCount = ref(0)
const loadingQueue = ref(false)
const actingKey = ref<string | null>(null)

const queueEmptyText = computed(() =>
  query.reviewStatus === 'pending' ? '暂无待复核内容' : '暂无留言与评论',
)

function itemKey(row: ModerationItem): string {
  return `${row.itemType}:${row.id}`
}

async function loadQueue() {
  if (!canViewQueue.value) return
  loadingQueue.value = true
  try {
    const res = await moderationApi.items({
      source: query.source || undefined,
      status: query.status || undefined,
      reviewStatus: query.reviewStatus || undefined,
      keyword: query.keyword.trim() || undefined,
      page: query.page,
      size: query.size,
    })
    rows.value = res.records
    total.value = res.total
    pendingCount.value = res.pendingCount
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    loadingQueue.value = false
  }
}

function searchQueue() {
  query.page = 1
  void loadQueue()
}

function resetQueueFilter() {
  query.source = ''
  query.status = ''
  query.reviewStatus = ''
  query.keyword = ''
  searchQueue()
}

function quickFilterPending() {
  query.reviewStatus = query.reviewStatus === 'pending' ? '' : 'pending'
  searchQueue()
}

async function reviewItem(row: ModerationItem) {
  if (!canModerate.value || actingKey.value) return
  actingKey.value = itemKey(row)
  try {
    await moderationApi.review(row.itemType, row.id)
    ElMessage.success('已标记为复核通过')
    await loadQueue()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    actingKey.value = null
  }
}

// ---- 下架原因弹窗
const hideDialogOpen = ref(false)
const hideTarget = ref<ModerationItem | null>(null)
const hideReason = ref('')
const hiding = ref(false)

function openHideDialog(row: ModerationItem) {
  if (!canModerate.value) return
  hideTarget.value = row
  hideReason.value = ''
  hideDialogOpen.value = true
}

async function confirmHide() {
  if (!hideTarget.value || hiding.value) return
  hiding.value = true
  try {
    await moderationApi.hide(hideTarget.value.itemType, hideTarget.value.id, hideReason.value.trim() || undefined)
    ElMessage.success('内容已下架，并已向作者发送通知')
    hideDialogOpen.value = false
    hideTarget.value = null
    await loadQueue()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    hiding.value = false
  }
}

async function restoreItem(row: ModerationItem) {
  if (!canModerate.value || actingKey.value) return
  const ok = await ElMessageBox.confirm(
    '恢复上架后，该内容将在前台重新公开展示，并向作者发送恢复通知。',
    '恢复上架',
    { type: 'info', confirmButtonText: '恢复上架', cancelButtonText: '取消' },
  ).catch(() => false)
  if (!ok) return
  actingKey.value = itemKey(row)
  try {
    await moderationApi.restore(row.itemType, row.id)
    ElMessage.success('内容已恢复上架')
    await loadQueue()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    actingKey.value = null
  }
}

function targetHint(row: ModerationItem): string {
  if (row.source === 'guestbook_post') {
    return row.categoryName ? `主题：${row.categoryName}` : '主题：未分类'
  }
  if (row.source === 'article_comment') {
    const title = row.targetTitle ? `《${row.targetTitle}》` : `文章 #${row.targetId ?? ''}`
    return row.targetStatus === 'unpublished' ? `${title}（文章已下架）` : title
  }
  const excerpt = row.targetTitle ? `「${row.targetTitle}」` : `留言 #${row.targetId ?? ''}`
  return row.targetStatus === 'hidden' ? `回复留言 ${excerpt}（原留言已下架）` : `回复留言 ${excerpt}`
}

// ---- 敏感词表
const words = ref<SensitiveWordItem[]>([])
const wordKeyword = ref('')
const loadingWords = ref(false)
const newWord = ref('')
const creatingWord = ref(false)
const editWordDialogOpen = ref(false)
const editingWord = ref<SensitiveWordItem | null>(null)
const editWordText = ref('')
const savingWord = ref(false)

async function loadWords() {
  if (!canViewWords.value) return
  loadingWords.value = true
  try {
    words.value = await moderationApi.sensitiveWords(wordKeyword.value.trim() || undefined)
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    loadingWords.value = false
  }
}

async function addWord() {
  if (!canManageWords.value || creatingWord.value) return
  const text = newWord.value.trim()
  if (!text) {
    ElMessage.warning('请输入敏感词')
    return
  }
  creatingWord.value = true
  try {
    await moderationApi.createSensitiveWord(text)
    newWord.value = ''
    ElMessage.success('敏感词已添加')
    await loadWords()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    creatingWord.value = false
  }
}

function openEditWord(row: SensitiveWordItem) {
  if (!canManageWords.value) return
  editingWord.value = row
  editWordText.value = row.word
  editWordDialogOpen.value = true
}

async function saveEditWord() {
  if (!editingWord.value || savingWord.value) return
  const text = editWordText.value.trim()
  if (!text) {
    ElMessage.warning('请输入敏感词')
    return
  }
  savingWord.value = true
  try {
    await moderationApi.updateSensitiveWord(editingWord.value.id, text)
    ElMessage.success('敏感词已更新')
    editWordDialogOpen.value = false
    editingWord.value = null
    await loadWords()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    savingWord.value = false
  }
}

async function removeWord(row: SensitiveWordItem) {
  if (!canManageWords.value) return
  const ok = await ElMessageBox.confirm(`删除敏感词「${row.word}」后，该词将不再拦截新发布内容。`, '删除敏感词', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消',
  }).catch(() => false)
  if (!ok) return
  try {
    await moderationApi.deleteSensitiveWord(row.id)
    ElMessage.success('敏感词已删除')
    await loadWords()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  }
}

onMounted(() => {
  if (canViewQueue.value) void loadQueue()
  if (canViewWords.value) void loadWords()
})
</script>

<template>
  <PageHeader title="留言与评论管理" description="复核校友发布的留言与评论，必要时下架；维护发言敏感词。">
    <div class="mod-tabs" role="tablist" aria-label="治理视图切换">
      <button
        v-if="canViewQueue"
        type="button"
        role="tab"
        class="mod-tab"
        :class="{ 'mod-tab--active': activeTab === 'queue' }"
        :aria-selected="activeTab === 'queue'"
        @click="activeTab = 'queue'"
      >
        留言与评论复核
        <span v-if="pendingCount > 0" class="mod-badge" :aria-label="`${pendingCount} 条待复核`">
          {{ pendingCount }}
        </span>
      </button>
      <button
        v-if="canViewWords"
        type="button"
        role="tab"
        class="mod-tab"
        :class="{ 'mod-tab--active': activeTab === 'words' }"
        :aria-selected="activeTab === 'words'"
        @click="activeTab = 'words'"
      >
        敏感词管理
        <span class="mod-count">{{ words.length }}</span>
      </button>
    </div>
  </PageHeader>

  <!-- 复核队列 -->
  <template v-if="activeTab === 'queue' && canViewQueue">
    <p class="muted mod-hint">
      认证校友发言采用「先发后审」：未命中敏感词的内容立即公开并进入待复核队列；下架后从前台彻底隐藏并通知作者，可随时恢复。
    </p>

    <form class="filter-bar mod-filter" @submit.prevent="searchQueue">
      <el-select v-model="query.source" placeholder="全部来源" clearable style="width: 150px" @change="searchQueue">
        <el-option v-for="(labelText, value) in SOURCE_LABELS" :key="value" :label="labelText" :value="value" />
      </el-select>
      <el-select
        v-model="query.reviewStatus"
        placeholder="全部复核状态"
        clearable
        style="width: 140px"
        @change="searchQueue"
      >
        <el-option v-for="(labelText, value) in REVIEW_LABELS" :key="value" :label="labelText" :value="value" />
      </el-select>
      <el-select v-model="query.status" placeholder="全部公开状态" clearable style="width: 140px" @change="searchQueue">
        <el-option v-for="(labelText, value) in STATUS_LABELS" :key="value" :label="labelText" :value="value" />
      </el-select>
      <el-input v-model="query.keyword" placeholder="搜索留言或评论正文" clearable style="width: 220px" @clear="searchQueue" />
      <div class="mod-filter__btns">
        <el-button native-type="submit" type="primary" plain>查询</el-button>
        <el-button :type="query.reviewStatus === 'pending' ? 'warning' : 'default'" plain @click="quickFilterPending">
          只看待复核（{{ pendingCount }}）
        </el-button>
        <el-button @click="resetQueueFilter">重置</el-button>
      </div>
    </form>

    <div v-loading="loadingQueue" class="panel">
      <el-table v-if="!compact" :data="rows" :row-key="itemKey">
        <template #empty><EmptyState :description="queueEmptyText" compact /></template>
        <el-table-column label="内容与来源" min-width="320">
          <template #default="{ row }">
            <div class="mod-content-cell">
              <div class="mod-source-row">
                <span class="mod-source">{{ SOURCE_LABELS[row.source as ModerationSource] }}</span>
                <span class="muted">{{ targetHint(row) }}</span>
              </div>
              <p class="mod-body">{{ row.content }}</p>
              <p v-if="row.status === 'hidden' && row.hideReason" class="mod-reason">
                下架原因：{{ row.hideReason }}
              </p>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="作者" width="160">
          <template #default="{ row }">
            <div class="mod-author">
              <strong>{{ row.authorRealName }}</strong>
              <span class="muted">{{ row.authorDisplayName }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="145">
          <template #default="{ row }">
            <div class="mod-pills">
              <StatusTag :status="row.status" :label="STATUS_LABELS[row.status as ModerationStatus]" />
              <StatusTag :status="row.reviewStatus" :label="REVIEW_LABELS[row.reviewStatus as ReviewStatus]" />
            </div>
          </template>
        </el-table-column>
        <el-table-column label="发布 / 复核时间" width="168">
          <template #default="{ row }">
            <div class="mod-time">
              <span>{{ formatTime(row.createTime) }}</span>
              <span v-if="row.reviewedAt" class="muted">
                复核：{{ formatTime(row.reviewedAt) }}<template v-if="row.reviewerName">（{{ row.reviewerName }}）</template>
              </span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="210" fixed="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button
                v-if="row.status === 'approved' && row.reviewStatus === 'pending'"
                link
                type="success"
                :disabled="!canModerate"
                :title="canModerate ? '' : '缺少复核权限'"
                :loading="actingKey === itemKey(row)"
                @click="reviewItem(row)"
              >
                复核通过
              </el-button>
              <el-button
                v-if="row.status === 'approved'"
                link
                type="danger"
                :disabled="!canModerate"
                :title="canModerate ? '' : '缺少下架权限'"
                :loading="actingKey === itemKey(row)"
                @click="openHideDialog(row)"
              >
                下架
              </el-button>
              <el-button
                v-else
                link
                type="primary"
                :disabled="!canModerate"
                :title="canModerate ? '' : '缺少恢复权限'"
                :loading="actingKey === itemKey(row)"
                @click="restoreItem(row)"
              >
                恢复上架
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div v-else class="mod-cards">
        <EmptyState v-if="!rows.length && !loadingQueue" :description="queueEmptyText" compact />
        <article v-for="row in rows" :key="itemKey(row)" class="mod-card">
          <div class="mod-card__top">
            <span class="mod-source">{{ SOURCE_LABELS[row.source] }}</span>
            <div class="mod-pills">
              <StatusTag :status="row.status" :label="STATUS_LABELS[row.status]" />
              <StatusTag :status="row.reviewStatus" :label="REVIEW_LABELS[row.reviewStatus]" />
            </div>
          </div>
          <p class="mod-body">{{ row.content }}</p>
          <p v-if="row.status === 'hidden' && row.hideReason" class="mod-reason">下架原因：{{ row.hideReason }}</p>
          <div class="mod-card__meta muted">
            <span>{{ row.authorRealName }}（{{ row.authorDisplayName }}）</span>
            <span>{{ targetHint(row) }}</span>
            <span>{{ formatTime(row.createTime) }}</span>
          </div>
          <div class="mod-card__actions">
            <el-button
              v-if="row.status === 'approved' && row.reviewStatus === 'pending'"
              size="small"
              plain
              type="success"
              :disabled="!canModerate"
              :loading="actingKey === itemKey(row)"
              @click="reviewItem(row)"
            >
              复核通过
            </el-button>
            <el-button
              v-if="row.status === 'approved'"
              size="small"
              plain
              type="danger"
              :disabled="!canModerate"
              :loading="actingKey === itemKey(row)"
              @click="openHideDialog(row)"
            >
              下架
            </el-button>
            <el-button
              v-else
              size="small"
              plain
              type="primary"
              :disabled="!canModerate"
              :loading="actingKey === itemKey(row)"
              @click="restoreItem(row)"
            >
              恢复上架
            </el-button>
          </div>
        </article>
      </div>

      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          :total="total"
          :page-sizes="[20, 50, 100]"
          :layout="narrow ? 'prev, pager, next' : 'total, sizes, prev, pager, next'"
          background
          @current-change="loadQueue"
          @size-change="searchQueue"
        />
      </div>
    </div>
  </template>

  <!-- 敏感词管理 -->
  <template v-else-if="activeTab === 'words' && canViewWords">
    <p class="muted mod-hint">
      发表文章评论、留言板主留言与回复前自动校验敏感词，忽略英文大小写与文字中夹杂的空格；保存时自动转小写并去除空格。
    </p>

    <div class="word-toolbar">
      <form v-if="canManageWords" class="word-add" @submit.prevent="addWord">
        <el-input
          v-model="newWord"
          placeholder="输入要拦截的敏感词（如 刷单、spam）"
          :maxlength="SENSITIVE_WORD_MAX"
          clearable
        />
        <el-button native-type="submit" type="primary" :loading="creatingWord">添加敏感词</el-button>
      </form>
      <p v-else class="muted word-readonly">当前账号仅有查看权限，如需维护敏感词请联系超级管理员授权。</p>

      <form class="word-search" @submit.prevent="loadWords">
        <el-input v-model="wordKeyword" placeholder="筛选已有敏感词" clearable @clear="loadWords" />
        <el-button native-type="submit" plain>搜索</el-button>
      </form>
    </div>

    <div v-loading="loadingWords" class="panel">
      <el-table v-if="!narrow" :data="words" row-key="id">
        <template #empty><EmptyState description="还没有添加敏感词" compact /></template>
        <el-table-column prop="word" label="敏感词（标准化）" min-width="220">
          <template #default="{ row }">
            <strong class="word-text">{{ row.word }}</strong>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="168">
          <template #default="{ row }">{{ formatTime(row.createTime) || '—' }}</template>
        </el-table-column>
        <el-table-column label="更新时间" width="168">
          <template #default="{ row }">{{ formatTime(row.updateTime ?? row.createTime) || '—' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button
                link
                type="primary"
                :disabled="!canManageWords"
                :title="canManageWords ? '' : '缺少敏感词维护权限'"
                @click="openEditWord(row)"
              >
                编辑
              </el-button>
              <el-button
                link
                type="danger"
                :disabled="!canManageWords"
                :title="canManageWords ? '' : '缺少敏感词维护权限'"
                @click="removeWord(row)"
              >
                删除
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div v-else class="mod-cards">
        <EmptyState v-if="!words.length && !loadingWords" description="还没有添加敏感词" compact />
        <article v-for="row in words" :key="row.id" class="mod-card">
          <div class="mod-card__top">
            <strong class="word-text">{{ row.word }}</strong>
            <span class="muted">{{ formatTime(row.updateTime ?? row.createTime) }}</span>
          </div>
          <div class="mod-card__actions">
            <el-button size="small" plain :disabled="!canManageWords" @click="openEditWord(row)">编辑</el-button>
            <el-button size="small" plain type="danger" :disabled="!canManageWords" @click="removeWord(row)">
              删除
            </el-button>
          </div>
        </article>
      </div>
    </div>
  </template>

  <!-- 下架原因弹窗 -->
  <el-dialog v-model="hideDialogOpen" title="下架内容" :width="narrow ? '92%' : '460px'" destroy-on-close>
    <p class="dialog-note">
      下架后该内容将从所有非管理员列表、详情和回复中彻底隐藏，并向作者发送下架通知。可随时恢复上架。
    </p>
    <el-input
      v-model="hideReason"
      type="textarea"
      :rows="3"
      :maxlength="HIDE_REASON_MAX"
      show-word-limit
      placeholder="下架原因（选填，将随站内通知发送给作者）"
    />
    <template #footer>
      <el-button @click="hideDialogOpen = false">取消</el-button>
      <el-button type="danger" :loading="hiding" @click="confirmHide">确认下架</el-button>
    </template>
  </el-dialog>

  <!-- 编辑敏感词弹窗 -->
  <el-dialog v-model="editWordDialogOpen" title="编辑敏感词" :width="narrow ? '92%' : '420px'" destroy-on-close>
    <el-input
      v-model="editWordText"
      :maxlength="SENSITIVE_WORD_MAX"
      placeholder="保存时自动转小写并去除空格"
      @keyup.enter="saveEditWord"
    />
    <template #footer>
      <el-button @click="editWordDialogOpen = false">取消</el-button>
      <el-button type="primary" :loading="savingWord" @click="saveEditWord">保存</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.mod-tabs {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 4px;
  padding: 4px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: #f3ede3;
}

.mod-tab {
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
  min-height: 36px;
  padding: 0 14px;
  border: 0;
  border-radius: 9px;
  background: transparent;
  color: var(--ink2);
  font: inherit;
  font-size: var(--fs-sm);
  font-weight: 500;
  cursor: pointer;
  transition: background-color 0.2s var(--ease-out), color 0.2s var(--ease-out), box-shadow 0.2s var(--ease-out);
}

.mod-tab:hover {
  color: var(--ink);
}

.mod-tab--active {
  background: var(--paper);
  color: var(--accent);
  font-weight: 600;
  box-shadow: 0 1px 2px rgba(70, 45, 25, 0.08), 0 2px 8px -2px rgba(70, 45, 25, 0.12);
}

.mod-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 20px;
  height: 20px;
  padding: 0 6px;
  box-sizing: border-box;
  border-radius: var(--radius-pill);
  background: var(--accent);
  color: #fff;
  font-size: var(--fs-xs);
  font-weight: 600;
}

.mod-count {
  color: var(--muted);
  font-size: var(--fs-xs);
}

.mod-hint {
  margin: 0 0 var(--space-3);
  font-size: var(--fs-sm);
}

.mod-filter__btns {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.mod-filter__btns .el-button + .el-button {
  margin-left: 0;
}

.mod-content-cell {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
  min-width: 0;
}

.mod-source-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
  font-size: var(--fs-xs);
}

.mod-source {
  display: inline-block;
  padding: 2px var(--space-2);
  border-radius: 6px;
  background: var(--ochre-soft);
  color: var(--ochre);
  font-size: var(--fs-xs);
  font-weight: 600;
  white-space: nowrap;
}

.mod-body {
  margin: 0;
  color: var(--text-primary);
  line-height: 1.6;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.mod-reason {
  margin: 0;
  color: var(--danger-text);
  font-size: var(--fs-xs);
  overflow-wrap: anywhere;
}

.mod-author,
.mod-time {
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: var(--fs-xs);
}

.mod-author strong {
  color: var(--text-strong);
  font-size: var(--fs-sm);
}

.mod-pills {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-1);
}

.mod-cards {
  display: flex;
  flex-direction: column;
}


.mod-card {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  padding: var(--space-4);
  border-bottom: 1px solid var(--border-hairline);
}

.mod-card__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-2);
  flex-wrap: wrap;
}

.mod-card__meta {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-1) var(--space-3);
  font-size: var(--fs-xs);
}

.mod-card__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  margin-top: var(--space-1);
}

.mod-card__actions .el-button {
  min-height: 44px;
  min-width: 72px;
  margin-left: 0;
}

.word-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  margin-bottom: var(--space-4);
}

.word-add,
.word-search {
  display: flex;
  gap: var(--space-2);
}

.word-add {
  flex: 1 1 320px;
  max-width: 460px;
}

.word-search {
  flex: 0 1 280px;
}

.word-readonly {
  margin: 0;
  font-size: var(--fs-sm);
}

.word-text {
  color: var(--text-strong);
  overflow-wrap: anywhere;
}

.dialog-note {
  margin: 0 0 var(--space-3);
  color: var(--text-secondary);
  font-size: var(--fs-sm);
  line-height: 1.6;
}

@media (max-width: 680px) {
  .mod-tab {
    min-height: 44px;
  }

  .mod-filter__btns .el-button {
    flex: 1 1 auto;
    min-height: 44px;
  }

  .word-add,
  .word-search {
    flex: 1 1 100%;
    max-width: none;
  }

  .word-add .el-button,
  .word-search .el-button {
    min-height: 44px;
  }
}
</style>
