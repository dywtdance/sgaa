// 沿用方向 A 的固定种子和双尺度噪声，首帧与减弱动态模式使用相同地形。
const permutation = Uint8Array.from({ length: 256 }, (_, i) => i)
let seed = 1958
function random() {
  seed = (seed * 16807) % 2147483647
  return seed
}
for (let i = 255; i > 0; i--) {
  const j = random() % (i + 1)
  const value = permutation[i]
  permutation[i] = permutation[j]
  permutation[j] = value
}
const heights = Float32Array.from({ length: 256 }, () => 2 * random() / 2147483647 - 1)

function height(x: number, y: number) {
  return heights[permutation[(permutation[x & 255] + y) & 255]]
}

function smooth(t: number) {
  return t * t * (3 - 2 * t)
}

function noise(x: number, y: number) {
  const i = Math.floor(x)
  const j = Math.floor(y)
  const u = smooth(x - i)
  const v = smooth(y - j)
  const a = height(i, j) * (1 - u) + height(i + 1, j) * u
  const b = height(i, j + 1) * (1 - u) + height(i + 1, j + 1) * u
  return a * (1 - v) + b * v
}

type Point = { x: number; y: number; time: number }

export function createTerrain(ctx: CanvasRenderingContext2D, width: number, height: number) {
  const small = width < 760
  const scale = small ? 300 : 440
  const step = small ? 16 : 12
  const columns = Math.ceil(width / step) + 1
  const rows = Math.ceil(height / step) + 1
  const grid = new Float32Array(rows * columns)
  const ratio = Math.min(devicePixelRatio, small ? 1.5 : 2)
  ctx.canvas.width = Math.round(width * ratio)
  ctx.canvas.height = Math.round(height * ratio)
  ctx.setTransform(ratio, 0, 0, ratio, 0, 0)

  return (t: number, scroll: number, pointer?: Point, ripple?: Point) => {
    const cx = width * (small ? .78 : .74)
    const cy = height * (small ? .2 : .38) - scroll * .12
    const progress = Math.min(1, scroll / Math.max(1, document.documentElement.scrollHeight - height))
    const density = (small ? 5.2 : 6.4) * (1 + progress * .22)
    const strength = pointer ? Math.exp(-3 * (t - pointer.time)) : 0
    const age = ripple ? t - ripple.time : Infinity

    for (let i = 0; i < grid.length; i++) {
      const x = (i % columns) * step
      const y = Math.floor(i / columns) * step
      const u = x / scale
      const v = y / scale
      let value = noise(u * .85 + t * .018, v * .85 + 3.1 - t * .012) * .9
        + noise(u * 2.1 - t * .026 + 7.7, v * 2.1 + t * .02) * .26
        + Math.sqrt((x - cx) ** 2 + (y - cy) ** 2 * 1.3) * .62 / scale
      if (pointer && strength > .003) {
        const distance = (x - pointer.x) ** 2 + (y - pointer.y) ** 2
        value += strength * .32 * Math.exp(-distance / (small ? 110 : 150) ** 2)
      }
      if (ripple && age < 2) {
        const d = Math.hypot(x - ripple.x, y - ripple.y) - age * 260
        if (Math.abs(d) < 90) value += (1 - age / 2) * .22 * Math.exp(-d * d / 3200) * Math.sin(d / 20)
      }
      grid[i] = (value + scroll * .00042) * density
    }

    // Marching squares：相邻格在共边上使用相同的线性插值，每五条加深一次。
    const minor = new Path2D()
    const major = new Path2D()
    for (let row = 0; row < rows - 1; row++) {
      for (let col = 0; col < columns - 1; col++) {
        const i = row * columns + col
        const a = grid[i], b = grid[i + 1], c = grid[i + columns + 1], d = grid[i + columns]
        const last = Math.max(a, b, c, d)
        const x = col * step
        const y = row * step
        for (let k = Math.ceil(Math.min(a, b, c, d)); k < last; k++) {
          const path = k % 5 ? minor : major
          const mask = (a > k ? 8 : 0) | (b > k ? 4 : 0) | (c > k ? 2 : 0) | (d > k ? 1 : 0)
          const top = x + step * (k - a) / (b - a)
          const right = y + step * (k - b) / (c - b)
          const bottom = x + step * (k - d) / (c - d)
          const left = y + step * (k - a) / (d - a)
          switch (mask) {
            case 1: case 14: case 10:
              path.moveTo(x, left)
              path.lineTo(bottom, y + step)
              break
            case 2: case 13: case 5:
              path.moveTo(bottom, y + step)
              path.lineTo(x + step, right)
              break
            case 3: case 12:
              path.moveTo(x, left)
              path.lineTo(x + step, right)
              break
            case 6: case 9:
              path.moveTo(top, y)
              path.lineTo(bottom, y + step)
              break
          }
          if (mask === 4 || mask === 11 || mask === 10) {
            path.moveTo(top, y)
            path.lineTo(x + step, right)
          }
          if (mask === 7 || mask === 8 || mask === 5) {
            path.moveTo(top, y)
            path.lineTo(x, left)
          }
        }
      }
    }
    ctx.clearRect(0, 0, width, height)
    ctx.lineWidth = 1
    ctx.strokeStyle = small ? 'rgba(150,62,34,.085)' : 'rgba(150,62,34,.075)'
    ctx.stroke(minor)
    ctx.lineWidth = small ? 1.1 : 1.2
    ctx.strokeStyle = 'rgba(150,58,30,.13)'
    ctx.stroke(major)
  }
}
