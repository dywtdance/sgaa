<script setup lang="ts">
// 极淡的年轮 / 等高线装饰：一组略带起伏的同心闭合曲线，每第 4 圈为加粗的“计曲线”（DESIGN.md 第 2 节的静态版）。
// 路径在组件创建时算一次，之后是纯静态 SVG，不做动画，不拦截指针，对读屏隐藏。
import { computed } from 'vue'

const props = withDefaults(defineProps<{ rings?: number; step?: number; inner?: number; seed?: number }>(), {
  rings: 12,
  step: 44,
  inner: 40,
  seed: 0.9,
})

function ring(r: number, seed: number, n = 36): string {
  const pts: [number, number][] = []
  for (let i = 0; i < n; i++) {
    const a = (2 * Math.PI * i) / n
    const k = 1 + 0.06 * Math.sin(3 * a + seed) + 0.035 * Math.sin(5 * a + seed * 1.7) + 0.02 * Math.cos(7 * a + seed * 0.6)
    pts.push([r * k * Math.cos(a) * 1.08, r * k * Math.sin(a)])
  }
  // Catmull-Rom 转三次贝塞尔，得到平滑闭合曲线
  const f = (v: number) => v.toFixed(1)
  let d = `M${f(pts[0][0])} ${f(pts[0][1])}`
  for (let i = 0; i < n; i++) {
    const p0 = pts[(i - 1 + n) % n]
    const p1 = pts[i]
    const p2 = pts[(i + 1) % n]
    const p3 = pts[(i + 2) % n]
    d += `C${f(p1[0] + (p2[0] - p0[0]) / 6)} ${f(p1[1] + (p2[1] - p0[1]) / 6)} ${f(p2[0] - (p3[0] - p1[0]) / 6)} ${f(p2[1] - (p3[1] - p1[1]) / 6)} ${f(p2[0])} ${f(p2[1])}`
  }
  return d + 'Z'
}

const paths = computed(() =>
  Array.from({ length: props.rings }, (_, i) => ({
    d: ring(props.inner + i * props.step, props.seed + i * 0.35),
    index: (i + 1) % 4 === 0,
  })),
)
const extent = computed(() => Math.ceil((props.inner + props.rings * props.step) * 1.25))
</script>

<template>
  <svg class="contour-rings" :viewBox="`${-extent} ${-extent} ${extent * 2} ${extent * 2}`" aria-hidden="true" focusable="false">
    <path
      v-for="(p, i) in paths"
      :key="i"
      :d="p.d"
      fill="none"
      :stroke="p.index ? 'rgba(150,58,30,.16)' : 'rgba(150,62,34,.09)'"
      :stroke-width="p.index ? 1.3 : 1"
      vector-effect="non-scaling-stroke"
    />
  </svg>
</template>

<style scoped>
.contour-rings {
  display: block;
  pointer-events: none;
}
</style>
