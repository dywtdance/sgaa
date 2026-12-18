<script setup lang="ts">
import { nextTick, ref, watch } from 'vue'
import { Icon, Popup } from 'vant'

defineProps<{ title: string }>()
const show = defineModel<boolean>('show', { required: true })
const close = ref<HTMLButtonElement>()
const offset = ref(0)
const height = ref('85vh')
// 只有在顶栏内开始的触摸才算下滑关闭；为 null 表示没有对应的 touchstart。
let startY: number | null = null
let opener: HTMLElement | null = null
let scroll = 0
let currentUrl = ''

function adjust() {
  const viewport = window.visualViewport
  if (!viewport) return
  offset.value = Math.max(0, window.innerHeight - viewport.height - viewport.offsetTop)
  height.value = viewport.height * .85 + 'px'
}

watch(show, (open, _, cleanup) => {
  if (!open) return
  opener = document.activeElement as HTMLElement
  scroll = window.scrollY
  currentUrl = location.href
  adjust()
  window.visualViewport?.addEventListener('resize', adjust)
  window.visualViewport?.addEventListener('scroll', adjust)
  cleanup(() => {
    window.visualViewport?.removeEventListener('resize', adjust)
    window.visualViewport?.removeEventListener('scroll', adjust)
  })
}, { immediate: true })

function focusClose() {
  nextTick(() => close.value?.focus({ preventScroll: true }))
}

function restore() {
  // 通过面板导航到其他页面时，保留路由自己的滚动位置。
  if (show.value || !opener?.isConnected || currentUrl !== location.href) return
  window.scrollTo(0, scroll)
  opener.focus({ preventScroll: true })
}

function onTouchStart(event: TouchEvent) {
  startY = event.touches[0]?.clientY ?? null
}

function onTouchEnd(event: TouchEvent) {
  const begin = startY
  startY = null
  const end = event.changedTouches[0]?.clientY
  if (begin === null || end === undefined) return
  if (end - begin >= 50) show.value = false
}

function onKey(event: KeyboardEvent) {
  if (event.key === 'Escape') show.value = false
  if (event.key !== 'Tab') return
  const items = (event.currentTarget as HTMLElement)
    .querySelectorAll<HTMLElement>('button, a[href], input, select, textarea, [tabindex="0"]')
  const focusable = Array.from(items).filter(el => !el.matches(':disabled') && el.getClientRects().length)
  const first = focusable[0]
  const last = focusable.at(-1)
  if (document.activeElement === (event.shiftKey ? first : last)) {
    event.preventDefault()
    const next = event.shiftKey ? last : first
    next?.focus()
  }
}
</script>

<template>
  <Popup v-model:show="show" position="bottom" teleport="body" class="sheet"
    :style="{ bottom: offset + 'px', maxHeight: height }" lock-scroll
    :aria-label="title" aria-modal="true" :tabindex="-1" @keydown="onKey"
    @open="focusClose" @closed="restore">
    <header class="sheet__header"
      @touchstart.passive="onTouchStart" @touchend.passive="onTouchEnd" @touchcancel.passive="startY = null">
      <h2>{{ title }}</h2>
      <button ref="close" type="button" class="icon-button" aria-label="关闭" @click="show = false">
        <Icon name="cross" aria-hidden="true" />
      </button>
    </header>
    <div class="sheet__body"><slot /></div>
    <footer v-if="$slots.footer"><slot name="footer" /></footer>
  </Popup>
</template>

<style scoped>
.sheet {
  display: flex;
  flex-direction: column;
  max-width: 600px;
  right: 0;
  margin-inline: auto;
  padding-bottom: calc(16px + env(safe-area-inset-bottom));
  border-radius: var(--r-lg) var(--r-lg) 0 0;
  background: var(--paper);
  overflow: hidden;
  transition-property: transform;
}

.sheet__header {
  position: relative;
  padding: 16px 56px 12px;
  text-align: center;
  touch-action: none;
}

.sheet__header::before {
  content: "";
  position: absolute;
  inset: 8px 0 auto;
  width: 36px;
  height: 4px;
  margin: auto;
  border-radius: 2px;
  background: var(--line2);
}

.sheet__header h2 {
  margin: 0;
  font-size: var(--fs-md);
  overflow-wrap: anywhere;
}

.sheet__header button {
  position: absolute;
  top: 8px;
  right: 8px;
}

.sheet__body {
  padding: 6px var(--gutter);
  overflow-y: auto;
  overscroll-behavior: contain;
}

.sheet__body :deep(input) {
  min-height: 44px;
}

footer {
  padding: 12px var(--gutter) 0;
}
</style>
