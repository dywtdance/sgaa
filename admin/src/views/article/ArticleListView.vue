<script setup lang="ts">
// 文章与富文本（菜单 ArticleList）：查看 article:view；新建、编辑 article:edit；上架、下架、置顶 article:publish。
// 下架后文章对前台的列表、详情、搜索、收藏、相关文章一律不可见（AGENTS.md 3.2），可随时重新上架；
// 每次新建、修改、上下架、置顶都写操作日志（「操作日志」页按模块「文章」查看）。
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  STATUS_LABELS,
  TYPE_LABELS,
  articleApi,
  type AdminArticleItem,
  type ArticleStatus,
  type ArticleType,
} from '@/api/articles'
import { errorMessage } from '@/api/http'
import type { CategoryItem } from '@/api/site'
import ActionMenu from '@/components/ActionMenu.vue'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusTag from '@/components/StatusTag.vue'
import { useMediaQuery } from '@/composables/useMediaQuery'
import { useAuthStore } from '@/stores/auth'
import { formatTime } from '@/utils/labels'
import ArticleEditor from './ArticleEditor.vue'

const auth = useAuthStore()
const canEdit = computed(() => auth.can('article:edit'))
const canPublish = computed(() => auth.can('article:publish'))
const narrow = useMediaQuery('(max-width: 680px)')

const query = reactive({
  type: '' as '' | ArticleType,
  status: '' as '' | ArticleStatus,
  categoryId: null as number | null,
  keyword: '',
  page: 1,
  size: 20,
})
const rows = ref<AdminArticleItem[]>([])
const total = ref(0)
const loading = ref(false)
const categories = ref<CategoryItem[]>([])
const acting = ref<number | null>(null)

async function load() {
  loading.value = true
  try {
    const result = await articleApi.page({
      type: query.type || undefined,
      status: query.status || undefined,
      categoryId: query.categoryId,
      keyword: query.keyword.trim() || undefined,
      page: query.page,
      size: query.size,
    })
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

function resetFilter() {
  query.type = ''
  query.status = ''
  query.categoryId = null
  query.keyword = ''
  search()
}

async function loadCategories() {
  try {
    categories.value = await articleApi.categories()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  }
}

// ---- 编辑
const editorOpen = ref(false)
const editingId = ref<number | null>(null)

function openCreate() {
  editingId.value = null
  editorOpen.value = true
}

function openEdit(row: AdminArticleItem) {
  editingId.value = row.id
  editorOpen.value = true
}

// ---- 上下架与置顶
async function publish(row: AdminArticleItem) {
  await act(row, () => articleApi.publish(row.id), '文章已上架，前台可见')
}

async function unpublish(row: AdminArticleItem) {
  const ok = await ElMessageBox.confirm(
    `下架「${row.title}」后，前台的列表、详情、搜索和收藏里都看不到它，原链接显示“内容已下架”。可随时重新上架，阅读、点赞、评论数据保留。`,
    '下架文章',
    { type: 'warning', confirmButtonText: '下架', cancelButtonText: '取消' },
  ).catch(() => false)
  if (!ok) return
  await act(row, () => articleApi.unpublish(row.id), '文章已下架')
}

async function togglePin(row: AdminArticleItem) {
  await act(row, () => articleApi.pin(row.id, !row.pinned), row.pinned ? '已取消置顶' : '已置顶，前台列表排在最前')
}

async function act(row: AdminArticleItem, call: () => Promise<unknown>, message: string) {
  if (acting.value) return
  acting.value = row.id
  try {
    await call()
    ElMessage.success(message)
    await load()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    acting.value = null
  }
}

function frontUrl(row: AdminArticleItem): string {
  return `/articles/${row.id}`
}

function moreActions(row: AdminArticleItem) {
  return [
    { key: 'pin', label: row.pinned ? '取消置顶' : '置顶', show: canPublish.value },
    { key: 'view', label: '前台查看', show: row.status === 'published' },
    { key: 'unpublish', label: '下架', danger: true, show: canPublish.value && row.status === 'published' },
  ]
}

function onMore(row: AdminArticleItem, key: string) {
  if (key === 'pin') void togglePin(row)
  else if (key === 'view') window.open(frontUrl(row), '_blank', 'noopener')
  else if (key === 'unpublish') void unpublish(row)
}

onMounted(() => {
  void loadCategories()
  void load()
})
</script>

<template>
  <PageHeader title="文章与富文本" description="新建的文章默认未上架，上架后前台可见；下架不删除数据，可随时重新上架。">
    <el-button v-if="canEdit" type="primary" class="art-primary-btn" @click="openCreate">新建文章</el-button>
  </PageHeader>

  <form class="filter-bar art-filter" @submit.prevent="search">
    <el-select v-model="query.type" placeholder="全部类型" clearable style="width: 150px" @change="search">
      <el-option v-for="(text, value) in TYPE_LABELS" :key="value" :label="value === 'wechat' ? '公众号' : text" :value="value" />
    </el-select>
    <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="search">
      <el-option v-for="(text, value) in STATUS_LABELS" :key="value" :label="text" :value="value" />
    </el-select>
    <el-select v-model="query.categoryId" placeholder="全部分类" clearable style="width: 150px" @change="search">
      <el-option v-for="c in categories" :key="c.id" :value="c.id"
        :label="c.status === 'enabled' ? c.name : `${c.name}（已停用）`" />
    </el-select>
    <el-input v-model="query.keyword" placeholder="搜索标题或作者" clearable style="width: 220px" @clear="search" />
    <div class="art-filter__btns">
      <el-button native-type="submit" type="primary" plain>查询</el-button>
      <el-button @click="resetFilter">重置</el-button>
    </div>
  </form>

  <div v-loading="loading" class="panel">
    <el-table v-if="!narrow" :data="rows" row-key="id">
      <template #empty><EmptyState description="还没有符合条件的文章" compact /></template>
      <el-table-column label="文章" min-width="280">
        <template #default="{ row }">
          <div class="art-title-cell">
            <img v-if="row.coverThumbUrl" :src="row.coverThumbUrl" alt="" class="art-thumb" loading="lazy" />
            <div class="art-title-cell__text">
              <strong>{{ row.title }}</strong>
              <span class="art-marks">
                <StatusTag v-if="row.pinned" status="pinned" />
                <span>{{ row.type === 'wechat' ? '公众号' : '站内富文本' }}</span>
                <span v-if="row.authorName">· {{ row.authorName }}</span>
              </span>
            </div>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="分类" width="110">
        <template #default="{ row }">{{ row.categoryName ?? '—' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="104">
        <template #default="{ row }">
          <StatusTag :status="row.status" :label="STATUS_LABELS[row.status as ArticleStatus]" />
        </template>
      </el-table-column>
      <el-table-column label="阅读 / 赞 / 藏 / 评" width="150">
        <template #default="{ row }">
          <span class="art-num">{{ row.viewCount }} / {{ row.likeCount }} / {{ row.favoriteCount }} / {{ row.commentCount }}</span>
        </template>
      </el-table-column>
      <el-table-column label="发布时间" width="148">
        <template #default="{ row }">{{ formatTime(row.publishedAt) || '—' }}</template>
      </el-table-column>
      <el-table-column label="更新时间" width="148">
        <template #default="{ row }">{{ formatTime(row.updateTime ?? row.createTime) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="176" fixed="right">
        <template #default="{ row }">
          <div class="row-actions">
            <el-button v-if="canEdit" link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button v-if="canPublish && row.status !== 'published'" link type="primary" :loading="acting === row.id"
              @click="publish(row)">上架</el-button>
            <ActionMenu :items="moreActions(row)" :disabled="acting === row.id" @select="onMore(row, $event)" />
          </div>
        </template>
      </el-table-column>
    </el-table>

    <div v-else class="art-cards">
      <EmptyState v-if="!rows.length && !loading" description="还没有符合条件的文章" compact />
      <article v-for="row in rows" :key="row.id" class="art-card">
        <div class="art-card__top">
          <strong class="art-card__title">{{ row.title }}</strong>
          <StatusTag :status="row.status" :label="STATUS_LABELS[row.status]" />
        </div>
        <div class="art-card__meta muted">
          <StatusTag v-if="row.pinned" status="pinned" />
          <span>{{ row.type === 'wechat' ? '公众号' : '站内富文本' }}</span>
          <span v-if="row.categoryName">{{ row.categoryName }}</span>
          <span>阅读 {{ row.viewCount }} · 赞 {{ row.likeCount }} · 评 {{ row.commentCount }}</span>
          <span>{{ formatTime(row.publishedAt ?? row.updateTime ?? row.createTime) }}</span>
        </div>
        <div class="art-card__actions">
          <el-button v-if="canEdit" size="small" plain @click="openEdit(row)">编辑</el-button>
          <template v-if="canPublish">
            <el-button v-if="row.status === 'published'" size="small" plain type="danger"
              :loading="acting === row.id" @click="unpublish(row)">下架</el-button>
            <el-button v-else size="small" plain type="primary" :loading="acting === row.id"
              @click="publish(row)">上架</el-button>
            <el-button size="small" plain @click="togglePin(row)">{{ row.pinned ? '取消置顶' : '置顶' }}</el-button>
          </template>
        </div>
      </article>
    </div>

    <div class="pager">
      <el-pagination v-model:current-page="query.page" v-model:page-size="query.size" :total="total"
        :page-sizes="[20, 50, 100]" :layout="narrow ? 'prev, pager, next' : 'total, sizes, prev, pager, next'"
        background @current-change="load" @size-change="search" />
    </div>
  </div>

  <ArticleEditor v-model:open="editorOpen" :article-id="editingId" :categories="categories" @saved="load" />
</template>

<style scoped>
.art-filter__btns {
  display: flex;
  gap: var(--space-2);
}

.art-filter__btns .el-button + .el-button {
  margin-left: 0;
}

.art-title-cell {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  min-width: 0;
}

.art-thumb {
  flex: none;
  width: 64px;
  height: 36px;
  object-fit: cover;
  border-radius: var(--radius-sm);
  background: var(--bg-muted);
}

.art-title-cell__text {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.art-title-cell__text strong {
  overflow: hidden;
  color: var(--text-strong);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.art-marks {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 2px var(--space-2);
  margin-top: 2px;
  color: var(--text-muted);
  font-size: var(--fs-xs);
}

.art-num {
  font-family: var(--font-num);
  font-variant-numeric: tabular-nums;
}

.art-cards {
  display: flex;
  flex-direction: column;
}


.art-card {
  padding: var(--space-4);
  border-bottom: 1px solid var(--border-hairline);
}

.art-card__top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-2);
}

.art-card__title {
  min-width: 0;
  color: var(--text-strong);
  overflow-wrap: anywhere;
}

.art-card__meta {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-1) var(--space-3);
  margin-top: var(--space-2);
  font-size: var(--fs-xs);
}

.art-card__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  margin-top: var(--space-3);
}

.art-card__actions .el-button {
  min-height: 44px;
  min-width: 72px;
  margin-left: 0;
}

@media (max-width: 680px) {
  .art-primary-btn {
    min-height: 44px;
  }

  .art-filter__btns .el-button {
    flex: 1;
    min-height: 44px;
  }
}
</style>
