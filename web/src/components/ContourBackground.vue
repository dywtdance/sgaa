<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { createTerrain } from './terrain'

const canvas = ref<HTMLCanvasElement>()
let stop: (() => void) | undefined

onMounted(() => {
  const el = canvas.value!
  const context = el.getContext('2d')
  if (!context || typeof Path2D === 'undefined') return
  const ctx = context

  const reduced = matchMedia('(prefers-reduced-motion: reduce)')
  const mobile = matchMedia('(max-width: 759px), (pointer: coarse)')
  const controller = new AbortController()
  const options = { passive: true, signal: controller.signal }
  let draw: ReturnType<typeof createTerrain>
  let pointer: { x: number; y: number; time: number } | undefined
  let ripple: typeof pointer
  let visible = true
  let frame = 0
  let previous = 0
  let active = performance.now()
  let time = 0

  function tick(now: number) {
    const idle = now - active
    const fps = idle > 15000 ? 15 : idle > 2000 ? 24 : mobile.matches ? 30 : 60
    if (now - previous >= 1000 / fps - .5) {
      time += Math.min(now - previous, 100) / 1000
      previous = now
      draw(time, Math.max(0, window.scrollY), pointer, ripple)
    }
    frame = requestAnimationFrame(tick)
  }

  function resume() {
    cancelAnimationFrame(frame)
    if (!visible || document.hidden) return
    if (reduced.matches) {
      draw(0, 0)
      return
    }
    previous = performance.now()
    frame = requestAnimationFrame(tick)
  }

  function resize() {
    draw = createTerrain(ctx, el.clientWidth, el.clientHeight)
    resume()
  }

  function interact(event: Event) {
    if (reduced.matches) return
    active = performance.now()
    if (event instanceof MouseEvent) {
      const point = { x: event.clientX, y: event.clientY, time }
      if (event.type === 'click') ripple = point
      else pointer = point
    }
  }

  const observer = new IntersectionObserver(([entry]) => {
    if (visible !== entry.isIntersecting) {
      visible = entry.isIntersecting
      resume()
    }
  })
  observer.observe(el)
  window.addEventListener('resize', resize, options)
  window.addEventListener('pointermove', interact, options)
  window.addEventListener('click', interact, options)
  window.addEventListener('scroll', interact, options)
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
