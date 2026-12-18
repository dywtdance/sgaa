<script setup lang="ts">
// 新建 / 编辑文章（SPEC 4.3、走查第八幕）：类型切换、标题、分类、作者、摘要、封面、公众号链接或富文本正文，
// 富文本可切到「排版预览」——预览由后端按保存、输出两次清洗后返回，与前台看到的一致。
// 切换类型时已输入的内容保留；公众号文章保存时后端丢弃正文。
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  AUTHOR_MAX,
  SUMMARY_MAX,
  TITLE_MAX,
  TYPE_LABELS,
  WECHAT_URL_ERROR,
  WECHAT_URL_PREFIX,
  articleApi,
  isWechatArticleUrl,
  type AdminArticleDetail,
  type ArticleSaveBody,
  type ArticleType,
} from '@/api/articles'
import { errorMessage } from '@/api/http'
import type { UploadedImage } from '@/api/images'
import type { CategoryItem } from '@/api/site'
import ImageUpload from '@/components/ImageUpload.vue'
import RichTextEditor from '@/components/RichTextEditor.vue'
import { useMediaQuery } from '@/composables/useMediaQuery'
import { useAuthStore } from '@/stores/auth'

const props = defineProps<{ articleId: number | null; categories: CategoryItem[] }>()
const open = defineModel<boolean>('open', { required: true })
const emit = defineEmits<{ saved: [article: AdminArticleDetail] }>()

const auth = useAuthStore()
const canPublish = computed(() => auth.can('article:publish'))
const narrow = useMediaQuery('(max-width: 680px)')

const formRef = ref<FormInstance>()
const loading = ref(false)
const saving = ref(false)
const loaded = ref<AdminArticleDetail | null>(null)
const mode = ref<'edit' | 'preview'>('edit')
const preview = reactive({ html: '', readMinutes: 0, loading: false, error: '' })

const form = reactive({
  type: 'rich' as ArticleType,
  title: '',
  categoryId: null as number | null,
  authorName: '',
  summary: '',
  cover: null as UploadedImage | null,
  wechatUrl: '',
  contentHtml: '',
})
let snapshot = ''

const rules: FormRules = {
  title: [
    { required: true, message: '请填写文章标题', trigger: 'blur' },
    { max: TITLE_MAX, message: `标题最多 ${TITLE_MAX} 个字`, trigger: 'blur' },
  ],
  categoryId: [{ required: true, message: '请选择分类', trigger: 'change' }],
  wechatUrl: [{
    trigger: 'blur',
    validator: (_rule, _value, callback) => {
      if (form.type === 'wechat' && !isWechatArticleUrl(form.wechatUrl)) callback(new Error(WECHAT_URL_ERROR))
      else callback()
    },
  }],
}

/** 可选分类：启用的；编辑旧文章时它原来的分类即使已停用也保留，便于原样保存 */
const categoryOptions = computed(() => props.categories.filter(
  (c) => c.status === 'enabled' || c.id === loaded.value?.categoryId,
))

const title = computed(() => {
  if (!props.articleId) return '新建文章'
  return loaded.value ? `编辑文章 · ${loaded.value.title}` : '编辑文章'
})
const published = computed(() => loaded.value?.status === 'published')

function body(): ArticleSaveBody {
  return {
    type: form.type,
    title: form.title.trim(),
    summary: form.summary.trim(),
    categoryId: form.categoryId,
    coverFileId: form.cover?.id ?? null,
    authorName: form.authorName.trim(),
    wechatUrl: form.wechatUrl.trim(),
    contentHtml: form.contentHtml,
  }
}

function fill(a: AdminArticleDetail | null) {
  loaded.value = a
  form.type = a?.type ?? 'rich'
  form.title = a?.title ?? ''
  form.categoryId = a?.categoryId ?? props.categories.find((c) => c.status === 'enabled')?.id ?? null
  form.authorName = a?.authorName ?? ''
  form.summary = a?.summary ?? ''
  form.cover = a?.cover ?? null
  form.wechatUrl = a?.wechatUrl ?? ''
  form.contentHtml = a?.contentHtml ?? ''
  mode.value = 'edit'
  snapshot = JSON.stringify(body())
  formRef.value?.clearValidate()
}

watch(open, async (isOpen) => {
  if (!isOpen) return
  if (!props.articleId) {
    fill(null)
    return
  }
  loading.value = true
  fill(null)
  try {
    fill(await articleApi.detail(props.articleId))
  } catch (e) {
    ElMessage.error(errorMessage(e))
    open.value = false
  } finally {
    loading.value = false
  }
}, { immediate: true })

watch(mode, async (m) => {
  if (m !== 'preview') return
  preview.loading = true
  preview.error = ''
  try {
    const r = await articleApi.preview(form.contentHtml)
    preview.html = r.html
    preview.readMinutes = r.readMinutes
  } catch (e) {
    preview.error = errorMessage(e)
  } finally {
    preview.loading = false
  }
})

async function beforeClose(done: () => void) {
  if (saving.value) return
  if (JSON.stringify(body()) !== snapshot) {
    const ok = await ElMessageBox.confirm('修改尚未保存，确定放弃吗？', '放弃修改', {
      type: 'warning',
      confirmButtonText: '放弃',
      cancelButtonText: '继续编辑',
    }).catch(() => false)
    if (!ok) return
  }
  done()
}

async function save(thenPublish: boolean) {
  if (!formRef.value || saving.value) return
  if (!(await formRef.value.validate().catch(() => false))) return
  if (form.type === 'rich' && !form.contentHtml.trim()) {
    ElMessage.error('请填写正文')
    return
  }
  saving.value = true
  try {
    let saved = props.articleId
      ? await articleApi.update(props.articleId, body())
      : await articleApi.create(body())
    if (thenPublish && saved.status !== 'published') saved = await articleApi.publish(saved.id)
    ElMessage.success(thenPublish ? '已保存并上架' : saved.status === 'published' ? '修改已保存，前台同步更新' : '已保存，文章未上架')
    snapshot = JSON.stringify(body())
    emit('saved', saved)
    open.value = false
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <el-drawer v-model="open" :title="title" :size="narrow ? '100%' : 'min(960px, 100vw)'" :before-close="beforeClose"
    :close-on-click-modal="false" destroy-on-close class="article-editor">
    <div v-loading="loading" class="editor-body">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent>
        <el-form-item label="文章类型">
          <el-radio-group v-model="form.type">
            <el-radio-button v-for="(text, value) in TYPE_LABELS" :key="value" :value="value">{{ text }}</el-radio-button>
          </el-radio-group>
        </el-form-item>

        <el-form-item label="标题" prop="title">
          <el-input v-model="form.title" :maxlength="TITLE_MAX" show-word-limit placeholder="文章标题" />
        </el-form-item>

        <div class="two-col">
          <el-form-item label="分类" prop="categoryId">
            <el-select v-model="form.categoryId" placeholder="请选择分类" style="width: 100%">
              <el-option v-for="c in categoryOptions" :key="c.id" :value="c.id"
                :label="c.status === 'enabled' ? c.name : `${c.name}（已停用）`" />
            </el-select>
            <p v-if="!categoryOptions.length" class="field-hint">还没有启用的文章分类，请先在「分类管理」里新建。</p>
          </el-form-item>
          <el-form-item label="作者（选填）">
            <el-input v-model="form.authorName" :maxlength="AUTHOR_MAX" placeholder="如：秘书处、校友记者团" />
          </el-form-item>
        </div>

        <el-form-item label="摘要（选填）">
          <el-input v-model="form.summary" type="textarea" :rows="3" :maxlength="SUMMARY_MAX" show-word-limit
            :placeholder="form.type === 'rich' ? '显示在文章卡片和分享卡片上；留空时自动截取正文开头' : '显示在落地页和文章卡片上，建议填写'" />
        </el-form-item>

        <el-form-item label="封面（选填，建议 16:9）">
          <div class="cover">
            <ImageUpload v-model="form.cover" biz-type="article_cover" />
            <el-button v-if="form.cover" link type="danger" @click="form.cover = null">移除封面</el-button>
          </div>
        </el-form-item>

        <el-form-item v-if="form.type === 'wechat'" label="公众号文章链接" prop="wechatUrl" required>
          <el-input v-model="form.wechatUrl" :placeholder="`${WECHAT_URL_PREFIX}s/…`" inputmode="url" />
          <p class="field-hint">前台落地页展示封面、摘要和「前往公众号阅读原文」按钮；点赞、收藏、评论留在本站。</p>
        </el-form-item>

        <el-form-item v-else label="正文" required class="content-item">
          <template #label>
            <span class="content-label">
              <span>正文</span>
              <el-radio-group v-model="mode" size="small" aria-label="编辑或预览">
                <el-radio-button value="edit">编辑</el-radio-button>
                <el-radio-button value="preview">排版预览</el-radio-button>
              </el-radio-group>
            </span>
          </template>
          <RichTextEditor v-show="mode === 'edit'" v-model="form.contentHtml" label="文章正文" />
          <div v-if="mode === 'preview'" v-loading="preview.loading" class="preview" aria-live="polite">
            <p v-if="preview.error" class="preview__error" role="alert">{{ preview.error }}</p>
            <article v-else class="preview__page">
              <p class="preview__kicker">{{ categoryOptions.find((c) => c.id === form.categoryId)?.name }}</p>
              <h1 class="preview__title">{{ form.title || '（未填写标题）' }}</h1>
              <p class="preview__meta">
                <span v-if="form.authorName.trim()">{{ form.authorName.trim() }}</span>
                <span>约 {{ preview.readMinutes }} 分钟读完</span>
              </p>
              <!-- 后端清洗后的结果，与前台一致 -->
              <div class="preview__content" v-html="preview.html" />
            </article>
          </div>
        </el-form-item>
      </el-form>
    </div>

    <template #footer>
      <div class="editor-footer">
        <span v-if="published" class="muted footer-note">文章已上架，保存后前台立即更新</span>
        <el-button @click="beforeClose(() => (open = false))">取消</el-button>
        <el-button :type="canPublish && !published ? 'default' : 'primary'" :loading="saving" @click="save(false)">
          {{ published ? '保存修改' : '保存草稿' }}
        </el-button>
        <el-button v-if="canPublish && !published" type="primary" :loading="saving" @click="save(true)">
          保存并上架
        </el-button>
      </div>
    </template>
  </el-drawer>
</template>

<style scoped>
.editor-body {
  min-height: 200px;
}

.two-col {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 var(--space-4);
}

.field-hint {
  margin: var(--space-1) 0 0;
  color: var(--text-muted);
  font-size: var(--fs-xs);
  line-height: 1.6;
}

.cover {
  display: grid;
  justify-items: start;
  gap: var(--space-2);
  width: 100%;
}

.content-item :deep(.el-form-item__label) {
  width: 100%;
}

.content-label {
  display: inline-flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  width: calc(100% - 12px);
}

.editor-footer {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: var(--space-2);
}

.editor-footer .el-button + .el-button {
  margin-left: 0;
}

.footer-note {
  margin-right: auto;
  font-size: var(--fs-xs);
}

/* 排版预览：数值与前台 web 的阅读样式一致（docs/spec/DESIGN.md 3.2、web 文章详情页） */
.preview {
  width: 100%;
  min-height: 320px;
  padding: 24px 16px;
  border: 1px solid var(--border-strong);
  border-radius: var(--radius-md);
  background: #f6f4ef;
}

.preview__error {
  margin: 0;
  color: var(--accent);
}

.preview__page {
  max-width: 720px;
  margin: 0 auto;
  color: #1c1917;
  font-family: -apple-system, BlinkMacSystemFont, "PingFang SC", "Noto Sans SC", "Microsoft YaHei", system-ui, sans-serif;
  overflow-wrap: anywhere;
}

.preview__kicker {
  margin: 0 0 8px;
  color: #8a581c;
  font-size: 14px;
  font-weight: 600;
  line-height: 1.5;
}

.preview__title {
  margin: 0;
  font: 700 24px/1.4 "Noto Serif SC", "Source Han Serif SC", "Songti SC", STSong, SimSun, serif;
}

.preview__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 12px;
  margin: 12px 0 24px;
  color: #625b54;
  font-size: 14px;
  line-height: 1.5;
}

.preview__content {
  font-size: 17px;
  line-height: 1.75;
}

.preview__content :deep(h2) {
  margin: 1.6em 0 .6em;
  font: 700 20px/1.45 "Noto Serif SC", "Source Han Serif SC", "Songti SC", STSong, SimSun, serif;
}

.preview__content :deep(h3) {
  margin: 1.4em 0 .5em;
  font-size: 17px;
  font-weight: 700;
  line-height: 1.5;
}

.preview__content :deep(p) {
  margin: 0 0 1em;
}

.preview__content :deep(blockquote) {
  margin: 1.2em 0;
  padding: 4px 0 4px 16px;
  border-left: 3px solid #b3361f;
  color: #46403a;
}

.preview__content :deep(ul), .preview__content :deep(ol) {
  margin: 0 0 1em;
  padding-left: 1.4em;
}

.preview__content :deep(ul) {
  list-style: disc;
}

.preview__content :deep(ol) {
  list-style: decimal;
}

.preview__content :deep(hr) {
  margin: 2em auto;
  width: 40%;
  border: 0;
  border-top: 1px solid #d9d2c6;
}

.preview__content :deep(img) {
  display: block;
  max-width: 100%;
  height: auto;
  margin: 1.2em auto .4em;
  border-radius: 12px;
}

.preview__content :deep(a) {
  color: #b3361f;
}

@media (max-width: 680px) {
  .two-col {
    grid-template-columns: minmax(0, 1fr);
  }

  .editor-footer .el-button {
    flex: 1;
    min-height: 44px;
  }

  .footer-note {
    flex-basis: 100%;
  }
}
</style>
