<script setup lang="ts">
import { ref, useId } from 'vue'
import { ElButton, ElIcon } from 'element-plus'
import { Picture, Upload, WarningFilled } from '@element-plus/icons-vue'
import { ApiError, errorMessage } from '@/api/http'
import { uploadImage, type ImagePurpose, type UploadedImage } from '@/api/images'

const props = defineProps<{ bizType: ImagePurpose; disabled?: boolean }>()
// 表单提交时只引用 image.id。替换成功前保留原选择，不删除可能被其他内容引用的文件。
const image = defineModel<UploadedImage | null>()
const input = ref<HTMLInputElement>()
const hint = useId()
const busy = ref(false)
const error = ref('')
const previewFailed = ref(false)

async function choose() {
  const file = input.value?.files?.[0]
  if (!file || busy.value || props.disabled) return
  input.value!.value = '' // 失败后允许选择同一个文件重试
  error.value = ''
  if (file.size === 0 || file.size > 10 * 1024 * 1024) {
    error.value = file.size ? '图片超过 10 MB，请压缩后重试。' : '文件为空，请重新选择图片。'
    return
  }
  if (!/\.(jpe?g|png|gif|webp)$/i.test(file.name)) {
    error.value = '不支持这种文件，请选择 JPEG、PNG、GIF 或 WebP 图片。'
    return
  }
  busy.value = true
  try {
    const saved = await uploadImage(props.bizType, file)
    previewFailed.value = false
    image.value = saved
  } catch (e) {
    error.value = e instanceof ApiError && e.status === 413 ? '图片过大，请压缩后重试。' : errorMessage(e)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="image-upload" :aria-busy="busy">
    <input ref="input" type="file" hidden accept="image/jpeg,image/png,image/gif,image/webp"
      :disabled="busy || disabled" @change="choose" />
    <div v-if="image" :key="image.id" class="preview">
      <img :src="image.thumbUrl" alt="已上传图片的缩略图" @error="previewFailed = true" @load="previewFailed = false" />
      <div class="meta">
        <span>{{ image.mimeType.split('/')[1]?.toUpperCase() }} · {{ image.width }} × {{ image.height }} px</span>
        <a :href="image.url" target="_blank" rel="noopener noreferrer">查看原图</a>
      </div>
      <p v-if="previewFailed" role="alert">缩略图加载失败，请打开原图检查文件。</p>
    </div>
    <div v-else class="empty">
      <ElIcon :size="36" aria-hidden="true"><Picture /></ElIcon>
      选择图片后自动上传
    </div>
    <div class="actions">
      <ElButton type="primary" :icon="Upload" :loading="busy" :disabled="disabled" :aria-describedby="hint"
        @click="input?.click()">
        {{ busy ? '正在上传' : image ? '替换图片' : '选择图片' }}
      </ElButton>
      <span :id="hint">JPEG、PNG、GIF 或 WebP，最大 10&nbsp;MB</span>
    </div>
    <p v-if="error" role="alert" class="failure">
      <ElIcon aria-hidden="true"><WarningFilled /></ElIcon>
      <span>{{ image ? '替换失败，原图已保留。' : '上传失败。' }}{{ error }}</span>
    </p>
    <span class="visually-hidden" role="status">{{ !busy && image && !error ? '图片已上传' : '' }}</span>
  </div>
</template>

<style scoped>
.image-upload {
  --el-color-primary: #b3361f;
  --el-color-primary-light-3: #972c18;
  --el-color-primary-dark-2: #972c18;
  max-width: 640px;
  width: 100%;
  min-width: 0;
  color: #46403a;
  font: var(--fs-sm)/1.7 var(--font-sans);
  overflow-wrap: anywhere;
}

.preview, .empty {
  background: #f6f4ef;
  border: 1px solid #d9d2c6;
  border-radius: 16px;
  overflow: hidden;
}

.preview img {
  display: block;
  width: 100%;
  max-height: 320px;
  object-fit: contain;
}

.empty {
  display: grid;
  justify-items: center;
  align-content: center;
  gap: var(--space-2);
  min-height: 160px;
  border-style: dashed;
}

.actions, .meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 16px;
}

.meta {
  justify-content: space-between;
  padding: 4px var(--space-4);
  font-size: var(--fs-xs);
  background: var(--bg-surface);
}

.meta a {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  color: var(--el-color-primary);
  font-weight: 600;
}

.actions {
  margin-top: var(--space-4);
}

.actions .el-button {
  min-height: 44px;
  border-radius: 12px;
  font-size: var(--fs-base);
  transition: background-color .2s, border-color .2s;
}

.image-upload :focus-visible {
  outline: 2px solid var(--el-color-primary);
  outline-offset: 3px;
}

.failure {
  display: flex;
  align-items: baseline;
  gap: var(--space-2);
  margin: var(--space-3) 0 0;
  background: #f7e9e4;
  padding: var(--space-3);
  color: #972c18;
  border-radius: 12px;
}

@media (max-width: 680px) {
  .actions .el-button {
    width: 100%;
  }
}

@media (prefers-reduced-motion: reduce) {
  .actions .el-button {
    transition: none;
  }

  .actions :deep(.is-loading) {
    animation: none;
  }
}
</style>
