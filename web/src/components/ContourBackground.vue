<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { createTerrain, type TerrainRipple } from './terrain'

const canvas = ref<HTMLCanvasElement>()
let stop: (() => void) | undefined

function lerpK(base: number, dt: number): number {
  return 1 - Math.pow(1 - base, dt * 60)
}

onMounted(() => {
  const el = canvas.value!
  const context = el.getContext('2d')
  if (!context || typeof Path2D === 'undefined') return
  const ctx = context

  const reduced = matchMedia('(prefers-reduced-motion: reduce)')
  const narrowViewport = matchMedia('(max-width: 759px)')
  const controller = new AbortController()
  const options = { passive: true, signal: controller.signal }

  let draw: ReturnType<typeof createTerrain>
  let visible = true
  let frame = 0
  let previous = 0
  let active = performance.now()
  let time = 0
  // 按最近一次指针事件动态区分触屏与键鼠，避免触屏笔记本被静态 (pointer: coarse) 永久关闭光晕
  let isTouchInput = false

  // 对照 alumni-site：指针坐标与推力平滑缓动、停止移动后 2.5s 自然渐隐、最多 3 个指数衰减涟漪
  const ptr = { x: -9999, y: -9999, tx: -9999, ty: -9999, s: 0, ts: 0, seen: -1e9 }
  const ripples: TerrainRipple[] = []
  let scrollY = Math.max(0, window.scrollY)
  let densityScale = 1

  function tick(now: number) {
    const idle = now - active
    const mobileCap = narrowViewport.matches || isTouchInput
    const interacting = ptr.s > 0.004 || ripples.length > 0 || Math.abs(Math.max(0, window.scrollY) - scrollY) > 0.4
    const fps = interacting
      ? (mobileCap ? 30 : 60)
      : idle > 15000
        ? 15
        : idle > 2000
          ? 24
          : mobileCap
            ? 30
            : 60

    if (now - previous >= 1000 / fps - 0.5) {
      const dt = previous ? Math.min(0.05, (now - previous) / 1000) : 1 / 60
      previous = now
      time += dt

      const targetY = Math.max(0, window.scrollY)
      scrollY += (targetY - scrollY) * lerpK(0.14, dt)
      if (Math.abs(targetY - scrollY) < 0.4) scrollY = targetY

      const docH = Math.max(1, document.documentElement.scrollHeight - el.clientHeight)
      const targetDensity = 1 + 0.22 * Math.min(1, targetY / docH)
      densityScale += (targetDensity - densityScale) * lerpK(0.05, dt)
      if (Math.abs(targetDensity - densityScale) < 0.001) densityScale = targetDensity

      ptr.ts = !isTouchInput && now - ptr.seen < 2500 ? 1 : 0
      ptr.s += (ptr.ts - ptr.s) * lerpK(0.06, dt)
      if (Math.abs(ptr.ts - ptr.s) <= 0.004) ptr.s = ptr.ts

      const kp = lerpK(0.14, dt)
      ptr.x += (ptr.tx - ptr.x) * kp
      ptr.y += (ptr.ty - ptr.y) * kp

      for (let i = ripples.length - 1; i >= 0; i--) {
        const q = ripples[i]!
        q.a += dt
        q.e = Math.exp(-q.a * 1.1)
        if (q.a > 3.2) ripples.splice(i, 1)
      }

      draw(
        time,
        scrollY,
        densityScale,
        { x: ptr.x, y: ptr.y, strength: ptr.s },
        ripples,
        !isTouchInput,
      )
    }
    frame = requestAnimationFrame(tick)
  }

  function resume() {
    cancelAnimationFrame(frame)
    if (!visible || document.hidden) return
    if (reduced.matches) {
      ptr.s = 0
      ripples.length = 0
      draw(0, Math.max(0, window.scrollY), 1)
      return
    }
    previous = performance.now()
    frame = requestAnimationFrame(tick)
  }

  function resize() {
    draw = createTerrain(ctx, el.clientWidth, el.clientHeight)
    resume()
  }

  function onPointerMove(event: PointerEvent) {
    if (reduced.matches) return
    const now = performance.now()
    active = now
    if (event.pointerType === 'touch') {
      isTouchInput = true
      return
    }
    isTouchInput = false
    ptr.tx = event.clientX
    ptr.ty = event.clientY
    if (ptr.s < 0.01) {
      ptr.x = event.clientX
      ptr.y = event.clientY
    }
    ptr.seen = now
  }

  function onPointerDown(event: PointerEvent) {
    if (reduced.matches) return
    if (event.pointerType === 'touch') {
      isTouchInput = true
      return
    }
    isTouchInput = false
    const now = performance.now()
    active = now
    ptr.tx = event.clientX
    ptr.ty = event.clientY
    if (ptr.s < 0.01) {
      ptr.x = event.clientX
      ptr.y = event.clientY
    }
    ptr.seen = now
    while (ripples.length >= 3) ripples.shift()
    ripples.push({ x: event.clientX, y: event.clientY, a: 0, e: 1 })
  }

  function onScroll() {
    if (reduced.matches) return
    active = performance.now()
  }

  const observer = new IntersectionObserver(([entry]) => {
    if (entry && visible !== entry.isIntersecting) {
      visible = entry.isIntersecting
      resume()
    }
  })
  observer.observe(el)
  window.addEventListener('resize', resize, options)
  window.addEventListener('pointermove', onPointerMove, options)
  window.addEventListener('pointerdown', onPointerDown, options)
  window.addEventListener('scroll', onScroll, options)
  document.addEventListener('visibilitychange', resume, options)
  reduced.addEventListener('change', resume, options)
  resize()

  stop = () => {
    controller.abort()
    observer.disconnect()
    cancelAnimationFrame(frame)
  }
})
onUnmounted(() => stop?.())
</script>

<template>
  <canvas ref="canvas" aria-hidden="true" />
</template>

<style scoped>
canvas {
  position: fixed;
  inset: 0;
  z-index: -1;
  width: 100%;
  height: 100%;
  pointer-events: none;
  background:
    radial-gradient(60vw 50vh at 82% 12%, rgba(214,120,80,.16), transparent 70%),
    radial-gradient(55vw 55vh at 6% 78%, rgba(200,150,70,.14), transparent 70%),
    radial-gradient(40vw 40vh at 50% 50%, rgba(255,255,255,.5), transparent 70%),
    var(--bg);
}
</style>
