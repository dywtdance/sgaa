<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { eventsApi, type EventForm, type EventOptions, type ReviewOption } from '@/api/events'
import { errorMessage } from '@/api/http'
import type { UploadedImage } from '@/api/images'
import type { CategoryItem } from '@/api/site'
import ImageUpload from '@/components/ImageUpload.vue'

const props = defineProps<{ id: number | null }>()
const emit = defineEmits<{ close: []; saved: [] }>()
const loading = ref(true)
const saving = ref(false)
const categories = ref<CategoryItem[]>([])
const cover = ref<UploadedImage | null>(null)
const options = ref<EventOptions>({ photos: [], articles: [] })
const form = reactive<EventForm>({
  title: '', categoryId: null, location: '', startTime: '', endTime: '', regDeadline: '', capacity: 0,
  summary: '', content: '', coverFileId: null, showInBanner: false, bannerNotice: '', photoIds: [], articleIds: [],
})
const dates = [
  { key: 'startTime', label: '开始时间' }, { key: 'endTime', label: '结束时间' }, { key: 'regDeadline', label: '报名截止' },
] as const

function mergeSelected(current: ReviewOption[], selected: number[], next: ReviewOption[]) {
  return [...current.filter(item => selected.includes(item.id) && !next.some(n => n.id === item.id)), ...next]
}

let generation = 0
async function search(keyword: string) {
  const current = ++generation
  try {
    const next = await eventsApi.options(keyword)
    if (generation !== current) return
    options.value.photos = mergeSelected(options.value.photos, form.photoIds, next.photos)
    options.value.articles = mergeSelected(options.value.articles, form.articleIds, next.articles)
  } catch (e) {
    ElMessage.error(errorMessage(e))
  }
}

onMounted(async () => {
  try {
    categories.value = await eventsApi.categories()
    if (props.id !== null) {
      const data = await eventsApi.detail(props.id)
      const item = data.event
      Object.assign(form, {
        title: item.title, categoryId: item.categoryId, location: item.location ?? '',
        startTime: item.startTime, endTime: item.endTime, regDeadline: item.regDeadline,
        capacity: item.capacity, summary: item.summary ?? '', content: data.content,
        showInBanner: item.showInBanner, bannerNotice: data.bannerNotice ?? '',
        photoIds: data.photos.map(p => p.id), articleIds: data.articles.map(a => a.id),
      })
      cover.value = data.cover
      options.value = { photos: data.photos, articles: data.articles }
    }
    void search('')
    loading.value = false
  } catch (e) {
    ElMessage.error(errorMessage(e))
    emit('close')
  }
})

async function save() {
  if (saving.value || loading.value) return
  if (!form.title.trim() || !form.categoryId || !form.location.trim() || dates.some(d => !form[d.key])) {
    ElMessage.warning('请填写活动名称、分类、地点和三个时间')
    return
  }
  if (form.endTime <= form.startTime || form.regDeadline > form.endTime) {
    ElMessage.warning('结束时间须晚于开始时间，报名截止不能晚于结束时间')
    return
  }
  if (!Number.isInteger(form.capacity) || form.capacity < 0) {
    ElMessage.warning('请填写名额，0 表示不限')
    return
  }
  saving.value = true
  try {
    await eventsApi.save(props.id, { ...form, coverFileId: cover.value?.id ?? null })
    ElMessage.success(props.id === null ? '已保存草稿，上架后校友可见' : '活动已更新')
    emit('saved')
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <el-drawer :model-value="true" :title="id === null ? '新建活动' : '编辑活动'" size="min(640px, 100%)"
    :close-on-click-modal="false" @closed="emit('close')">
    <el-form v-loading="loading" label-position="top" :disabled="loading || saving" @submit.prevent="save">
      <el-form-item label="活动名称" required>
        <el-input v-model="form.title" maxlength="100" />
      </el-form-item>
      <div class="columns">
        <el-form-item label="分类" required>
          <el-select v-model="form.categoryId" placeholder="选择活动分类">
            <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" :disabled="c.status !== 'enabled'" />
          </el-select>
        </el-form-item>
        <el-form-item label="名额（0 表示不限）" required>
          <el-input-number v-model="form.capacity" :min="0" :max="2147483647" :precision="0" controls-position="right" />
        </el-form-item>
        <el-form-item v-for="date in dates" :key="date.key" :label="date.label" required>
          <el-date-picker v-model="form[date.key]" type="datetime" format="YYYY-MM-DD HH:mm"
            value-format="YYYY-MM-DDTHH:mm:ss" placeholder="选择日期与时间" />
        </el-form-item>
        <el-form-item label="活动地点" required>
          <el-input v-model="form.location" maxlength="200" />
        </el-form-item>
      </div>
      <el-form-item label="活动摘要"><el-input v-model="form.summary" maxlength="300" /></el-form-item>
      <el-form-item label="活动介绍">
        <el-input v-model="form.content" type="textarea" :rows="4" maxlength="50000" />
      </el-form-item>
      <el-form-item label="活动封面">
        <ImageUpload v-model="cover" biz-type="event_cover" :disabled="saving" />
        <el-button v-if="cover" link type="primary" @click="cover = null">移除封面</el-button>
      </el-form-item>
      <el-form-item label="显示在首页">
        <el-switch v-model="form.showInBanner" active-text="报名中时加入轮播" />
      </el-form-item>
      <el-form-item v-if="form.showInBanner" label="轮播文案">
        <el-input v-model="form.bannerNotice" maxlength="100" />
      </el-form-item>
      <el-form-item label="回顾照片">
        <el-select v-model="form.photoIds" multiple filterable remote :remote-method="search" placeholder="搜索上架照片">
          <el-option v-for="p in options.photos" :key="p.id" :label="p.title" :value="p.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="回顾文章">
        <el-select v-model="form.articleIds" multiple filterable remote :remote-method="search" placeholder="搜索上架文章">
          <el-option v-for="a in options.articles" :key="a.id" :label="a.title" :value="a.id" />
        </el-select>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button :disabled="saving" @click="emit('close')">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="loading" @click="save">
        {{ id === null ? '保存草稿' : '保存修改' }}
      </el-button>
    </template>
  </el-drawer>
</template>

<style scoped>
.columns { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0 18px; }
.columns :deep(.el-date-editor), .columns :deep(.el-input-number) { width: 100%; min-width: 0; }
@media (max-width: 680px) {
  .columns { grid-template-columns: minmax(0, 1fr); }
  .el-button, :deep(.el-input__wrapper), :deep(.el-select__wrapper) { min-height: 44px; }
}
</style>
