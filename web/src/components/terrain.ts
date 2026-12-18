// 沿用方向 A（alumni-site）的固定种子和双尺度噪声，首帧与减弱动态模式使用相同地形。
const permutation = Uint8Array.from({ length: 256 }, (_, i) => i)
let seed = 1958
function random() {
  seed = (seed * 16807) % 2147483647
  return seed
}
for (let i = 255; i > 0; i--) {
  const j = random() % (i + 1)
  const value = permutation[i]!
  permutation[i] = permutation[j]!
  permutation[j] = value
}
const heights = Float32Array.from({ length: 256 }, () => 2 * random() / 2147483647 - 1)

function height(x: number, y: number) {
  return heights[permutation[(permutation[x & 255]! + y) & 255]!]!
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

export interface TerrainPointer {
  x: number
  y: number
  strength: number
}

export interface TerrainRipple {
  x: number
  y: number
  a: number
  e: number
}

const GLOW_RADIUS = 360
let glowSprite: HTMLCanvasElement | null | undefined

function getGlowSprite(): HTMLCanvasElement | null {
  if (glowSprite !== undefined) return glowSprite
  if (typeof document === 'undefined') {
    glowSprite = null
    return null
  }
  const sprite = document.createElement('canvas')
  sprite.width = 256
  sprite.height = 256
  const g = sprite.getContext('2d')
  if (!g) {
    glowSprite = null
    return null
  }
  const grad = g.createRadialGradient(128, 128, 0, 128, 128, 128)
  grad.addColorStop(0, 'rgba(218, 112, 68, .28)')
  grad.addColorStop(0.32, 'rgba(224, 130, 80, .15)')
  grad.addColorStop(0.65, 'rgba(230, 148, 94, .045)')
  grad.addColorStop(1, 'rgba(218, 112, 68, 0)')
  g.fillStyle = grad
  g.fillRect(0, 0, 256, 256)
  glowSprite = sprite
  return glowSprite
}

export function createTerrain(ctx: CanvasRenderingContext2D, width: number, height: number) {
  const small = width < 760
  const scale = small ? 300 : 440
  const step = small ? 16 : 12
  const columns = Math.ceil(width / step) + 1
  const rows = Math.ceil(height / step) + 1
  const grid = new Float32Array(rows * columns)
  const ratio = Math.min(devicePixelRatio || 1, small ? 1.5 : 2)
  ctx.canvas.width = Math.round(width * ratio)
  ctx.canvas.height = Math.round(height * ratio)
  ctx.setTransform(ratio, 0, 0, ratio, 0, 0)
  const glow = getGlowSprite()
  const radiusSq = (small ? 125 : 185) ** 2

  return (
    t: number,
    scroll: number,
    densityScale = 1,
    pointer?: TerrainPointer,
    ripples: readonly TerrainRipple[] = [],
    showGlow = false,
  ) => {
    const cx = width * (small ? 0.78 : 0.74)
    const cy = height * (small ? 0.2 : 0.38) - scroll * 0.12
    const density = (small ? 5.2 : 6.4) * densityScale
    const ps = pointer ? pointer.strength : 0
    const px = pointer ? pointer.x : -9999
    const py = pointer ? pointer.y : -9999
    const rippleCount = ripples.length

    for (let i = 0; i < grid.length; i++) {
      const x = (i % columns) * step
      const y = Math.floor(i / columns) * step
      const u = x / scale
      const v = y / scale
      let value = noise(u * 0.85 + t * 0.018, v * 0.85 + 3.1 - t * 0.012) * 0.9
        + noise(u * 2.1 - t * 0.026 + 7.7, v * 2.1 + t * 0.02) * 0.26
        + Math.sqrt((x - cx) ** 2 + (y - cy) ** 2 * 1.3) * 0.62 / scale
      if (ps > 0.003) {
        const dx = x - px
        const dy = y - py
        value += ps * 0.58 * Math.exp(-(dx * dx + dy * dy) / radiusSq)
      }
      for (let r = 0; r < rippleCount; r++) {
        const q = ripples[r]!
        const d = Math.hypot(x - q.x, y - q.y) - q.a * 270
        if (d > -110 && d < 110) {
          value += q.e * 0.36 * Math.exp(-d * d / 4200) * Math.sin(d / 22)
        }
      }
      grid[i] = (value + scroll * 0.00042) * density
    }

    // Marching squares：相邻格在共边上使用相同的线性插值，每五条加深一次（计曲线）。
    const minor = new Path2D()
    const major = new Path2D()
    for (let row = 0; row < rows - 1; row++) {
      for (let col = 0; col < columns - 1; col++) {
        const i = row * columns + col
        const a = grid[i]!, b = grid[i + 1]!, c = grid[i + columns + 1]!, d = grid[i + columns]!
        const last = Math.max(a, b, c, d)
        const x = col * step
        const y = row * step
        for (let k = Math.ceil(Math.min(a, b, c, d)); k < last; k++) {
          const path = ((k % 5) + 5) % 5 === 0 ? major : minor
          const mask = (a > k ? 8 : 0) | (b > k ? 4 : 0) | (c > k ? 2 : 0) | (d > k ? 1 : 0)
          if (mask === 0 || mask === 15) continue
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

    ctx.setTransform(ratio, 0, 0, ratio, 0, 0)
    ctx.clearRect(0, 0, width, height)
    if (showGlow && glow && ps > 0.01) {
      ctx.globalAlpha = ps
      ctx.drawImage(glow, px - GLOW_RADIUS, py - GLOW_RADIUS, GLOW_RADIUS * 2, GLOW_RADIUS * 2)
      ctx.globalAlpha = 1
    }
    ctx.lineJoin = 'round'
    ctx.lineWidth = 1
    ctx.strokeStyle = small ? 'rgba(150,62,34,.10)' : 'rgba(150,62,34,.095)'
    ctx.stroke(minor)
    ctx.lineWidth = small ? 1.15 : 1.25
    ctx.strokeStyle = 'rgba(150,58,30,.165)'
    ctx.stroke(major)
  }
}
