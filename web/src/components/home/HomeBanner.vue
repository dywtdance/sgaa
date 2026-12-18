<script setup lang="ts">
// 首页活动轮播与滚动消息条（SPEC 4.1、4.4；PHASE1_REQUIREMENTS 3.1；mobile/README.md 3、5.1）。
// 支持 ticker（滚动消息条）与 banner（视觉横幅大图）两种后台配置样式；
// 仅展示后台勾选且处于「报名中」的活动；提供暂停/播放按钮、键盘切页、24px 边缘手势避让与 prefers-reduced-motion 兼容。
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { Icon } from 'vant'
import type { HomeBanner, HomeBannerEvent } from '@/api/home'

const EDGE_GUARD_PX = 24
const SWIPE_THRESHOLD_PX = 40

const props = defineProps<{ banner: HomeBanner }>()

const active = ref(0)
const userPaused = ref(false)
const hovered = ref(false)
const dragging = ref(false)
const reducedMotion = ref(false)

let timer: number | undefined
let mediaQuery: MediaQueryList | null = null
let touchStartX = 0
let touchStartY = 0
let swipeActive = false
let horizontalLock: boolean | null = null

const items = computed(() => (props.banner.enabled ? props.banner.items : []))
const count = computed(() => items.value.length)
const current = computed<HomeBannerEvent | null>(() => items.value[active.value] ?? null)
const canRotate = computed(() => count.value > 1)
const effectivePaused = computed(() => userPaused.value || reducedMotion.value)

function remainingText(item: HomeBannerEvent): string {
  if (!item.capacity) return '不限名额'
  const left = Math.max(0, item.capacity - item.registeredCount)
  return `剩余 ${left} 席`
}

function coverFor(item: HomeBannerEvent): string | null {
  return item.coverUrl || item.coverThumbUrl || props.banner.defaultCoverUrl
}

function go(index: number) {
  if (!count.value) return
  active.value = (index + count.value) % count.value
}

function prev() {
  go(active.value - 1)
}

function next() {
  go(active.value + 1)
}

function togglePause() {
  userPaused.value = !userPaused.value
}

function stopTimer() {
  if (timer !== undefined) {
    window.clearInterval(timer)
    timer = undefined
  }
}

function restartTimer() {
  stopTimer()
  if (!canRotate.value || effectivePaused.value || hovered.value || dragging.value) return
  if (document.visibilityState === 'hidden') return
  const ms = Math.max(2, props.banner.autoplaySeconds || 4) * 1000
  timer = window.setInterval(next, ms)
}

function onVisibilityChange() {
  if (document.visibilityState === 'hidden') stopTimer()
  else restartTimer()
}

function onKeydown(e: KeyboardEvent) {
  if (!canRotate.value) return
  if (e.key === 'ArrowLeft') {
    e.preventDefault()
    prev()
  } else if (e.key === 'ArrowRight') {
    e.preventDefault()
    next()
  }
}

function onTouchStart(e: TouchEvent) {
  if (!canRotate.value || e.touches.length !== 1) return
  const t = e.touches[0]
  if (!t) return
  // 左右各避让 24px 边缘，不与系统返回手势冲突（mobile/README.md 3）
  if (t.clientX < EDGE_GUARD_PX || t.clientX > window.innerWidth - EDGE_GUARD_PX) {
    swipeActive = false
    return
  }
  swipeActive = true
  dragging.value = true
  horizontalLock = null
  touchStartX = t.clientX
  touchStartY = t.clientY
  stopTimer()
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
  if (horizontalLock) e.preventDefault()
}

function onTouchEnd(e: TouchEvent) {
  if (!swipeActive) return
  swipeActive = false
  dragging.value = false
  const t = e.changedTouches[0]
  if (horizontalLock && t) {
    const dx = t.clientX - touchStartX
    if (dx <= -SWIPE_THRESHOLD_PX) next()
    else if (dx >= SWIPE_THRESHOLD_PX) prev()
  }
  restartTimer()
}

function syncReducedMotion() {
  reducedMotion.value = mediaQuery ? mediaQuery.matches : false
}

watch(count, (n) => {
  if (active.value >= n) active.value = 0
  restartTimer()
})

watch([() => props.banner.autoplaySeconds, effectivePaused, hovered], restartTimer)

onMounted(() => {
  mediaQuery = window.matchMedia('(prefers-reduced-motion: reduce)')
  syncReducedMotion()
  mediaQuery.addEventListener('change', syncReducedMotion)
  document.addEventListener('visibilitychange', onVisibilityChange)
  restartTimer()
})

onBeforeUnmount(() => {
  stopTimer()
  mediaQuery?.removeEventListener('change', syncReducedMotion)
  document.removeEventListener('visibilitychange', onVisibilityChange)
})
</script>

<template>
  <section
    v-if="current"
    class="home-banner"
    :aria-label="banner.headlinePrefix || '首页活动轮播'"
    aria-roledescription="carousel"
    @mouseenter="hovered = true"
    @mouseleave="hovered = false"
    @focusin="hovered = true"
    @focusout="hovered = false"
    @keydown="onKeydown"
  >
    <!-- 样式一：滚动消息条（ticker） -->
    <div
      v-if="banner.style === 'ticker'"
      class="ticker"
      @touchstart.passive="onTouchStart"
      @touchmove="onTouchMove"
      @touchend="onTouchEnd"
      @touchcancel="onTouchEnd"
    >
      <div class="ticker__main">
        <span class="ticker__prefix">{{ banner.headlinePrefix || '校友活动快讯' }}</span>
        <RouterLink :to="`/event/${current.id}`" class="ticker__link">
          <span class="ticker__text">{{ current.bannerNotice || current.title }}</span>
          <span class="ticker__meta">
            {{ current.startTime.slice(5, 16).replace('T', ' ') }} · {{ remainingText(current) }}
          </span>
        </RouterLink>
      </div>
      <div class="ticker__ops">
        <RouterLink :to="`/event/${current.id}`" class="ticker__cta">查看报名</RouterLink>
        <template v-if="canRotate">
          <button type="button" class="ctrl-btn" aria-label="上一条活动" @click="prev">
            <Icon name="arrow-left" aria-hidden="true" />
          </button>
          <button type="button" class="ctrl-btn" aria-label="下一条活动" @click="next">
            <Icon name="arrow" aria-hidden="true" />
          </button>
          <button
            type="button"
            class="ctrl-btn"
            :aria-label="effectivePaused ? '继续自动轮播' : '暂停自动轮播'"
            :aria-pressed="effectivePaused"
            @click="togglePause"
          >
            <Icon :name="effectivePaused ? 'play-circle-o' : 'pause-circle-o'" aria-hidden="true" />
          </button>
        </template>
      </div>
    </div>

    <!-- 样式二：视觉横幅大图（banner） -->
    <div
      v-else
      class="visual"
      @touchstart.passive="onTouchStart"
      @touchmove="onTouchMove"
      @touchend="onTouchEnd"
      @touchcancel="onTouchEnd"
    >
      <img
        v-if="coverFor(current)"
        :src="coverFor(current)!"
        :alt="current.title"
        class="visual__bg"
        decoding="async"
      />
      <div class="visual__scrim" aria-hidden="true" />
      <div class="visual__body">
        <div class="visual__top">
          <span class="visual__kicker">
            <span>{{ banner.headlinePrefix || '校友活动快讯' }}</span>
            <span v-if="current.categoryName">· {{ current.categoryName }}</span>
            <span>· 报名中</span>
          </span>
          <div v-if="canRotate" class="visual__controls">
            <button type="button" class="visual__ctrl" aria-label="上一场活动" @click="prev">
              <Icon name="arrow-left" aria-hidden="true" />
            </button>
            <button type="button" class="visual__ctrl" aria-label="下一场活动" @click="next">
              <Icon name="arrow" aria-hidden="true" />
            </button>
            <button
              type="button"
              class="visual__ctrl"
              :aria-label="effectivePaused ? '继续自动轮播' : '暂停自动轮播'"
              :aria-pressed="effectivePaused"
              @click="togglePause"
            >
              <Icon :name="effectivePaused ? 'play-circle-o' : 'pause-circle-o'" aria-hidden="true" />
            </button>
          </div>
        </div>

        <RouterLink :to="`/event/${current.id}`" class="visual__link">
          <h2 class="visual__title">{{ current.title }}</h2>
          <p class="visual__notice">{{ current.bannerNotice }}</p>
          <p class="visual__meta">
            <span>{{ current.startTime.slice(0, 16).replace('T', ' ') }}</span>
            <span v-if="current.location">{{ current.location }}</span>
            <span>{{ remainingText(current) }}</span>
            <span class="visual__go">查看报名 <Icon name="arrow" aria-hidden="true" /></span>
          </p>
        </RouterLink>

        <div v-if="canRotate" class="visual__dots" role="tablist" aria-label="轮播切换">
          <button
            v-for="(item, idx) in items"
            :key="item.id"
            type="button"
            role="tab"
            class="dot"
            :class="{ 'dot--active': idx === active }"
            :aria-selected="idx === active"
            :aria-label="`切换到第 ${idx + 1} 场：${item.title}`"
            @click="go(idx)"
          >
            <span class="dot__pill" aria-hidden="true" />
          </button>
        </div>
      </div>
    </div>
  </section>
</template>

<style scoped>
.home-banner {
  margin-bottom: var(--space-4);
}

/* ---- 滚动消息条（ticker） ---- */
.ticker {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 8px 16px;
  padding: 12px 14px;
  background: var(--paper);
  border: 1px solid var(--line);
  border-left: 3px solid var(--accent);
  border-radius: var(--r-md);
  box-shadow: var(--sh1);
}

.ticker__main {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.ticker__prefix {
  flex: none;
  color: var(--accent);
  font-size: var(--fs-sm);
  font-weight: 700;
  letter-spacing: 0.04em;
}

.ticker__link {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 10px;
  min-width: 0;
  min-height: 44px;
  align-content: center;
  color: var(--ink);
  text-decoration: none;
}

.ticker__text {
  font-size: var(--fs-base);
  font-weight: 600;
  line-height: 1.45;
  overflow-wrap: anywhere;
}

.ticker__meta {
  color: var(--muted);
  font-size: var(--fs-xs);
  white-space: nowrap;
}

.ticker__ops {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 6px;
  flex: none;
}

.ticker__cta {
  display: inline-flex;
  align-items: center;
  margin-right: auto;
  min-height: 44px;
  padding: 0 14px;
  border-radius: var(--r-md);
  background: var(--accent-soft);
  color: var(--accent-d);
  font-size: var(--fs-sm);
  font-weight: 600;
  text-decoration: none;
  white-space: nowrap;
  transition: background-color 0.2s var(--ease-out), color 0.2s var(--ease-out);
}

@media (min-width: 681px) {
  .ticker {
    flex-direction: row;
    align-items: center;
    justify-content: space-between;
    padding: 10px 14px;
  }

  .ticker__main {
    flex: 1;
    flex-direction: row;
    align-items: center;
    gap: 6px 12px;
  }

  .ticker__link {
    flex: 1;
  }

  .ticker__cta {
    margin-right: 0;
  }
}

.ctrl-btn {
  display: inline-grid;
  place-items: center;
  min-width: 44px;
  min-height: 44px;
  padding: 0;
  border: 1px solid var(--line);
  border-radius: var(--r-md);
  background: var(--bg);
  color: var(--ink2);
  font-size: 16px;
  cursor: pointer;
  transition: border-color 0.2s var(--ease-out), color 0.2s var(--ease-out);
}

@media (hover: hover) {
  .ticker__link:hover .ticker__text {
    color: var(--accent-d);
  }

  .ticker__cta:hover {
    background: var(--accent);
    color: #fff;
  }

  .ctrl-btn:hover {
    border-color: var(--accent);
    color: var(--accent);
  }
}

/* ---- 视觉横幅（banner） ---- */
.visual {
  position: relative;
  min-height: 200px;
  border-radius: var(--r-md);
  overflow: hidden;
  background: linear-gradient(135deg, #3c1b15 0%, #7d2919 52%, #b3361f 100%);
  box-shadow: var(--sh1);
  color: #fff;
}

.visual__bg {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

/* 保证浅色/纯白封面图下白字对比度仍 >= 4.5:1 */
.visual__scrim {
  position: absolute;
  inset: 0;
  background: linear-gradient(
    180deg,
    rgba(22, 19, 19, 0.72) 0%,
    rgba(22, 19, 19, 0.52) 42%,
    rgba(22, 19, 19, 0.86) 100%
  );
}

.visual__body {
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  min-height: 200px;
  padding: 14px 16px 12px;
  gap: 10px;
}

.visual__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.visual__kicker {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 6px;
  font-size: var(--fs-xs);
  font-weight: 600;
  color: #f6ebe5;
  letter-spacing: 0.04em;
}

.visual__controls {
  display: flex;
  align-items: center;
  gap: 6px;
  flex: none;
}

.visual__ctrl {
  display: inline-grid;
  place-items: center;
  min-width: 44px;
  min-height: 44px;
  padding: 0;
  border: 1px solid rgba(255, 255, 255, 0.35);
  border-radius: var(--radius-pill);
  background: rgba(22, 19, 19, 0.56);
  color: #fff;
  font-size: 16px;
  cursor: pointer;
  transition: background-color 0.2s var(--ease-out);
}

@media (hover: hover) {
  .visual__ctrl:hover {
    background: rgba(179, 54, 31, 0.9);
  }
}

.visual__link {
  display: block;
  color: #fff;
  text-decoration: none;
}

.visual__title {
  margin: 0;
  font: 700 clamp(20px, 2.8vw, 28px)/1.3 var(--serif);
  color: #fff;
}

.visual__notice {
  margin: 6px 0 0;
  font-size: var(--fs-sm);
  line-height: 1.5;
  color: #f6f4ef;
  display: -webkit-box;
  overflow: hidden;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.visual__meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 14px;
  margin: 10px 0 0;
  font-size: var(--fs-xs);
  color: #f6ebe5;
}

.visual__go {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  margin-left: auto;
  font-weight: 700;
  color: #fff;
}

.visual__dots {
  display: flex;
  align-items: center;
  gap: 2px;
  margin-top: -4px;
}

.dot {
  display: inline-grid;
  place-items: center;
  min-width: 44px;
  min-height: 44px;
  padding: 0;
  border: none;
  background: none;
  cursor: pointer;
}

.dot__pill {
  display: block;
  width: 10px;
  height: 6px;
  border-radius: var(--radius-pill);
  background: rgba(255, 255, 255, 0.5);
  transition: width 0.2s var(--ease-out), background-color 0.2s var(--ease-out);
}

.dot--active .dot__pill {
  width: 24px;
  background: #fff;
}

@media (min-width: 681px) {
  .visual,
  .visual__body {
    min-height: 260px;
  }

  .visual__body {
    padding: 20px 24px 16px;
  }
}

@media (min-width: 1024px) {
  .visual,
  .visual__body {
    min-height: 300px;
  }

  .visual__body {
    padding: 24px 32px 18px;
  }
}
</style>
