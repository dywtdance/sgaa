<script setup lang="ts">
import { Icon } from 'vant'
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import type { PublicPhoto } from '@/api/photos'

const props = defineProps<{
  open: boolean
  photos: (Pick<PublicPhoto, 'id' | 'title' | 'url'> & Partial<Pick<PublicPhoto,
    'categoryName' | 'takenDate' | 'location' | 'description'>>)[]
  index: number
}>()

const emit = defineEmits<{
  close: []
  'update:index': [index: number]
}>()

const EDGE_GUARD_PX = 24
const SWIPE_THRESHOLD_PX = 48

const closeBtn = ref<HTMLButtonElement | null>(null)
const dialogEl = ref<HTMLElement | null>(null)
const dragOffsetX = ref(0)
const isDragging = ref(false)
const imageReady = ref(false)

let touchStartX = 0
let touchStartY = 0
let swipeActive = false
let horizontalLock: boolean | null = null
let previousFocus: HTMLElement | null = null
let prevHtmlOverflow = ''
let prevBodyOverflow = ''

const current = computed(() => props.photos[props.index] ?? null)
const hasPrev = computed(() => props.index > 0)
const hasNext = computed(() => props.index < props.photos.length - 1)

const metaLine = computed(() => {
  const item = current.value
  if (!item) return ''
  return [item.categoryName, item.takenDate, item.location].filter(Boolean).join(' · ')
})

const imageTransform = computed(() => {
  if (!dragOffsetX.value) return undefined
  return { transform: `translate3d(${dragOffsetX.value}px, 0, 0)` }
})

function goPrev() {
  if (hasPrev.value) {
    emit('update:index', props.index - 1)
  }
}

function goNext() {
  if (hasNext.value) {
    emit('update:index', props.index + 1)
  }
}

function close() {
  emit('close')
}

/** Tab / Shift+Tab 在弹窗内循环，焦点不跑到被遮住的页面上（aria-modal）。 */
function trapFocus(e: KeyboardEvent) {
  const root = dialogEl.value
  if (!root) return
  const focusable = Array.from(
    root.querySelectorAll<HTMLElement>('button, a[href], input, select, textarea, [tabindex]:not([tabindex="-1"])'),
  ).filter((el) => !el.matches(':disabled') && el.getClientRects().length > 0)
  const first = focusable[0]
  const last = focusable.at(-1)
  if (!first || !last) {
    e.preventDefault()
    return
  }
  const active = document.activeElement
  const outside = !(active instanceof Node) || !root.contains(active)
  if (e.shiftKey && (outside || active === first)) {
    e.preventDefault()
    last.focus()
  } else if (!e.shiftKey && (outside || active === last)) {
    e.preventDefault()
    first.focus()
  }
}

function onKeydown(e: KeyboardEvent) {
  if (!props.open) return
  if (e.key === 'Tab') {
    trapFocus(e)
  } else if (e.key === 'Escape') {
    e.preventDefault()
    close()
  } else if (e.key === 'ArrowLeft') {
    e.preventDefault()
    goPrev()
  } else if (e.key === 'ArrowRight') {
    e.preventDefault()
    goNext()
  }
}

function onTouchStart(e: TouchEvent) {
  if (e.touches.length !== 1) return
  const t = e.touches[0]
  if (!t) return
  // 两侧各保留 24px 边缘区域，不拦截系统返回手势（docs/spec/design/mobile/README.md 5.6）
  if (t.clientX < EDGE_GUARD_PX || t.clientX > window.innerWidth - EDGE_GUARD_PX) {
    swipeActive = false
    return
  }
  swipeActive = true
  horizontalLock = null
  touchStartX = t.clientX
  touchStartY = t.clientY
  dragOffsetX.value = 0
  isDragging.value = true
}

function onTouchMove(e: TouchEvent) {
  if (!swipeActive || e.touches.length !== 1) return
  const t = e.touches[0]
  if (!t) return
  const dx = t.clientX - touchStartX
  const dy = t.clientY - touchStartY
  if (horizontalLock === null && (Math.abs(dx) > 8 || Math.abs(dy) > 8)) {
    horizontalLock = Math.abs(dx) > Math.abs(dy) * 1.15
  }
  if (!horizontalLock) return
  e.preventDefault()
  const atEdge = (dx > 0 && !hasPrev.value) || (dx < 0 && !hasNext.value)
  dragOffsetX.value = atEdge ? dx * 0.25 : dx * 0.65
}

function onTouchEnd() {
  if (!swipeActive) return
  const dx = dragOffsetX.value
  swipeActive = false
  isDragging.value = false
  dragOffsetX.value = 0
  if (!horizontalLock) return
  if (dx >= SWIPE_THRESHOLD_PX && hasPrev.value) {
    goPrev()
  } else if (dx <= -SWIPE_THRESHOLD_PX && hasNext.value) {
    goNext()
  }
}

function lockScroll() {
  prevHtmlOverflow = document.documentElement.style.overflow
  prevBodyOverflow = document.body.style.overflow
  document.documentElement.style.overflow = 'hidden'
  document.body.style.overflow = 'hidden'
}

function unlockScroll() {
  document.documentElement.style.overflow = prevHtmlOverflow
  document.body.style.overflow = prevBodyOverflow
}

watch(
  () => current.value?.url,
  () => {
    imageReady.value = false
  },
)

watch(
  () => props.open,
  async (opened) => {
    if (opened) {
      previousFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null
      lockScroll()
      window.addEventListener('keydown', onKeydown)
      await nextTick()
      closeBtn.value?.focus()
    } else {
      window.removeEventListener('keydown', onKeydown)
      unlockScroll()
      dragOffsetX.value = 0
      isDragging.value = false
      previousFocus?.focus()
      previousFocus = null
    }
  },
)

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown)
  if (props.open) unlockScroll()
})
</script>

<template>
  <Teleport to="body">
    <div
      v-if="open && current"
      ref="dialogEl"
      class="lightbox"
      role="dialog"
      aria-modal="true"
      :aria-label="current.title"
      @click.self="close"
    >
      <header class="lightbox__top">
        <span class="lightbox__counter" aria-live="polite">
          {{ index + 1 }} / {{ photos.length }}
        </span>
        <button
          ref="closeBtn"
          type="button"
          class="lightbox__btn lightbox__close"
          aria-label="关闭大图"
          @click="close"
        >
          <Icon name="cross" aria-hidden="true" />
        </button>
      </header>

      <div
        class="lightbox__stage"
        @click.self="close"
        @touchstart.passive="onTouchStart"
        @touchmove="onTouchMove"
        @touchend="onTouchEnd"
        @touchcancel="onTouchEnd"
      >
        <button
          type="button"
          class="lightbox__nav lightbox__nav--prev"
          :disabled="!hasPrev"
          aria-label="上一张"
          @click="goPrev"
        >
          <Icon name="arrow-left" aria-hidden="true" />
        </button>

        <figure class="lightbox__figure" @click.self="close">
          <img
            :key="current.id"
            :src="current.url"
            :alt="current.title"
            class="lightbox__img"
            :class="{ 'lightbox__img--dragging': isDragging, 'lightbox__img--ready': imageReady }"
            :style="imageTransform"
            decoding="async"
            @load="imageReady = true"
          />
        </figure>

        <button
          type="button"
          class="lightbox__nav lightbox__nav--next"
          :disabled="!hasNext"
          aria-label="下一张"
          @click="goNext"
        >
          <Icon name="arrow" aria-hidden="true" />
        </button>
      </div>

      <footer class="lightbox__caption">
        <div class="lightbox__caption-inner">
          <h2 class="lightbox__title">{{ current.title }}</h2>
          <p v-if="metaLine" class="lightbox__meta">{{ metaLine }}</p>
          <p v-if="current.description" class="lightbox__desc">{{ current.description }}</p>
        </div>
      </footer>
    </div>
  </Teleport>
</template>

<style scoped>
.lightbox {
  position: fixed;
  inset: 0;
  z-index: 2000;
  display: grid;
  grid-template-rows: auto 1fr auto;
  background: #0c0b0a;
  color: #f6f4ef;
  padding-top: env(safe-area-inset-top, 0px);
  padding-bottom: env(safe-area-inset-bottom, 0px);
  overscroll-behavior: contain;
}

.lightbox__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 12px 4px 16px;
}

.lightbox__counter {
  font-size: var(--fs-sm);
  font-variant-numeric: tabular-nums;
  color: #f6f4ef;
  letter-spacing: 0.04em;
}

.lightbox__btn,
.lightbox__nav {
  display: inline-grid;
  place-items: center;
  min-width: 44px;
  min-height: 44px;
  padding: 0;
  border: 1px solid rgba(255, 255, 255, 0.22);
  border-radius: var(--radius-pill);
  background: rgba(28, 25, 23, 0.78);
  color: #fff;
  font-size: 20px;
  cursor: pointer;
  transition: background-color 0.18s var(--ease-out), border-color 0.18s var(--ease-out), opacity 0.18s;
}

.lightbox__btn:focus-visible,
.lightbox__nav:focus-visible {
  outline: 2px solid #fff;
  outline-offset: 2px;
}

.lightbox__nav:disabled {
  opacity: 0.28;
  cursor: not-allowed;
}

@media (hover: hover) {
  .lightbox__btn:hover,
  .lightbox__nav:not(:disabled):hover {
    background: rgba(179, 54, 31, 0.88);
    border-color: rgba(255, 255, 255, 0.45);
  }
}

.lightbox__stage {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 0;
  padding: 8px 12px;
  overflow: hidden;
  touch-action: pan-y;
}

.lightbox__figure {
  margin: 0;
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 0;
}

.lightbox__img {
  max-width: 100%;
  max-height: 100%;
  width: auto;
  height: auto;
  object-fit: contain;
  border-radius: 4px;
  user-select: none;
  -webkit-user-drag: none;
  transition: transform 0.22s var(--ease-out), opacity 0.18s;
}

.lightbox__img--dragging {
  transition: none;
}

.lightbox__nav {
  position: absolute;
  top: 50%;
  transform: translateY(-50%);
  z-index: 2;
}

.lightbox__nav--prev {
  left: 12px;
}

.lightbox__nav--next {
  right: 12px;
}

.lightbox__caption {
  padding: 12px 16px 16px;
  background: linear-gradient(transparent, rgba(12, 11, 10, 0.92) 24%);
}

.lightbox__caption-inner {
  max-width: 720px;
  margin-inline: auto;
}

.lightbox__title {
  margin: 0;
  font-size: var(--fs-md);
  font-weight: 600;
  line-height: 1.4;
  color: #fff;
}

.lightbox__meta {
  margin: 4px 0 0;
  font-size: var(--fs-xs);
  line-height: 1.5;
  color: #e7e2d9;
}

.lightbox__desc {
  margin: 6px 0 0;
  font-size: var(--fs-sm);
  line-height: 1.55;
  color: #f6f4ef;
  max-height: 5.2em;
  overflow-y: auto;
}

@media (min-width: 768px) {
  .lightbox__stage {
    padding: 12px 72px;
  }

  .lightbox__nav--prev {
    left: 20px;
  }

  .lightbox__nav--next {
    right: 20px;
  }

  .lightbox__caption {
    padding: 14px 24px 20px;
  }
}
</style>
