<script setup lang="ts">
// 分享（docs/spec/design/mobile/README.md 6.2、SPEC 4.7），按运行环境区分：
// - 微信内置浏览器：全屏引导层，箭头指向右上角 ···（网页不能直接调起转发；JS-SDK 配置在后续步骤接入）。
// - 微信外的手机浏览器：直接复制链接并提示「链接已复制」；剪贴板不可用（如 HTTP 裸 IP 的测试站点）时，
//   从底部弹出带选中输入框的面板，提示长按复制。
// - 电脑浏览器：分享面板，含链接与复制按钮、可扫码的真实二维码、分享卡片预览。
// 调用方通过 ref 调 open()。
import { computed, nextTick, ref } from 'vue'
import { Button, Overlay, Popup, showToast } from 'vant'
import BottomSheet from '@/components/BottomSheet.vue'

const props = defineProps<{
  /** 站内路径，如 /articles/12；二维码和链接都由它生成 */
  path: string
  title: string
  summary?: string | null
  cover?: string | null
}>()

const url = computed(() => location.origin + props.path)
const qrSrc = computed(() => `/api/share/qrcode?path=${encodeURIComponent(props.path)}`)
const wechat = /MicroMessenger/i.test(navigator.userAgent)
const mac = /Mac|iPhone|iPad/i.test(navigator.platform || navigator.userAgent)

const guide = ref(false)
const sheet = ref(false)
const panel = ref(false)
const copyHint = ref('')
const sheetInput = ref<HTMLInputElement>()
const panelInput = ref<HTMLInputElement>()
const panelClose = ref<HTMLButtonElement>()
const guideButton = ref<HTMLElement>()
let opener: HTMLElement | null = null

function isDesktop(): boolean {
  return matchMedia('(min-width: 1024px) and (hover: hover) and (pointer: fine)').matches
}

async function copy(): Promise<boolean> {
  if (!navigator.clipboard || !window.isSecureContext) return false
  try {
    await navigator.clipboard.writeText(url.value)
    return true
  } catch {
    return false
  }
}

async function open() {
  opener = document.activeElement as HTMLElement | null
  if (wechat) {
    guide.value = true
    await nextTick()
    guideButton.value?.focus({ preventScroll: true })
    return
  }
  if (isDesktop()) {
    copyHint.value = ''
    panel.value = true
    return
  }
  if (await copy()) {
    showToast('链接已复制')
    return
  }
  sheet.value = true
}

function selectInput(input: HTMLInputElement | undefined) {
  input?.focus({ preventScroll: true })
  input?.setSelectionRange(0, url.value.length)
}

async function copyFromPanel() {
  if (await copy()) {
    copyHint.value = ''
    showToast('链接已复制')
    return
  }
  selectInput(panelInput.value)
  copyHint.value = `浏览器不允许自动复制，链接已选中，请按 ${mac ? '⌘' : 'Ctrl'}+C 复制`
}

function restoreFocus() {
  opener?.focus({ preventScroll: true })
}

function onPanelKey(event: KeyboardEvent) {
  if (event.key === 'Escape') panel.value = false
}

defineExpose({ open })
</script>

<template>
  <!-- 微信内：引导点右上角 ··· -->
  <Overlay v-model:show="guide" class="wechat-guide" lock-scroll z-index="3000" @click="guide = false"
    @closed="restoreFocus">
    <div class="wechat-guide__inner" role="dialog" aria-modal="true" aria-label="分享引导">
      <svg class="wechat-guide__arrow" viewBox="0 0 120 120" aria-hidden="true">
        <path d="M20 110 C 30 60, 60 30, 100 18" fill="none" stroke="currentColor" stroke-width="4"
          stroke-linecap="round" />
        <path d="M82 10 L104 16 L92 36" fill="none" stroke="currentColor" stroke-width="4" stroke-linecap="round"
          stroke-linejoin="round" />
      </svg>
      <p class="wechat-guide__text">点击右上角 <strong>···</strong><br />发送给朋友或分享到朋友圈</p>
      <button ref="guideButton" type="button" class="wechat-guide__ok" @click.stop="guide = false">知道了</button>
    </div>
  </Overlay>

  <!-- 手机浏览器复制失败：选中链接，提示长按复制 -->
  <BottomSheet v-model:show="sheet" title="复制链接">
    <p class="hint">当前浏览器不允许自动复制，请长按下方链接，选择“复制”。</p>
    <input ref="sheetInput" class="link-input" :value="url" readonly aria-label="本页链接"
      @focus="selectInput(sheetInput)" @click="selectInput(sheetInput)" />
  </BottomSheet>

  <!-- 电脑浏览器：分享面板 -->
  <Popup v-model:show="panel" class="share-panel" teleport="body" lock-scroll round aria-modal="true"
    role="dialog" aria-labelledby="share-panel-title" @keydown="onPanelKey"
    @opened="panelClose?.focus({ preventScroll: true })" @closed="restoreFocus">
    <header class="share-panel__head">
      <h2 id="share-panel-title">分享文章</h2>
      <button ref="panelClose" type="button" class="icon-button" aria-label="关闭" @click="panel = false">
        <span aria-hidden="true">×</span>
      </button>
    </header>
    <div class="share-panel__link">
      <input ref="panelInput" class="link-input" :value="url" readonly aria-label="本页链接"
        @focus="selectInput(panelInput)" />
      <Button type="primary" @click="copyFromPanel">复制链接</Button>
    </div>
    <p v-if="copyHint" class="hint hint--warn" role="status">{{ copyHint }}</p>
    <div class="share-panel__grid">
      <figure class="qr">
        <img :src="qrSrc" width="148" height="148" alt="本页二维码" />
        <figcaption>微信扫一扫，在手机上打开</figcaption>
      </figure>
      <div class="card-preview" aria-label="分享卡片预览">
        <p class="card-preview__label">分享卡片预览</p>
        <div class="card-preview__card">
          <div class="card-preview__text">
            <strong>{{ title }}</strong>
            <span v-if="summary">{{ summary }}</span>
          </div>
          <img v-if="cover" :src="cover" alt="" width="64" height="64" />
        </div>
        <p class="card-preview__site">韶关学院校友会</p>
      </div>
    </div>
    <button type="button" class="poster" @click="showToast('分享海报将在二期提供')">生成分享海报（二期）</button>
  </Popup>
</template>

<style scoped>
/* 引导文字直接压在正文上，遮罩要足够深，白字对比度才够 */
.wechat-guide {
  background: rgba(22, 19, 19, .92);
}

.wechat-guide__inner {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  height: 100%;
  padding: calc(8px + var(--safe-top)) 20px 0;
  color: #fff;
}

.wechat-guide__arrow {
  width: 112px;
  height: 112px;
}

.wechat-guide__text {
  align-self: center;
  margin: 8px 0 28px;
  font-size: var(--fs-md);
  line-height: 1.8;
  text-align: center;
}

.wechat-guide__text strong {
  font-size: var(--fs-lg);
  letter-spacing: .1em;
}

.wechat-guide__ok {
  align-self: center;
  min-width: 132px;
  min-height: 44px;
  padding: 0 24px;
  border: 1px solid rgba(255, 255, 255, .8);
  border-radius: var(--r-md);
  background: none;
  color: #fff;
  font-weight: 600;
  cursor: pointer;
}

.hint {
  margin: 0 0 12px;
  color: var(--ink2);
  font-size: var(--fs-sm);
}

.hint--warn {
  margin: 8px 0 0;
  color: var(--ochre);
}

.link-input {
  width: 100%;
  min-width: 0;
  min-height: 44px;
  padding: 0 12px;
  border: 1px solid var(--line2);
  border-radius: var(--r-md);
  color: var(--ink);
  background: var(--bg);
  font-size: 16px;
}

.share-panel {
  width: min(560px, calc(100% - 40px));
  max-height: calc(100vh - 80px);
  padding: 20px 24px 24px;
  overflow-y: auto;
  background: var(--paper);
  transition-property: transform, opacity;
}

.share-panel__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: -6px -10px 12px 0;
}

.share-panel__head h2 {
  margin: 0;
  font: 700 var(--fs-lg)/1.4 var(--serif);
}

.share-panel__link {
  display: flex;
  gap: 12px;
}

.share-panel__link .van-button {
  flex: none;
}

.share-panel__grid {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  gap: 24px;
  margin-top: 20px;
}

.qr {
  margin: 0;
  text-align: center;
}

.qr img {
  display: block;
  padding: 6px;
  border: 1px solid var(--line);
  border-radius: var(--r-md);
  background: #fff;
}

.qr figcaption {
  margin-top: 8px;
  color: var(--muted);
  font-size: var(--fs-xs);
}

.card-preview__label, .card-preview__site {
  margin: 0;
  color: var(--muted);
  font-size: var(--fs-xs);
}

.card-preview__card {
  display: flex;
  gap: 12px;
  margin: 8px 0;
  padding: 12px;
  border: 1px solid var(--line);
  border-radius: var(--r-md);
  background: var(--bg);
}

.card-preview__text {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.card-preview__text strong, .card-preview__text span {
  display: -webkit-box;
  overflow: hidden;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow-wrap: anywhere;
}

.card-preview__text strong {
  font-size: var(--fs-sm);
  line-height: 1.5;
}

.card-preview__text span {
  color: var(--ink2);
  font-size: var(--fs-xs);
  line-height: 1.5;
}

.card-preview__card img {
  flex: none;
  object-fit: cover;
  border-radius: 8px;
}

.poster {
  min-height: 44px;
  margin-top: 12px;
  padding: 0;
  border: none;
  background: none;
  color: var(--muted);
  font-size: var(--fs-sm);
  cursor: pointer;
}

@media (hover: hover) {
  .poster:hover {
    color: var(--accent-d);
  }
}
</style>
