<script setup lang="ts">
// 拼图滑块安全验证弹窗（后端 auth.captcha.CaptchaService）。登录、获取邮箱验证码前调用：
//   const token = await captchaRef.value?.ask()   // 通过返回一次性凭证；用户关掉弹窗返回 null
// 拖动时按 [毫秒, 横坐标] 记下轨迹，后端据此判断像不像人手拖动（auth.rule.SliderCaptchaRules）。
// 鼠标、触屏、键盘都能操作：键盘用方向键移动（Shift 加速），回车确认，Esc 关闭。
// 本文件在 web/ 与 admin/ 各有一份，内容相同（接口路径在各自的 api/captcha.ts），修改时两边同步。
import { computed, nextTick, onBeforeUnmount, ref } from 'vue'
import { captchaApi, type Captcha } from '@/api/captcha'
import { errorMessage } from '@/api/http'

/** 滑块按钮的宽度（CSS 像素），也是触控热区 */
const HANDLE = 44
/** 轨迹最多记这么多点，与后端上限 600 留出余量 */
const MAX_POINTS = 500

const open = ref(false)
const puzzle = ref<Captcha | null>(null)
const loading = ref(false)
const checking = ref(false)
const state = ref<'idle' | 'dragging' | 'ok' | 'fail'>('idle')
const message = ref('')
/** 拼块当前横坐标（逻辑像素） */
const x = ref(0)

const panelRef = ref<HTMLElement>()
const barRef = ref<HTMLElement>()
const handleRef = ref<HTMLElement>()

let track: number[][] = []
let startTime = 0
let startClientX = 0
let startX = 0
let resolver: ((token: string | null) => void) | null = null
let lastFocus: HTMLElement | null = null
let timer: number | undefined

const maxX = computed(() => (puzzle.value ? puzzle.value.width - puzzle.value.pieceSize : 0))
const progress = computed(() => (maxX.value > 0 ? x.value / maxX.value : 0))
const busy = computed(() => loading.value || checking.value || state.value === 'ok')

const pieceStyle = computed(() => {
  const p = puzzle.value
  if (!p) return {}
  return {
    left: `${(x.value / p.width) * 100}%`,
    top: `${(p.pieceY / p.height) * 100}%`,
    width: `${(p.pieceSize / p.width) * 100}%`,
  }
})

/** 打开弹窗做一次验证。 */
function ask(): Promise<string | null> {
  resolver?.(null)
  lastFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null
  open.value = true
  void load()
  void nextTick(() => handleRef.value?.focus())
  return new Promise((resolve) => {
    resolver = resolve
  })
}

function finish(token: string | null) {
  window.clearTimeout(timer)
  open.value = false
  const resolve = resolver
  resolver = null
  resolve?.(token)
  lastFocus?.focus()
}

async function load() {
  window.clearTimeout(timer)
  loading.value = true
  state.value = 'idle'
  message.value = ''
  x.value = 0
  track = []
  try {
    puzzle.value = await captchaApi.create()
  } catch (e) {
    puzzle.value = null
    state.value = 'fail'
    message.value = errorMessage(e)
  } finally {
    loading.value = false
  }
}

function record() {
  const point = [Math.round(performance.now() - startTime), Math.round(x.value)]
  if (track.length < MAX_POINTS) track.push(point)
  else track[track.length - 1] = point
}

/** 屏幕上拖过的距离换算成拼块的逻辑像素：滑块走满整条轨道时，拼块正好走满整张图 */
function toLogical(dxScreen: number): number {
  const bar = barRef.value?.getBoundingClientRect().width ?? 0
  const travel = bar - HANDLE
  return travel > 0 ? (dxScreen * maxX.value) / travel : 0
}

function clamp(v: number): number {
  return Math.min(maxX.value, Math.max(0, v))
}

function onPointerDown(e: PointerEvent) {
  if (busy.value || !puzzle.value || e.button > 0) return
  e.preventDefault()
  handleRef.value?.setPointerCapture(e.pointerId)
  state.value = 'dragging'
  message.value = ''
  startTime = performance.now()
  startClientX = e.clientX
  startX = x.value
  track = []
  record()
}

function onPointerMove(e: PointerEvent) {
  if (state.value !== 'dragging') return
  x.value = clamp(startX + toLogical(e.clientX - startClientX))
  record()
}

function onPointerUp(e: PointerEvent) {
  if (state.value !== 'dragging') return
  handleRef.value?.releasePointerCapture(e.pointerId)
  x.value = clamp(startX + toLogical(e.clientX - startClientX))
  record()
  void submit()
}

function onKeydown(e: KeyboardEvent) {
  if (busy.value || !puzzle.value) return
  const step = e.shiftKey ? 10 : 2
  if (e.key === 'ArrowRight' || e.key === 'ArrowLeft') {
    e.preventDefault()
    if (state.value !== 'dragging') {
      state.value = 'dragging'
      message.value = ''
      startTime = performance.now()
      track = []
      record()
    }
    x.value = clamp(x.value + (e.key === 'ArrowRight' ? step : -step))
    record()
  } else if ((e.key === 'Enter' || e.key === ' ') && state.value === 'dragging') {
    e.preventDefault()
    void submit()
  }
}

async function submit() {
  const p = puzzle.value
  if (!p) return
  if (x.value < 2) {
    // 没拖动就松手：回到原位，不算一次提交
    state.value = 'idle'
    return
  }
  checking.value = true
  try {
    const pass = await captchaApi.check({ captchaId: p.captchaId, x: Math.round(x.value), track })
    state.value = 'ok'
    message.value = '验证通过'
    timer = window.setTimeout(() => finish(pass.captchaToken), 450)
  } catch (e) {
    state.value = 'fail'
    message.value = errorMessage(e)
    // 每道题只能交一次，换一道再试
    timer = window.setTimeout(() => void load(), 900)
  } finally {
    checking.value = false
  }
}

/** 焦点留在弹窗里：Tab 到最后一个再往前回到第一个 */
function onPanelKeydown(e: KeyboardEvent) {
  if (e.key === 'Escape') {
    e.preventDefault()
    finish(null)
    return
  }
  if (e.key !== 'Tab' || !panelRef.value) return
  const items = [...panelRef.value.querySelectorAll<HTMLElement>('button:not([disabled]), [tabindex="0"]')]
  if (items.length === 0) return
  const first = items[0]
  const last = items[items.length - 1]
  if (e.shiftKey && document.activeElement === first) {
    e.preventDefault()
    last.focus()
  } else if (!e.shiftKey && document.activeElement === last) {
    e.preventDefault()
    first.focus()
  }
}

onBeforeUnmount(() => {
  window.clearTimeout(timer)
  resolver?.(null)
})

defineExpose({ ask })
</script>

<template>
  <Teleport to="body">
    <div v-if="open" class="slider-captcha" @click.self="finish(null)">
      <div ref="panelRef" class="slider-captcha__panel" role="dialog" aria-modal="true"
        aria-labelledby="slider-captcha-title" @keydown="onPanelKeydown">
        <div class="slider-captcha__head">
          <h2 id="slider-captcha-title" class="slider-captcha__title">安全验证</h2>
          <button type="button" class="slider-captcha__icon" aria-label="关闭" @click="finish(null)">
            <svg viewBox="0 0 24 24" width="20" height="20" aria-hidden="true">
              <path d="M6 6l12 12M18 6L6 18" stroke="currentColor" stroke-width="2" stroke-linecap="round" fill="none" />
            </svg>
          </button>
        </div>
        <p class="slider-captcha__hint">拖动下方滑块，让拼块对准缺口</p>

        <div class="slider-captcha__stage" :style="puzzle ? { aspectRatio: `${puzzle.width} / ${puzzle.height}` } : undefined">
          <template v-if="puzzle">
            <img class="slider-captcha__bg" :src="puzzle.background" alt="" draggable="false" />
            <img class="slider-captcha__piece" :class="{ 'is-moving': state === 'dragging' }" :src="puzzle.piece"
              :style="pieceStyle" alt="" draggable="false" />
          </template>
          <div v-if="loading" class="slider-captcha__cover">加载中…</div>
          <div v-else-if="!puzzle" class="slider-captcha__cover">
            <button type="button" class="slider-captcha__retry" @click="load">
              {{ message ? `${message}，点击重试` : '加载失败，点击重试' }}
            </button>
          </div>
          <p v-if="message && puzzle" class="slider-captcha__result" :class="`is-${state}`" role="status">{{ message }}</p>
        </div>

        <div ref="barRef" class="slider-captcha__bar" :class="`is-${state}`" :style="{ '--p': progress }">
          <span class="slider-captcha__fill" aria-hidden="true" />
          <span v-if="state === 'idle'" class="slider-captcha__label" aria-hidden="true">向右拖动滑块</span>
          <span ref="handleRef" class="slider-captcha__handle" :class="{ 'is-moving': state === 'dragging' }"
            role="slider" tabindex="0" aria-label="拖动滑块，让拼块对准缺口" aria-valuemin="0" :aria-valuemax="maxX"
            :aria-valuenow="Math.round(x)" :aria-disabled="busy || !puzzle" @pointerdown="onPointerDown"
            @pointermove="onPointerMove" @pointerup="onPointerUp" @pointercancel="onPointerUp" @keydown="onKeydown">
            <svg v-if="state === 'ok'" viewBox="0 0 24 24" width="20" height="20" aria-hidden="true">
              <path d="M5 12.5l4.5 4.5L19 7.5" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"
                stroke-linejoin="round" fill="none" />
            </svg>
            <svg v-else viewBox="0 0 24 24" width="20" height="20" aria-hidden="true">
              <path d="M5 12h13M13 6l6 6-6 6" stroke="currentColor" stroke-width="2" stroke-linecap="round"
                stroke-linejoin="round" fill="none" />
            </svg>
          </span>
        </div>

        <div class="slider-captcha__foot">
          <button type="button" class="slider-captcha__refresh" :disabled="busy" @click="load">换一张</button>
        </div>
      </div>
    </div>
  </Teleport>
</template>

<style scoped>
.slider-captcha {
  position: fixed;
  inset: 0;
  z-index: 1500;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: var(--space-4);
  background: rgba(28, 25, 25, 0.45);
}

.slider-captcha__panel {
  width: 100%;
  max-width: 352px;
  box-sizing: border-box;
  padding: var(--space-3) var(--space-4) var(--space-2);
  border-radius: var(--radius-lg);
  background: var(--bg-surface);
  box-shadow: var(--shadow-md);
  font-family: var(--font-sans);
}

.slider-captcha__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.slider-captcha__title {
  margin: 0;
  font-size: var(--fs-md);
  font-weight: 600;
  color: var(--text-primary);
}

.slider-captcha__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  margin-right: calc(-1 * var(--space-3));
  padding: 0;
  border: 0;
  background: none;
  color: var(--text-muted);
  cursor: pointer;
}

.slider-captcha__hint {
  margin: 0 0 var(--space-3);
  font-size: var(--fs-sm);
  color: var(--text-secondary);
}

.slider-captcha__stage {
  position: relative;
  width: 100%;
  aspect-ratio: 2 / 1;
  overflow: hidden;
  border-radius: var(--radius-md);
  background: var(--bg-muted);
  user-select: none;
  -webkit-user-select: none;
}

.slider-captcha__bg {
  display: block;
  width: 100%;
  height: 100%;
}

.slider-captcha__piece {
  position: absolute;
  height: auto;
  filter: drop-shadow(0 2px 4px rgba(0, 0, 0, 0.35));
  transition: left 0.2s var(--ease-out);
  pointer-events: none;
}

.slider-captcha__piece.is-moving {
  transition: none;
}

.slider-captcha__cover {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: var(--fs-sm);
  color: var(--text-muted);
}

.slider-captcha__retry {
  min-height: 44px;
  padding: 0 var(--space-4);
  border: 0;
  background: none;
  color: var(--accent);
  font-size: var(--fs-sm);
  cursor: pointer;
}

.slider-captcha__result {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  margin: 0;
  padding: var(--space-1) var(--space-3);
  font-size: var(--fs-sm);
  text-align: center;
  color: #fff;
  background: rgba(28, 25, 25, 0.72);
}

.slider-captcha__result.is-ok {
  background: var(--ok-text);
}

.slider-captcha__result.is-fail {
  background: var(--accent);
}

.slider-captcha__bar {
  --handle: 44px;
  position: relative;
  height: var(--handle);
  margin-top: var(--space-3);
  border-radius: var(--radius-pill);
  background: var(--bg-muted);
  user-select: none;
  -webkit-user-select: none;
}

.slider-captcha__fill {
  position: absolute;
  top: 0;
  bottom: 0;
  left: 0;
  width: calc(var(--p) * (100% - var(--handle)) + var(--handle));
  border-radius: var(--radius-pill);
  background: var(--accent-soft);
  transition: width 0.2s var(--ease-out);
}

.slider-captcha__bar.is-dragging .slider-captcha__fill {
  transition: none;
}

.slider-captcha__bar.is-ok .slider-captcha__fill {
  background: var(--ok-bg);
}

.slider-captcha__label {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  padding-left: var(--handle);
  font-size: var(--fs-sm);
  color: var(--text-muted);
  pointer-events: none;
}

.slider-captcha__handle {
  position: absolute;
  top: 0;
  left: calc(var(--p) * (100% - var(--handle)));
  display: flex;
  align-items: center;
  justify-content: center;
  width: var(--handle);
  height: var(--handle);
  box-sizing: border-box;
  border: 1px solid var(--border-strong);
  border-radius: var(--radius-pill);
  background: var(--bg-surface);
  box-shadow: var(--shadow-sm);
  color: var(--text-secondary);
  cursor: grab;
  touch-action: none;
  transition: left 0.2s var(--ease-out), border-color 0.15s, color 0.15s;
}

.slider-captcha__handle.is-moving {
  cursor: grabbing;
  transition: border-color 0.15s, color 0.15s;
}

.slider-captcha__handle:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}

.slider-captcha__bar.is-dragging .slider-captcha__handle {
  border-color: var(--accent);
  color: var(--accent);
}

.slider-captcha__bar.is-ok .slider-captcha__handle {
  border-color: var(--ok-text);
  color: var(--ok-text);
}

.slider-captcha__bar.is-fail .slider-captcha__handle {
  border-color: var(--accent);
  color: var(--accent);
}

.slider-captcha__foot {
  display: flex;
  justify-content: flex-start;
  margin-top: var(--space-1);
}

.slider-captcha__refresh {
  min-height: 44px;
  padding: 0;
  border: 0;
  background: none;
  color: var(--text-secondary);
  font-size: var(--fs-sm);
  cursor: pointer;
}

.slider-captcha__refresh:disabled {
  color: var(--text-muted);
  cursor: default;
}

@media (prefers-reduced-motion: reduce) {
  .slider-captcha__piece,
  .slider-captcha__fill,
  .slider-captcha__handle {
    transition: none;
  }
}
</style>
