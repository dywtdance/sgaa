<script setup lang="ts">
// 文章富文本编辑器（SPEC 4.3）：H2、H3、正文、加粗、斜体、下划线、引用、无序 / 有序列表、分隔线、插入图片。
// 基于 Tiptap：编辑器只认识上面这些节点，粘贴进来的其他标签、样式和事件属性在编辑器里就被丢掉；
// 后端保存前、输出前仍按白名单各清洗一次（AGENTS.md 3.1），编辑器只是第一道。
// 图片必须先上传（用途 article_content），不接受粘贴的 data: 内嵌图片。
import { onBeforeUnmount, ref, watch } from 'vue'
import { EditorContent, useEditor } from '@tiptap/vue-3'
import StarterKit from '@tiptap/starter-kit'
import Image from '@tiptap/extension-image'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, errorMessage } from '@/api/http'
import { uploadImage } from '@/api/images'

const props = defineProps<{ disabled?: boolean; label?: string }>()
const html = defineModel<string>({ required: true })
const fileInput = ref<HTMLInputElement>()
const uploading = ref(false)

const editor = useEditor({
  content: html.value,
  editable: !props.disabled,
  extensions: [
    StarterKit.configure({
      heading: { levels: [2, 3] },
      code: false,
      codeBlock: false,
      strike: false,
      link: {
        openOnClick: false,
        autolink: true,
        defaultProtocol: 'https',
        protocols: ['http', 'https'],
        isAllowedUri: (url, ctx) => /^(https?:\/\/|\/)/i.test(url) && ctx.defaultValidate(url),
      },
    }),
    Image.configure({ inline: false, allowBase64: false }),
  ],
  editorProps: {
    attributes: {
      class: 'rte__content',
      role: 'textbox',
      'aria-multiline': 'true',
      'aria-label': props.label ?? '正文',
    },
  },
  onUpdate: ({ editor: e }) => {
    html.value = e.isEmpty ? '' : e.getHTML()
  },
})

watch(html, (value) => {
  const e = editor.value
  if (!e) return
  const current = e.isEmpty ? '' : e.getHTML()
  if (value !== current) e.commands.setContent(value || '', { emitUpdate: false })
})

watch(() => props.disabled, (disabled) => editor.value?.setEditable(!disabled))

onBeforeUnmount(() => editor.value?.destroy())

type Block = 'paragraph' | 'h2' | 'h3'

function currentBlock(): Block {
  const e = editor.value
  if (e?.isActive('heading', { level: 2 })) return 'h2'
  if (e?.isActive('heading', { level: 3 })) return 'h3'
  return 'paragraph'
}

function setBlock(value: Block) {
  const chain = editor.value?.chain().focus()
  if (!chain) return
  if (value === 'paragraph') chain.setParagraph().run()
  else chain.setHeading({ level: value === 'h2' ? 2 : 3 }).run()
}

async function insertImage() {
  const file = fileInput.value?.files?.[0]
  if (!file || !editor.value) return
  fileInput.value!.value = ''
  if (file.size === 0 || file.size > 10 * 1024 * 1024) {
    ElMessage.error(file.size ? '图片超过 10 MB，请压缩后重试' : '文件为空，请重新选择图片')
    return
  }
  if (!/\.(jpe?g|png|gif|webp)$/i.test(file.name)) {
    ElMessage.error('不支持这种文件，请选择 JPEG、PNG、GIF 或 WebP 图片')
    return
  }
  uploading.value = true
  try {
    const saved = await uploadImage('article_content', file)
    const alt = await ElMessageBox.prompt('简要描述图片内容，供读屏软件朗读；可留空。', '图片说明', {
      confirmButtonText: '插入',
      cancelButtonText: '不填写',
      inputPlaceholder: '如：返校日合影',
      inputValidator: (v) => (v ?? '').length <= 100 || '最多 100 个字',
      distinguishCancelAndClose: false,
    }).then((r) => r.value?.trim() ?? '').catch(() => '')
    editor.value.chain().focus().setImage({ src: saved.url, alt }).run()
  } catch (e) {
    ElMessage.error(e instanceof ApiError && e.status === 413 ? '图片过大，请压缩后重试' : errorMessage(e))
  } finally {
    uploading.value = false
  }
}
</script>

<template>
  <div class="rte" :class="{ 'rte--disabled': disabled }">
    <div v-if="editor" class="rte__toolbar" role="toolbar" :aria-label="`${label ?? '正文'}格式`">
      <select class="rte__block" aria-label="段落格式" :value="currentBlock()" :disabled="disabled"
        @change="setBlock(($event.target as HTMLSelectElement).value as Block)">
        <option value="paragraph">正文</option>
        <option value="h2">标题 H2</option>
        <option value="h3">小标题 H3</option>
      </select>
      <span class="rte__sep" aria-hidden="true" />
      <button type="button" class="rte__btn rte__btn--bold" title="加粗（Ctrl+B）" aria-label="加粗"
        :aria-pressed="editor.isActive('bold')" :disabled="disabled"
        @click="editor.chain().focus().toggleBold().run()">B</button>
      <button type="button" class="rte__btn rte__btn--italic" title="斜体（Ctrl+I）" aria-label="斜体"
        :aria-pressed="editor.isActive('italic')" :disabled="disabled"
        @click="editor.chain().focus().toggleItalic().run()">I</button>
      <button type="button" class="rte__btn rte__btn--underline" title="下划线（Ctrl+U）" aria-label="下划线"
        :aria-pressed="editor.isActive('underline')" :disabled="disabled"
        @click="editor.chain().focus().toggleUnderline().run()">U</button>
      <span class="rte__sep" aria-hidden="true" />
      <button type="button" class="rte__btn" :aria-pressed="editor.isActive('blockquote')" :disabled="disabled"
        @click="editor.chain().focus().toggleBlockquote().run()">引用</button>
      <button type="button" class="rte__btn" :aria-pressed="editor.isActive('bulletList')" :disabled="disabled"
        @click="editor.chain().focus().toggleBulletList().run()">无序列表</button>
      <button type="button" class="rte__btn" :aria-pressed="editor.isActive('orderedList')" :disabled="disabled"
        @click="editor.chain().focus().toggleOrderedList().run()">有序列表</button>
      <button type="button" class="rte__btn" :disabled="disabled"
        @click="editor.chain().focus().setHorizontalRule().run()">分隔线</button>
      <button type="button" class="rte__btn" :disabled="disabled || uploading" @click="fileInput?.click()">
        {{ uploading ? '正在上传…' : '插入图片' }}
      </button>
      <span class="rte__sep" aria-hidden="true" />
      <button type="button" class="rte__btn" title="撤销（Ctrl+Z）" :disabled="disabled || !editor.can().undo()"
        @click="editor.chain().focus().undo().run()">撤销</button>
      <button type="button" class="rte__btn" title="重做（Ctrl+Shift+Z）" :disabled="disabled || !editor.can().redo()"
        @click="editor.chain().focus().redo().run()">重做</button>
      <input ref="fileInput" type="file" hidden accept="image/jpeg,image/png,image/gif,image/webp"
        @change="insertImage" />
    </div>
    <EditorContent :editor="editor" class="rte__body" />
  </div>
</template>

<style scoped>
.rte {
  width: 100%;
  min-width: 0;
  border: 1px solid var(--line2);
  border-radius: var(--r-md);
  background: var(--paper);
  transition: border-color 0.18s var(--ease-out), box-shadow 0.18s var(--ease-out);
}

.rte:focus-within {
  border-color: var(--accent);
  box-shadow: 0 0 0 3px var(--accent-ring);
}

.rte__toolbar {
  position: sticky;
  top: 0;
  z-index: 1;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px;
  padding: 6px 8px;
  border-bottom: 1px solid var(--line);
  border-radius: var(--r-md) var(--r-md) 0 0;
  background: #f6f1e8;
}

.rte__block {
  height: 34px;
  padding: 0 8px;
  border: 1px solid var(--line2);
  border-radius: 8px;
  background: var(--paper);
  color: var(--ink);
  font: inherit;
  font-size: var(--fs-sm);
  cursor: pointer;
}

.rte__block:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 1px;
}

.rte__sep {
  width: 1px;
  height: 20px;
  margin: 0 4px;
  background: var(--line2);
}

.rte__btn {
  min-width: 34px;
  height: 34px;
  padding: 0 10px;
  border: 1px solid transparent;
  border-radius: 8px;
  background: none;
  color: var(--ink2);
  font: inherit;
  font-size: var(--fs-sm);
  cursor: pointer;
  transition: background-color 0.15s var(--ease-out), color 0.15s var(--ease-out), border-color 0.15s var(--ease-out);
}

.rte__btn:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 1px;
}

.rte__btn--bold {
  font-weight: 700;
}

.rte__btn--italic {
  font-style: italic;
  font-family: var(--serif);
}

.rte__btn--underline {
  text-decoration: underline;
  text-underline-offset: 3px;
}

.rte__btn[aria-pressed="true"] {
  border-color: #ebc9bd;
  background: var(--accent-soft);
  color: var(--accent);
  font-weight: 600;
}

.rte__btn:disabled {
  color: var(--muted);
  cursor: not-allowed;
  opacity: .55;
}

@media (hover: hover) {
  .rte__btn:not(:disabled):not([aria-pressed="true"]):hover {
    background: #ede5d8;
    color: var(--ink);
  }
}

.rte__body :deep(.rte__content) {
  min-height: 320px;
  max-height: 60vh;
  padding: 18px 22px;
  overflow-y: auto;
  outline: none;
  background: #fffefb;
  border-radius: 0 0 var(--r-md) var(--r-md);
  color: var(--ink);
  font-size: 16px;
  line-height: 1.75;
  overflow-wrap: anywhere;
}

.rte__body :deep(.rte__content > *:first-child) {
  margin-top: 0;
}

.rte__body :deep(h2) {
  margin: 1.4em 0 .5em;
  font-family: var(--serif);
  font-size: 20px;
  line-height: 1.45;
}

.rte__body :deep(h3) {
  margin: 1.2em 0 .4em;
  font-family: var(--serif);
  font-size: 17px;
  line-height: 1.5;
}

.rte__body :deep(p) {
  margin: 0 0 .8em;
}

.rte__body :deep(blockquote) {
  margin: 1em 0;
  padding: 2px 0 2px 14px;
  border-left: 3px solid var(--accent);
  background: #fbf6ef;
  color: var(--ink2);
}

.rte__body :deep(ul), .rte__body :deep(ol) {
  padding-left: 1.4em;
}

.rte__body :deep(ul) {
  list-style: disc;
}

.rte__body :deep(ol) {
  list-style: decimal;
}

.rte__body :deep(hr) {
  margin: 1.6em auto;
  width: 40%;
  border: 0;
  border-top: 1px solid var(--border-strong);
}

.rte__body :deep(img) {
  display: block;
  max-width: 100%;
  height: auto;
  margin: 1em auto;
  border-radius: 8px;
}

.rte__body :deep(img.ProseMirror-selectednode) {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}

.rte__body :deep(a) {
  color: var(--accent);
}

.rte--disabled .rte__body :deep(.rte__content) {
  background: #f8f4ed;
  color: var(--text-secondary);
}

@media (max-width: 680px) {
  .rte__btn, .rte__block {
    min-height: 44px;
  }

  .rte__body :deep(.rte__content) {
    padding: 12px 14px;
  }
}
</style>
