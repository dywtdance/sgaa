<script setup lang="ts">
// 分类管理（菜单 CategoryList，权限 category:view / category:manage）。
// 文章、照片、活动分类与留言板主题标签共用表 category；停用后不能再选，已有内容保留，不做物理删除。
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { errorMessage } from '@/api/http'
import { categoryApi, type CategoryItem, type CategoryScope } from '@/api/site'
import type { Status } from '@/api/system'
import StatusTag from '@/components/StatusTag.vue'
import { useMediaQuery } from '@/composables/useMediaQuery'
import { useAuthStore } from '@/stores/auth'
import { formatTime } from '@/utils/labels'

const SCOPE_LABELS: Record<CategoryScope, string> = {
  article: '文章',
  photo: '照片',
  event: '活动',
  guestbook: '留言板',
}

const SCOPE_OPTIONS: { value: CategoryScope; label: string }[] = [
  { value: 'article', label: '文章' },
  { value: 'photo', label: '照片' },
  { value: 'event', label: '活动' },
  { value: 'guestbook', label: '留言板' },
]

const auth = useAuthStore()
const canManage = computed(() => auth.can('category:manage'))
const narrow = useMediaQuery('(max-width: 680px)')

const query = reactive({ scope: '', status: '', keyword: '' })
const rows = ref<CategoryItem[]>([])
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    rows.value = await categoryApi.list({
      scope: query.scope || undefined,
      status: query.status || undefined,
      keyword: query.keyword.trim() || undefined,
    })
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    loading.value = false
  }
}

function resetFilter() {
  query.scope = ''
  query.status = ''
  query.keyword = ''
  void load()
}

const dialogOpen = ref(false)
const editing = ref<CategoryItem | null>(null)
const formRef = ref<FormInstance>()
const form = reactive({
  scope: 'article' as CategoryScope,
  name: '',
  sort: 10,
  status: 'enabled' as Status,
})
const saving = ref(false)

const formRules: FormRules = {
  scope: [{ required: true, message: '请选择分类板块', trigger: 'change' }],
  name: [
    { required: true, message: '请填写分类名称', trigger: 'blur' },
    { max: 32, message: '分类名称最多 32 个字', trigger: 'blur' },
  ],
  sort: [{ type: 'number', required: true, min: 0, max: 9999, message: '排序值应在 0–9999 之间', trigger: 'change' }],
}

function openCreate() {
  editing.value = null
  form.scope = (query.scope as CategoryScope) || 'article'
  form.name = ''
  form.sort = nextSort(form.scope)
  form.status = 'enabled'
  dialogOpen.value = true
}

function nextSort(scope: CategoryScope): number {
  const max = rows.value
    .filter((item) => item.scope === scope)
    .reduce((acc, item) => Math.max(acc, item.sort), 0)
  return Math.min(9999, max + 10)
}

function openEdit(row: CategoryItem) {
  editing.value = row
  form.scope = row.scope
  form.name = row.name
  form.sort = row.sort
  form.status = row.status
  dialogOpen.value = true
}

async function save() {
  if (!formRef.value || saving.value) return
  if (!(await formRef.value.validate().catch(() => false))) return
  saving.value = true
  try {
    if (editing.value) {
      await categoryApi.update(editing.value.id, {
        name: form.name.trim(),
        sort: form.sort,
        status: form.status,
      })
      ElMessage.success('分类已更新')
    } else {
      await categoryApi.create({
        scope: form.scope,
        name: form.name.trim(),
        sort: form.sort,
        status: form.status,
      })
      ElMessage.success('分类已新建')
    }
    dialogOpen.value = false
    await load()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    saving.value = false
  }
}

async function toggleStatus(row: CategoryItem) {
  const next: Status = row.status === 'enabled' ? 'disabled' : 'enabled'
  if (next === 'disabled') {
    const ok = await ElMessageBox.confirm(
      `停用「${row.name}」后，前台筛选与新建内容将不能再选择该分类，已有内容保留不变。`,
      '停用分类',
      { type: 'warning', confirmButtonText: '停用', cancelButtonText: '取消' },
    ).catch(() => false)
    if (!ok) return
  }
  try {
    await categoryApi.setStatus(row.id, next)
    ElMessage.success(next === 'enabled' ? '分类已启用' : '分类已停用')
    await load()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  }
}

onMounted(load)
</script>

<template>
  <div class="page-head">
    <h1 class="page-title">分类管理</h1>
    <el-button v-if="canManage" type="primary" class="cat-primary-btn" @click="openCreate">新建分类</el-button>
  </div>
  <p class="muted cat-hint">按板块维护筛选分类与留言板主题标签；排序值越小越靠前，停用后已有内容不受影响。</p>

  <form class="filter-bar cat-filter" @submit.prevent="load">
    <el-select v-model="query.scope" placeholder="全部板块" clearable style="width: 150px" @change="load">
      <el-option v-for="opt in SCOPE_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
    </el-select>
    <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 140px" @change="load">
      <el-option label="启用" value="enabled" />
      <el-option label="停用" value="disabled" />
    </el-select>
    <el-input v-model="query.keyword" placeholder="搜索分类名称" clearable style="width: 220px" @clear="load" />
    <div class="cat-filter__btns">
      <el-button native-type="submit" type="primary" plain>查询</el-button>
      <el-button @click="resetFilter">重置</el-button>
    </div>
  </form>

  <div v-loading="loading" class="panel">
    <el-table v-if="!narrow" :data="rows" row-key="id" empty-text="暂无分类">
      <el-table-column label="板块" width="88">
        <template #default="{ row }">{{ SCOPE_LABELS[row.scope as CategoryScope] ?? row.scope }}</template>
      </el-table-column>
      <el-table-column label="分类名称" prop="name" min-width="140" />
      <el-table-column label="排序" prop="sort" width="70" />
      <el-table-column label="状态" width="90">
        <template #default="{ row }"><StatusTag :status="row.status" /></template>
      </el-table-column>
      <el-table-column label="更新时间" width="148">
        <template #default="{ row }">{{ formatTime(row.updateTime ?? row.createTime) }}</template>
      </el-table-column>
      <el-table-column v-if="canManage" label="操作" width="120">
        <template #default="{ row }">
          <div class="row-actions">
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link :type="row.status === 'enabled' ? 'warning' : 'success'" @click="toggleStatus(row)">
              {{ row.status === 'enabled' ? '停用' : '启用' }}
            </el-button>
          </div>
        </template>
      </el-table-column>
    </el-table>

    <div v-else class="cat-cards">
      <p v-if="!rows.length" class="cat-empty muted">暂无分类</p>
      <article v-for="row in rows" :key="row.id" class="cat-card">
        <div class="cat-card__top">
          <div class="cat-card__title">
            <span class="cat-card__scope">{{ SCOPE_LABELS[row.scope] ?? row.scope }}</span>
            <strong>{{ row.name }}</strong>
          </div>
          <StatusTag :status="row.status" />
        </div>
        <div class="cat-card__meta muted">
          <span>排序 {{ row.sort }}</span>
          <span v-if="row.updateTime || row.createTime">{{ formatTime(row.updateTime ?? row.createTime) }}</span>
        </div>
        <div v-if="canManage" class="cat-card__actions">
          <el-button size="small" plain @click="openEdit(row)">编辑</el-button>
          <el-button size="small" plain :type="row.status === 'enabled' ? 'warning' : 'success'" @click="toggleStatus(row)">
            {{ row.status === 'enabled' ? '停用' : '启用' }}
          </el-button>
        </div>
      </article>
    </div>
  </div>

  <el-dialog
    v-model="dialogOpen"
    :title="editing ? `编辑分类 · ${editing.name}` : '新建分类'"
    width="min(460px, 92vw)"
    destroy-on-close
  >
    <el-form ref="formRef" :model="form" :rules="formRules" label-position="top" @submit.prevent="save">
      <el-form-item label="所属板块" prop="scope">
        <el-select v-model="form.scope" :disabled="editing !== null" style="width: 100%">
          <el-option v-for="opt in SCOPE_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
        </el-select>
      </el-form-item>
      <el-form-item label="分类名称" prop="name">
        <el-input v-model="form.name" placeholder="如：会务公告、返校聚会" maxlength="32" show-word-limit />
      </el-form-item>
      <el-form-item label="排序（越小越靠前）" prop="sort">
        <el-input-number v-model="form.sort" :min="0" :max="9999" controls-position="right" />
      </el-form-item>
      <el-form-item label="状态">
        <el-switch
          v-model="form.status"
          active-value="enabled"
          inactive-value="disabled"
          active-text="启用"
          inactive-text="停用"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="dialogOpen = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="save">保存</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.cat-hint {
  margin: calc(-1 * var(--space-2)) 0 var(--space-4);
}

.cat-filter__btns {
  display: flex;
  gap: var(--space-2);
}

.cat-filter__btns .el-button + .el-button {
  margin-left: 0;
}

.cat-cards {
  display: flex;
  flex-direction: column;
}

.cat-empty {
  margin: 0;
  padding: var(--space-6) var(--space-4);
  text-align: center;
}

.cat-card {
  padding: var(--space-4);
  border-bottom: 1px solid var(--border-hairline);
}

.cat-card:last-child {
  border-bottom: 0;
}

.cat-card__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-2);
}

.cat-card__title {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  min-width: 0;
  font-size: var(--fs-base);
  color: var(--text-strong);
}

.cat-card__scope {
  flex: none;
  padding: 2px var(--space-2);
  border-radius: var(--radius-sm);
  background: var(--bg-muted);
  color: var(--text-secondary);
  font-size: var(--fs-xs);
}

.cat-card__meta {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2) var(--space-4);
  margin-top: var(--space-2);
  font-size: var(--fs-xs);
}

.cat-card__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  margin-top: var(--space-3);
}

.cat-card__actions .el-button {
  min-height: 44px;
  min-width: 72px;
}

@media (max-width: 680px) {
  .cat-primary-btn {
    min-height: 44px;
  }

  .cat-filter__btns .el-button {
    flex: 1;
    min-height: 44px;
  }
}
</style>
