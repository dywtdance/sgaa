<script setup lang="ts">
// 照片墙管理（菜单 PhotoList，权限 photo:view / photo:edit / photo:publish）。
// 复用第 03 步 ImageUpload 组件与第 04 步分类模块；按 SPEC 4.2 照片墙为纯展示，不设评论管理。
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { errorMessage } from '@/api/http'
import type { UploadedImage } from '@/api/images'
import {
  adminPhotoApi,
  type AdminPhotoItem,
  type PhotoCategoryOption,
  type PhotoStatus,
} from '@/api/photos'
import ImageUpload from '@/components/ImageUpload.vue'
import { useMediaQuery } from '@/composables/useMediaQuery'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const canEdit = computed(() => auth.can('photo:edit'))
const canPublish = computed(() => auth.can('photo:publish'))
const narrow = useMediaQuery('(max-width: 680px)')

const categories = ref<PhotoCategoryOption[]>([])
const query = reactive<{ categoryId: number | undefined; status: string; keyword: string }>({
  categoryId: undefined,
  status: '',
  keyword: '',
})

const rows = ref<AdminPhotoItem[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const loading = ref(false)

async function loadCategories() {
  try {
    categories.value = await adminPhotoApi.categories()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  }
}

async function load() {
  loading.value = true
  try {
    const res = await adminPhotoApi.page({
      categoryId: query.categoryId,
      status: query.status || undefined,
      keyword: query.keyword.trim() || undefined,
      page: page.value,
      size: size.value,
    })
    rows.value = res.records
    total.value = res.total
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  void load()
}

function resetFilter() {
  query.categoryId = undefined
  query.status = ''
  query.keyword = ''
  page.value = 1
  void load()
}

// ---- 新建 / 编辑对话框 ----
const dialogOpen = ref(false)
const editing = ref<AdminPhotoItem | null>(null)
const formRef = ref<FormInstance>()
const form = reactive<{
  title: string
  categoryId: number | undefined
  image: UploadedImage | null
  takenDate: string
  location: string
  description: string
  sort: number
}>({
  title: '',
  categoryId: undefined,
  image: null,
  takenDate: '',
  location: '',
  description: '',
  sort: 10,
})
const saving = ref(false)

const formRules: FormRules = {
  title: [
    { required: true, message: '请填写照片标题', trigger: 'blur' },
    { max: 100, message: '照片标题不超过 100 字', trigger: 'blur' },
  ],
  categoryId: [{ required: true, message: '请选择照片分类', trigger: 'change' }],
  sort: [{ type: 'number', required: true, min: 0, max: 9999, message: '排序值须在 0–9999 之间', trigger: 'change' }],
  location: [{ max: 100, message: '拍摄地点不超过 100 字', trigger: 'blur' }],
  description: [{ max: 500, message: '照片说明不超过 500 字', trigger: 'blur' }],
}

function isCategoryDisabled(opt: PhotoCategoryOption): boolean {
  if (opt.status === 'enabled') return false
  // 停用分类不能新选，但编辑已有照片时允许保留原分类（docs/database.md 4.4）
  return editing.value?.categoryId !== opt.id
}

function defaultSort(): number {
  const max = rows.value.reduce((acc, item) => Math.max(acc, item.sort), 0)
  return Math.min(9999, max + 10)
}

function openCreate() {
  editing.value = null
  const enabledFirst = categories.value.find((c) => c.status === 'enabled')
  form.title = ''
  form.categoryId =
    query.categoryId && categories.value.some((c) => c.id === query.categoryId && c.status === 'enabled')
      ? query.categoryId
      : enabledFirst?.id
  form.image = null
  form.takenDate = ''
  form.location = ''
  form.description = ''
  form.sort = defaultSort()
  dialogOpen.value = true
}

function openEdit(row: AdminPhotoItem) {
  editing.value = row
  form.title = row.title
  form.categoryId = row.categoryId ?? undefined
  form.image = row.image ? { ...row.image } : null
  form.takenDate = row.takenDate ?? ''
  form.location = row.location ?? ''
  form.description = row.description ?? ''
  form.sort = row.sort
  dialogOpen.value = true
}

async function save(publishAfterCreate = false) {
  if (!formRef.value || saving.value) return
  if (!(await formRef.value.validate().catch(() => false))) return
  if (!form.image) {
    ElMessage.warning('请先上传照片')
    return
  }
  if (form.categoryId === undefined) {
    ElMessage.warning('请选择照片分类')
    return
  }
  saving.value = true
  try {
    const body = {
      title: form.title.trim(),
      categoryId: form.categoryId,
      fileId: form.image.id,
      takenDate: form.takenDate || null,
      location: form.location.trim() || null,
      description: form.description.trim() || null,
      sort: form.sort,
    }
    if (editing.value) {
      await adminPhotoApi.update(editing.value.id, body)
      ElMessage.success('照片信息已更新')
    } else {
      const created = await adminPhotoApi.create(body)
      // 立即切到编辑态：第二步上架失败后再点保存只会更新这条，不会重复新建
      editing.value = created
      if (publishAfterCreate && canPublish.value) {
        await adminPhotoApi.setStatus(created.id, 'published')
        ElMessage.success('照片已保存并上架')
      } else {
        ElMessage.success('照片已保存（当前为下架状态）')
      }
    }
    dialogOpen.value = false
    await load()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    saving.value = false
  }
}

// ---- 快捷调序 ----
const sortDialogOpen = ref(false)
const sortTarget = ref<AdminPhotoItem | null>(null)
const sortValue = ref(0)
const savingSort = ref(false)

function openSort(row: AdminPhotoItem) {
  sortTarget.value = row
  sortValue.value = row.sort
  sortDialogOpen.value = true
}

async function saveSort() {
  if (!sortTarget.value || savingSort.value) return
  savingSort.value = true
  try {
    await adminPhotoApi.updateSort(sortTarget.value.id, sortValue.value)
    ElMessage.success('排序已更新')
    sortDialogOpen.value = false
    await load()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    savingSort.value = false
  }
}

// ---- 上下架 ----
async function toggleStatus(row: AdminPhotoItem) {
  const next: PhotoStatus = row.status === 'published' ? 'unpublished' : 'published'
  if (next === 'unpublished') {
    const ok = await ElMessageBox.confirm(
      `下架「${row.title}」后，前台照片墙将不再展示该照片，可随时重新上架。`,
      '下架照片',
      { type: 'warning', confirmButtonText: '下架', cancelButtonText: '取消' },
    ).catch(() => false)
    if (!ok) return
  }
  try {
    await adminPhotoApi.setStatus(row.id, next)
    ElMessage.success(next === 'published' ? '照片已上架' : '照片已下架')
    await load()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  }
}

onMounted(() => {
  void loadCategories()
  void load()
})
</script>

<template>
  <div class="page-head">
    <h1 class="page-title">照片墙管理</h1>
    <el-button v-if="canEdit" type="primary" class="photo-primary-btn" @click="openCreate">上传照片</el-button>
  </div>
  <p class="muted photo-hint">
    管理前台照片墙的上传、分类、排序与上下架；排序值越小越靠前，未上架照片不会在前台展示。
  </p>

  <form class="filter-bar photo-filter" @submit.prevent="search">
    <el-select v-model="query.categoryId" placeholder="全部分类" clearable style="width: 150px" @change="search">
      <el-option
        v-for="cat in categories"
        :key="cat.id"
        :label="cat.status === 'disabled' ? `${cat.name}（已停用）` : cat.name"
        :value="cat.id"
      />
    </el-select>
    <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="search">
      <el-option label="已上架" value="published" />
      <el-option label="已下架" value="unpublished" />
    </el-select>
    <el-input v-model="query.keyword" placeholder="搜索标题或拍摄地点" clearable style="width: 210px" @clear="search" />
    <div class="photo-filter__btns">
      <el-button native-type="submit" type="primary" plain>查询</el-button>
      <el-button @click="resetFilter">重置</el-button>
    </div>
  </form>

  <div v-loading="loading" class="panel">
    <el-table v-if="!narrow" :data="rows" row-key="id" empty-text="暂无照片">
      <el-table-column label="照片" width="84">
        <template #default="{ row }">
          <a
            v-if="row.image"
            :href="row.image.url"
            target="_blank"
            rel="noopener noreferrer"
            class="thumb-link"
            :aria-label="`查看原图：${row.title}`"
          >
            <img :src="row.image.thumbUrl" :alt="row.title" class="thumb-img" loading="lazy" />
          </a>
          <span v-else class="muted">—</span>
        </template>
      </el-table-column>
      <el-table-column label="标题与拍摄信息" min-width="150">
        <template #default="{ row }">
          <div class="title-cell">
            <strong class="title-cell__name">{{ row.title }}</strong>
            <span v-if="row.takenDate || row.location" class="title-cell__sub muted">
              {{ [row.takenDate, row.location].filter(Boolean).join(' · ') }}
            </span>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="分类" width="104">
        <template #default="{ row }">
          <span>{{ row.categoryName || '未分类' }}</span>
          <span v-if="row.categoryStatus === 'disabled'" class="muted">（停用）</span>
        </template>
      </el-table-column>
      <el-table-column label="排序" prop="sort" width="66" />
      <el-table-column label="状态" width="84">
        <template #default="{ row }">
          <span class="pub-tag" :class="row.status === 'published' ? 'pub-tag--on' : 'pub-tag--off'">
            {{ row.status === 'published' ? '已上架' : '已下架' }}
          </span>
        </template>
      </el-table-column>
      <el-table-column v-if="canEdit || canPublish" label="操作" width="152">
        <template #default="{ row }">
          <div class="row-actions">
            <el-button v-if="canEdit" link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button v-if="canEdit" link @click="openSort(row)">调序</el-button>
            <el-button
              v-if="canPublish"
              link
              :type="row.status === 'published' ? 'warning' : 'success'"
              @click="toggleStatus(row)"
            >
              {{ row.status === 'published' ? '下架' : '上架' }}
            </el-button>
          </div>
        </template>
      </el-table-column>
    </el-table>

    <div v-else class="photo-cards">
      <p v-if="!rows.length" class="photo-empty muted">暂无照片</p>
      <article v-for="row in rows" :key="row.id" class="photo-card">
        <div class="photo-card__body">
          <a
            v-if="row.image"
            :href="row.image.url"
            target="_blank"
            rel="noopener noreferrer"
            class="photo-card__thumb"
            :aria-label="`查看原图：${row.title}`"
          >
            <img :src="row.image.thumbUrl" :alt="row.title" loading="lazy" />
          </a>
          <div class="photo-card__info">
            <div class="photo-card__top">
              <strong class="photo-card__title">{{ row.title }}</strong>
              <span class="pub-tag" :class="row.status === 'published' ? 'pub-tag--on' : 'pub-tag--off'">
                {{ row.status === 'published' ? '已上架' : '已下架' }}
              </span>
            </div>
            <div class="photo-card__meta muted">
              <span>{{ row.categoryName || '未分类' }}</span>
              <span>排序 {{ row.sort }}</span>
              <span v-if="row.takenDate">{{ row.takenDate }}</span>
              <span v-if="row.location">{{ row.location }}</span>
            </div>
          </div>
        </div>
        <div v-if="canEdit || canPublish" class="photo-card__actions">
          <el-button v-if="canEdit" size="small" plain @click="openEdit(row)">编辑</el-button>
          <el-button v-if="canEdit" size="small" plain @click="openSort(row)">调序</el-button>
          <el-button
            v-if="canPublish"
            size="small"
            plain
            :type="row.status === 'published' ? 'warning' : 'success'"
            @click="toggleStatus(row)"
          >
            {{ row.status === 'published' ? '下架' : '上架' }}
          </el-button>
        </div>
      </article>
    </div>

    <div v-if="total > 0" class="pager">
      <el-pagination
        v-model:current-page="page"
        v-model:page-size="size"
        :total="total"
        :layout="narrow ? 'prev, pager, next' : 'total, prev, pager, next'"
        background
        @current-change="load"
      />
    </div>
  </div>

  <el-dialog
    v-model="dialogOpen"
    :title="editing ? `编辑照片 · ${editing.title}` : '上传照片'"
    width="min(560px, 94vw)"
    destroy-on-close
  >
    <el-form ref="formRef" :model="form" :rules="formRules" label-position="top" @submit.prevent="save(false)">
      <el-form-item label="照片文件" required>
        <ImageUpload v-model="form.image" biz-type="photo" />
      </el-form-item>
      <el-form-item label="照片标题" prop="title">
        <el-input v-model="form.title" placeholder="如：十月返校日大礼堂合影" maxlength="100" show-word-limit />
      </el-form-item>
      <div class="form-row">
        <el-form-item label="所属分类" prop="categoryId">
          <el-select v-model="form.categoryId" placeholder="请选择照片分类" style="width: 100%">
            <el-option
              v-for="cat in categories"
              :key="cat.id"
              :label="cat.status === 'disabled' ? `${cat.name}（已停用）` : cat.name"
              :value="cat.id"
              :disabled="isCategoryDisabled(cat)"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="排序（越小越靠前）" prop="sort">
          <el-input-number v-model="form.sort" :min="0" :max="9999" controls-position="right" style="width: 100%" />
        </el-form-item>
      </div>
      <div class="form-row">
        <el-form-item label="拍摄日期">
          <el-date-picker
            v-model="form.takenDate"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="选填，如 2026-10-18"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="拍摄地点" prop="location">
          <el-input v-model="form.location" placeholder="选填，如：主校区图书馆前" maxlength="100" />
        </el-form-item>
      </div>
      <el-form-item label="照片说明" prop="description">
        <el-input
          v-model="form.description"
          type="textarea"
          :rows="3"
          placeholder="选填，将在前台全屏灯箱底部展示"
          maxlength="500"
          show-word-limit
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <div class="dialog-footer">
        <el-button @click="dialogOpen = false">取消</el-button>
        <el-button :loading="saving" @click="save(false)">{{ editing ? '保存修改' : '保存为下架' }}</el-button>
        <el-button v-if="!editing && canPublish" type="primary" :loading="saving" @click="save(true)">
          保存并上架
        </el-button>
      </div>
    </template>
  </el-dialog>

  <el-dialog v-model="sortDialogOpen" title="调整照片排序" width="min(360px, 92vw)" destroy-on-close>
    <p v-if="sortTarget" class="sort-target-title">{{ sortTarget.title }}</p>
    <el-form label-position="top" @submit.prevent="saveSort">
      <el-form-item label="排序值（0–9999，越小越靠前）">
        <el-input-number v-model="sortValue" :min="0" :max="9999" controls-position="right" style="width: 100%" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="sortDialogOpen = false">取消</el-button>
      <el-button type="primary" :loading="savingSort" @click="saveSort">保存排序</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.photo-hint {
  margin: calc(-1 * var(--space-2)) 0 var(--space-4);
}

.photo-filter__btns {
  display: flex;
  gap: var(--space-2);
}

.photo-filter__btns .el-button + .el-button {
  margin-left: 0;
}

.thumb-link {
  display: block;
  width: 56px;
  height: 42px;
  line-height: 0;
  border-radius: 6px;
  overflow: hidden;
  border: 1px solid var(--border-hairline);
  background: var(--bg-muted);
}

.thumb-img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.title-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.title-cell__name {
  color: var(--text-strong);
  font-weight: 600;
  word-break: break-word;
}

.title-cell__sub {
  font-size: var(--fs-xs);
}

.pub-tag {
  display: inline-block;
  padding: 2px var(--space-2);
  border-radius: var(--radius-pill);
  font-size: var(--fs-xs);
  line-height: 1.5;
  white-space: nowrap;
}

.pub-tag--on {
  color: var(--ok-text);
  background: var(--ok-bg);
}

.pub-tag--off {
  color: var(--off-text);
  background: var(--off-bg);
}

.photo-cards {
  display: flex;
  flex-direction: column;
}

.photo-empty {
  margin: 0;
  padding: var(--space-6) var(--space-4);
  text-align: center;
}

.photo-card {
  padding: var(--space-4);
  border-bottom: 1px solid var(--border-hairline);
}

.photo-card:last-child {
  border-bottom: 0;
}

.photo-card__body {
  display: flex;
  gap: var(--space-3);
  align-items: flex-start;
}

.photo-card__thumb {
  flex: none;
  width: 72px;
  height: 54px;
  border-radius: 8px;
  overflow: hidden;
  border: 1px solid var(--border-hairline);
  background: var(--bg-muted);
}

.photo-card__thumb img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.photo-card__info {
  flex: 1;
  min-width: 0;
}

.photo-card__top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-2);
}

.photo-card__title {
  color: var(--text-strong);
  font-size: var(--fs-base);
  word-break: break-word;
}

.photo-card__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px var(--space-3);
  margin-top: var(--space-2);
  font-size: var(--fs-xs);
}

.photo-card__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  margin-top: var(--space-3);
}

.photo-card__actions .el-button {
  min-height: 44px;
  min-width: 68px;
  margin-left: 0;
}

.pager {
  display: flex;
  justify-content: flex-end;
  padding: var(--space-4);
  border-top: 1px solid var(--border-hairline);
}

.form-row {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 var(--space-4);
}

.dialog-footer {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: var(--space-2);
}

.dialog-footer .el-button + .el-button {
  margin-left: 0;
}

.sort-target-title {
  margin: 0 0 var(--space-3);
  font-weight: 600;
  color: var(--text-strong);
}

@media (max-width: 680px) {
  .photo-primary-btn {
    min-height: 44px;
  }

  .photo-filter__btns .el-button {
    flex: 1;
    min-height: 44px;
  }

  .form-row {
    grid-template-columns: 1fr;
  }

  .pager {
    justify-content: center;
  }
}
</style>
