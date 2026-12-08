<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Check, Eye, EyeOff, Lock, User, X } from 'lucide-vue-next'
import companyLogoUrl from '@/assets/logo.png'
import heroHandCardUrl from '@/assets/login-hero-hand-card.jpg'
import { useAuthStore } from '@/stores/auth'

type SubmitState = 'idle' | 'verifying' | 'success' | 'error'
type Stage3State = 'idle' | 'pending' | 'active'

interface NeuralNode {
  x: number
  y: number
  nx: number
  ny: number
  isHub: boolean
  isCyan: boolean
  phase: number
  speed: number
}

interface NeuralEdge {
  a: number
  b: number
  strength: number
  accent: boolean
}

interface NeuralLayerConfig {
  layers: number
  perLayer: number
  maxDistRatio: number
  opacityMul: number
}

interface NeuralLayerInstance {
  rebuild: () => void
  draw: (now: number, isDark: boolean, centerDim: boolean) => void
}

const S_CURVE_SEAM_PATH = 'M 56 0 C 61 30, 44 68, 49 100'

function sampleSCurvePoints(): [number, number][] {
  const pts: [number, number][] = []
  const steps = 16
  for (let i = 0; i <= steps; i += 1) {
    const t = i / steps
    const inv = 1 - t
    const x =
      inv * inv * inv * 56 +
      3 * inv * inv * t * 61 +
      3 * inv * t * t * 44 +
      t * t * t * 49
    const y =
      3 * inv * inv * t * 30 +
      3 * inv * t * t * 68 +
      t * t * t * 100
    pts.push([x, y])
  }
  return pts
}

const S_CURVE_PTS = sampleSCurvePoints()

function easeOutExpo(t: number): number {
  if (t <= 0) return 0
  if (t >= 1) return 1
  const x1 = 0.22
  const y1 = 1.0
  const x2 = 0.36
  const y2 = 1.0
  let u = t
  for (let i = 0; i < 6; i += 1) {
    const inv = 1 - u
    const x = 3 * inv * inv * u * x1 + 3 * inv * u * u * x2 + u * u * u
    const dx = 3 * inv * inv * x1 + 6 * inv * u * (x2 - x1) + 3 * u * u * (1 - x2)
    if (Math.abs(x - t) < 1e-5 || Math.abs(dx) < 1e-6) break
    u = Math.max(0, Math.min(1, u - (x - t) / dx))
  }
  const inv = 1 - u
  return 3 * inv * inv * u * y1 + 3 * inv * u * u * y2 + u * u * u
}

function buildSplitLeftClip(pts: [number, number][], p: number): string {
  const poly: string[] = []
  for (let i = 0; i < pts.length; i += 1) {
    const rx = Math.min(100, pts[i][0] + 4 * p)
    poly.push(`${rx.toFixed(2)}% ${pts[i][1].toFixed(2)}%`)
  }
  for (let i = pts.length - 1; i >= 0; i -= 1) {
    const lx = pts[i][0] * (1 - p)
    poly.push(`${lx.toFixed(2)}% ${pts[i][1].toFixed(2)}%`)
  }
  return `polygon(${poly.join(', ')})`
}

function buildSplitRightClip(pts: [number, number][], p: number): string {
  if (window.innerWidth < 1024) {
    const leftX = (50 * (1 - p)).toFixed(2)
    const rightX = (50 + 50 * p).toFixed(2)
    return `polygon(${leftX}% 0%, ${rightX}% 0%, ${rightX}% 100%, ${leftX}% 100%)`
  }
  const poly: string[] = []
  for (let i = 0; i < pts.length; i += 1) {
    poly.push(`${pts[i][0].toFixed(2)}% ${pts[i][1].toFixed(2)}%`)
  }
  for (let i = pts.length - 1; i >= 0; i -= 1) {
    const rx = pts[i][0] + (100 - pts[i][0]) * p
    poly.push(`${rx.toFixed(2)}% ${pts[i][1].toFixed(2)}%`)
  }
  return `polygon(${poly.join(', ')})`
}

function createNeuralLayer(
  canvasEl: HTMLCanvasElement,
  config: NeuralLayerConfig,
  isReducedMotion: () => boolean,
): NeuralLayerInstance {
  let w = 0
  let h = 0
  let ctx: CanvasRenderingContext2D | null = null
  let nodes: NeuralNode[] = []
  let edges: NeuralEdge[] = []

  function rebuild(): void {
    const rect = canvasEl.getBoundingClientRect()
    w = Math.max(1, rect.width)
    h = Math.max(1, rect.height)
    const dpr = Math.min(window.devicePixelRatio || 1, 2)
    canvasEl.width = Math.ceil(w * dpr)
    canvasEl.height = Math.ceil(h * dpr)
    ctx = canvasEl.getContext('2d')
    if (!ctx) return
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0)

    nodes = []
    const { layers, perLayer } = config
    for (let l = 0; l < layers; l += 1) {
      const u = (l + 0.35) / layers
      for (let i = 0; i < perLayer; i += 1) {
        const v = (i + 0.4) / perLayer
        const jx = Math.sin(l * 2.1 + i * 3.7) * 0.042
        const jy = Math.cos(l * 1.7 - i * 2.9) * 0.055
        const nx = Math.max(0.02, Math.min(0.98, u + jx))
        const ny = Math.max(0.04, Math.min(0.96, v + jy))
        nodes.push({
          x: w * nx,
          y: h * ny,
          nx,
          ny,
          isHub: (l + i) % 5 === 0,
          isCyan: (l * perLayer + i) % 3 === 0,
          phase: (l * 1.37 + i * 2.41) % (Math.PI * 2),
          speed: 0.0014 + ((l + i) % 4) * 0.00045,
        })
      }
    }

    edges = []
    const maxDist = Math.min(w, h) * config.maxDistRatio
    for (let a = 0; a < nodes.length; a += 1) {
      for (let b = a + 1; b < nodes.length; b += 1) {
        const d = Math.hypot(nodes[a].x - nodes[b].x, nodes[a].y - nodes[b].y)
        if (d < maxDist) {
          edges.push({
            a,
            b,
            strength: 1 - d / maxDist,
            accent: (a + b) % 3 === 0,
          })
        }
      }
    }
  }

  function draw(now: number, isDark: boolean, centerDim: boolean): void {
    if (!ctx) return
    ctx.clearRect(0, 0, w, h)

    for (let i = 0; i < edges.length; i += 1) {
      const e = edges[i]
      const na = nodes[e.a]
      const nb = nodes[e.b]
      let dim = 1
      if (centerDim) {
        const mx = (na.nx + nb.nx) * 0.5
        const my = (na.ny + nb.ny) * 0.5
        const dist = Math.hypot(mx - 0.27, my - 0.5)
        dim = Math.max(0.18, Math.min(1, dist * 3.1))
      }
      const alpha = (isDark ? 0.3 : 0.22) * e.strength * dim * config.opacityMul
      ctx.beginPath()
      ctx.moveTo(na.x, na.y)
      ctx.lineTo(nb.x, nb.y)
      ctx.strokeStyle = isDark
        ? e.accent
          ? `rgba(56, 189, 248, ${(alpha * 1.25).toFixed(3)})`
          : `rgba(148, 163, 184, ${alpha.toFixed(3)})`
        : e.accent
          ? `rgba(2, 132, 199, ${(alpha * 1.15).toFixed(3)})`
          : `rgba(100, 116, 139, ${alpha.toFixed(3)})`
      ctx.lineWidth = e.accent ? 1.15 : 0.85
      ctx.stroke()
    }

    const reduced = isReducedMotion()
    for (let i = 0; i < nodes.length; i += 1) {
      const n = nodes[i]
      let dim = 1
      if (centerDim) {
        const dist = Math.hypot(n.nx - 0.27, n.ny - 0.5)
        dim = Math.max(0.22, Math.min(1, dist * 3.0))
      }
      const raw = reduced ? 0.5 : (Math.sin(now * n.speed + n.phase) + 1) * 0.5
      const pulse = Math.pow(raw, 2.2)

      const haloR = (n.isHub ? 9.5 : 5.2) + pulse * (n.isHub ? 10 : 6.5)
      const haloAlpha =
        ((isDark ? 0.12 : 0.09) + pulse * (isDark ? 0.4 : 0.28)) * dim * config.opacityMul

      ctx.beginPath()
      ctx.arc(n.x, n.y, haloR, 0, Math.PI * 2)
      ctx.fillStyle = isDark
        ? n.isCyan
          ? `rgba(56, 189, 248, ${haloAlpha.toFixed(3)})`
          : `rgba(167, 139, 250, ${haloAlpha.toFixed(3)})`
        : n.isCyan
          ? `rgba(14, 165, 233, ${haloAlpha.toFixed(3)})`
          : `rgba(109, 40, 217, ${haloAlpha.toFixed(3)})`
      ctx.fill()

      const coreR = (n.isHub ? 3.0 : 1.9) + pulse * 1.3
      ctx.beginPath()
      ctx.arc(n.x, n.y, coreR, 0, Math.PI * 2)
      ctx.fillStyle = pulse > 0.72 ? '#ffffff' : isDark ? '#e0f2fe' : '#ffffff'
      ctx.globalAlpha = dim * config.opacityMul
      ctx.fill()

      ctx.strokeStyle = isDark
        ? n.isCyan
          ? `rgba(125, 211, 252, ${(0.55 + pulse * 0.45).toFixed(3)})`
          : `rgba(196, 181, 253, ${(0.55 + pulse * 0.45).toFixed(3)})`
        : n.isCyan
          ? `rgba(2, 132, 199, ${(0.42 + pulse * 0.52).toFixed(3)})`
          : `rgba(109, 40, 217, ${(0.38 + pulse * 0.52).toFixed(3)})`
      ctx.lineWidth = 1.1 + pulse * 0.45
      ctx.stroke()
      ctx.globalAlpha = 1
    }
  }

  return { rebuild, draw }
}

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const stageRef = ref<HTMLElement | null>(null)
const leftRevealLayerRef = ref<HTMLElement | null>(null)
const rightRevealLayerRef = ref<HTMLElement | null>(null)
const seamRevealRectRef = ref<SVGRectElement | null>(null)
const leftCanvasRef = ref<HTMLCanvasElement | null>(null)
const rightCanvasRef = ref<HTMLCanvasElement | null>(null)
const heroParallaxRef = ref<HTMLElement | null>(null)

const isSeamIgniting = ref(false)
const stage3State = ref<Stage3State>('idle')
const username = ref('')
const password = ref('')
const showPassword = ref(false)
const rememberCredential = ref(false)
const submitState = ref<SubmitState>('idle')
const feedbackText = ref('')
const feedbackKind = ref<'error' | 'success' | 'info'>('info')

const isSubmitting = computed(
  () => submitState.value === 'verifying' || submitState.value === 'success',
)

let reducedMotion = false
let isUnmounted = false
let rafId: number | null = null
let openingRafId: number | null = null
let stage3Timer: number | null = null
let errorResetTimer: number | null = null
let successDelayTimer: number | null = null
let resizeObserver: ResizeObserver | null = null
let boundStageEl: HTMLElement | null = null
let leftLayer: NeuralLayerInstance | null = null
let rightLayer: NeuralLayerInstance | null = null

let targetRx = 0
let targetRy = 0
let currentRx = 0
let currentRy = 0
let isHoveringHero = false

function drawAllCanvases(now: number): void {
  rightLayer?.draw(now, false, false)
  leftLayer?.draw(now, true, true)
}

function rebuildLayout(): void {
  rightLayer?.rebuild()
  leftLayer?.rebuild()
  if (reducedMotion) drawAllCanvases(0)
}

function setClipPath(el: HTMLElement, value: string): void {
  el.style.clipPath = value
  if (value) {
    el.style.setProperty('-webkit-clip-path', value)
  } else {
    el.style.removeProperty('-webkit-clip-path')
  }
}

function clearOpeningTimers(): void {
  if (openingRafId !== null) {
    cancelAnimationFrame(openingRafId)
    openingRafId = null
  }
  if (stage3Timer !== null) {
    clearTimeout(stage3Timer)
    stage3Timer = null
  }
}

function finishOpeningCleanly(): void {
  const leftLayerEl = leftRevealLayerRef.value
  const rightLayerEl = rightRevealLayerRef.value
  const seamRectEl = seamRevealRectRef.value
  if (leftLayerEl) {
    setClipPath(leftLayerEl, '')
    leftLayerEl.style.opacity = ''
  }
  if (rightLayerEl) {
    setClipPath(rightLayerEl, '')
  }
  if (seamRectEl) {
    seamRectEl.setAttribute('y', '0')
    seamRectEl.setAttribute('height', '100')
  }
  isSeamIgniting.value = false
}

function playOpeningChoreography(): void {
  clearOpeningTimers()

  if (reducedMotion) {
    stage3State.value = 'idle'
    finishOpeningCleanly()
    return
  }

  const leftLayerEl = leftRevealLayerRef.value
  const rightLayerEl = rightRevealLayerRef.value
  const seamRectEl = seamRevealRectRef.value
  if (!leftLayerEl || !rightLayerEl || !seamRectEl) return

  stage3State.value = 'pending'
  isSeamIgniting.value = true

  seamRectEl.setAttribute('y', '50')
  seamRectEl.setAttribute('height', '0')
  leftLayerEl.style.opacity = '0'
  setClipPath(leftLayerEl, buildSplitLeftClip(S_CURVE_PTS, 0))
  setClipPath(rightLayerEl, buildSplitRightClip(S_CURVE_PTS, 0))

  let stage3Fired = false
  const startTime = performance.now()

  const step = (now: number): void => {
    const elapsed = now - startTime

    const s1 = easeOutExpo(Math.min(1, elapsed / 240))
    const span = 100 * s1
    const curY = Math.max(0, 50 - span * 0.5)
    seamRectEl.setAttribute('y', curY.toFixed(2))
    seamRectEl.setAttribute('height', Math.max(0.01, span).toFixed(2))

    const s2Raw = Math.max(0, Math.min(1, (elapsed - 180) / 720))
    const s2 = easeOutExpo(s2Raw)
    if (s2Raw > 0) {
      leftLayerEl.style.opacity = Math.min(1, s2Raw * 4.5).toFixed(3)
      setClipPath(leftLayerEl, buildSplitLeftClip(S_CURVE_PTS, s2))
      setClipPath(rightLayerEl, buildSplitRightClip(S_CURVE_PTS, s2))
    }

    if (elapsed >= 280 && isSeamIgniting.value) {
      isSeamIgniting.value = false
    }

    if (!stage3Fired && elapsed >= 380) {
      stage3Fired = true
      stage3State.value = 'active'
    }

    if (elapsed < 920) {
      openingRafId = requestAnimationFrame(step)
    } else {
      openingRafId = null
      finishOpeningCleanly()
    }
  }

  openingRafId = requestAnimationFrame(step)

  stage3Timer = window.setTimeout(() => {
    stage3State.value = 'idle'
    stage3Timer = null
  }, 1500)
}

function handleStagePointerMove(e: PointerEvent): void {
  if (e.pointerType !== 'mouse' || window.innerWidth < 1024) return
  const halfW = window.innerWidth * 0.54
  if (e.clientX > halfW + 70) {
    targetRx = 0
    targetRy = 0
    isHoveringHero = false
    return
  }
  const nx = Math.max(-1, Math.min(1, (e.clientX / halfW - 0.5) * 2))
  const ny = Math.max(-1, Math.min(1, (e.clientY / window.innerHeight - 0.5) * 2))
  targetRy = nx * 4
  targetRx = -ny * 3.5
  isHoveringHero = true
}

function handleStagePointerLeave(): void {
  targetRx = 0
  targetRy = 0
  isHoveringHero = false
}

function updateParallax(): void {
  const parallaxEl = heroParallaxRef.value
  if (!parallaxEl) return
  currentRx += (targetRx - currentRx) * 0.08
  currentRy += (targetRy - currentRy) * 0.08
  if (isHoveringHero || Math.abs(currentRx) > 0.01 || Math.abs(currentRy) > 0.01) {
    parallaxEl.style.transform = `rotateX(${currentRx.toFixed(2)}deg) rotateY(${currentRy.toFixed(2)}deg)`
  } else if (parallaxEl.style.transform) {
    parallaxEl.style.transform = ''
  }
}

function tick(now: number): void {
  drawAllCanvases(now)
  updateParallax()
  if (!reducedMotion) {
    rafId = requestAnimationFrame(tick)
  }
}

function handleRememberChange(): void {
  if (!rememberCredential.value) {
    authStore.clearRememberedCredential()
  }
}

async function handleSubmit(): Promise<void> {
  if (submitState.value === 'verifying' || submitState.value === 'success') return

  if (errorResetTimer !== null) {
    clearTimeout(errorResetTimer)
    errorResetTimer = null
  }

  const trimmedUser = username.value.trim()
  if (!trimmedUser || !password.value) {
    feedbackKind.value = 'error'
    feedbackText.value = '请输入账号和密码'
    return
  }

  feedbackText.value = ''
  submitState.value = 'verifying'

  try {
    await authStore.login({ username: trimmedUser, password: password.value })
    if (rememberCredential.value) {
      authStore.saveRememberedCredential(trimmedUser, password.value)
    } else {
      authStore.clearRememberedCredential()
    }
  } catch (err) {
    if (isUnmounted) return
    submitState.value = 'error'
    feedbackKind.value = 'error'
    feedbackText.value = err instanceof Error ? err.message : '登录失败，请重试'
    errorResetTimer = window.setTimeout(() => {
      submitState.value = 'idle'
      errorResetTimer = null
    }, 850)
    return
  }

  /* 登录成功后显示绿色校验状态，并并行预加载 /getInfo 与 /getRouters */
  submitState.value = 'success'
  const minVisualDelay = new Promise<void>((resolve) => {
    successDelayTimer = window.setTimeout(() => {
      successDelayTimer = null
      resolve()
    }, reducedMotion ? 120 : 400)
  })

  try {
    await Promise.all([authStore.initSession(), minVisualDelay])
    if (isUnmounted) return
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/dashboard'
    await router.replace(redirect.startsWith('/') && redirect !== '/login' ? redirect : '/dashboard')
  } catch (err) {
    if (isUnmounted) return
    authStore.clearSession()
    submitState.value = 'error'
    feedbackKind.value = 'error'
    feedbackText.value =
      err instanceof Error ? `初始化工作台失败：${err.message}` : '初始化工作台失败，请重新登录'
    errorResetTimer = window.setTimeout(() => {
      submitState.value = 'idle'
      errorResetTimer = null
    }, 900)
  }
}

onMounted(() => {
  reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches

  /* 记住密码优先于上次账号名，localStorage 里只存账号与密码两项 */
  const remembered = authStore.getRememberedCredential()
  if (remembered) {
    rememberCredential.value = true
    username.value = remembered.username
    password.value = remembered.password
  } else if (!username.value) {
    username.value = authStore.getLastUsername()
  }

  if (rightCanvasRef.value) {
    rightLayer = createNeuralLayer(
      rightCanvasRef.value,
      { layers: 4, perLayer: 3, maxDistRatio: 0.36, opacityMul: 0.85 },
      () => reducedMotion,
    )
  }
  if (leftCanvasRef.value) {
    leftLayer = createNeuralLayer(
      leftCanvasRef.value,
      { layers: 4, perLayer: 3, maxDistRatio: 0.34, opacityMul: 0.6 },
      () => reducedMotion,
    )
  }

  if (stageRef.value) {
    boundStageEl = stageRef.value
    resizeObserver = new ResizeObserver(rebuildLayout)
    resizeObserver.observe(boundStageEl)
    if (!reducedMotion) {
      boundStageEl.addEventListener('pointermove', handleStagePointerMove)
      boundStageEl.addEventListener('pointerleave', handleStagePointerLeave)
    }
  }

  window.addEventListener('resize', rebuildLayout)

  rebuildLayout()
  playOpeningChoreography()

  if (reducedMotion) {
    drawAllCanvases(0)
  } else {
    rafId = requestAnimationFrame(tick)
  }
})

onBeforeUnmount(() => {
  isUnmounted = true
  clearOpeningTimers()
  if (rafId !== null) {
    cancelAnimationFrame(rafId)
    rafId = null
  }
  if (errorResetTimer !== null) {
    clearTimeout(errorResetTimer)
    errorResetTimer = null
  }
  if (successDelayTimer !== null) {
    clearTimeout(successDelayTimer)
    successDelayTimer = null
  }
  resizeObserver?.disconnect()
  resizeObserver = null
  window.removeEventListener('resize', rebuildLayout)
  if (boundStageEl) {
    boundStageEl.removeEventListener('pointermove', handleStagePointerMove)
    boundStageEl.removeEventListener('pointerleave', handleStagePointerLeave)
    boundStageEl = null
  }
})
</script>

<template>
  <div
    ref="stageRef"
    class="login-stage"
    :class="{
      'is-seam-igniting': isSeamIgniting,
      'is-stage3-pending': stage3State === 'pending',
      'is-stage3-active': stage3State === 'active',
    }"
  >
    <svg width="0" height="0" style="position: absolute; pointer-events: none" aria-hidden="true">
      <defs>
        <clipPath id="sCurveLeftClip" clipPathUnits="objectBoundingBox">
          <path d="M 0 0 L 0.56 0 C 0.61 0.30, 0.44 0.68, 0.49 1 L 0 1 Z" />
        </clipPath>
      </defs>
    </svg>

    <div ref="rightRevealLayerRef" class="right-reveal-layer" aria-hidden="true">
      <div class="right-ice-backdrop" />
      <canvas ref="rightCanvasRef" class="neural-canvas right-neural-canvas" />
    </div>

    <header class="outer-brand">
      <div class="logo-glass-badge">
        <img :src="companyLogoUrl" alt="恒宝 Logo" class="hb-exact-logo" draggable="false" />
      </div>
      <div>
        <div class="brand-title">生产规范星图</div>
        <div class="brand-sub">HENGBAO SPEC ATLAS</div>
      </div>
    </header>

    <div ref="leftRevealLayerRef" class="left-reveal-layer">
      <div class="left-hero-wrap">
        <aside class="left-hero-panel" aria-label="深空夜耀 · 智能卡主视觉">
          <canvas ref="leftCanvasRef" class="neural-canvas left-neural-canvas" aria-hidden="true" />

          <div class="left-bottom-scrim" aria-hidden="true" />

          <div class="left-hero-stage" aria-hidden="true">
            <div ref="heroParallaxRef" class="hero-parallax-box">
              <div class="hero-float-box">
                <div class="hero-mask-radial">
                  <img
                    class="hero-img"
                    :src="heroHandCardUrl"
                    alt="3D 陶瓷雕塑手托悬浮智能卡"
                    draggable="false"
                  />
                </div>
                <span class="hero-mote mote-1" />
                <span class="hero-mote mote-2" />
                <span class="hero-mote mote-3" />
              </div>
            </div>
          </div>

          <div class="hero-bottom-copy">
            <p class="hero-slogan">数字驱动 · 掌控智能卡未来</p>
            <div class="hero-tags">
              <span class="hero-tag"><span class="hero-tag-dot" />ISO/IEC 7816</span>
              <span class="hero-tag"><span class="hero-tag-dot" />芯片个人化</span>
              <span class="hero-tag"><span class="hero-tag-dot" />规范版本化</span>
            </div>
            <div class="hero-brand-line">
              <span class="hero-mono">HENGBAO · SMART CARD</span>
              <span class="hero-dot" aria-hidden="true" />
              <span>PRODUCTION SPEC ATLAS</span>
            </div>
          </div>
        </aside>
      </div>
    </div>

    <svg
      class="seam-svg"
      viewBox="0 0 100 100"
      preserveAspectRatio="none"
      aria-hidden="true"
    >
      <defs>
        <linearGradient id="seamGradEnergy" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stop-color="#8b5cf6" stop-opacity="0.32" />
          <stop offset="32%" stop-color="#a78bfa" stop-opacity="0.88" />
          <stop offset="50%" stop-color="#7dd3fc" stop-opacity="1" />
          <stop offset="72%" stop-color="#a78bfa" stop-opacity="0.9" />
          <stop offset="100%" stop-color="#6344c6" stop-opacity="0.36" />
        </linearGradient>
        <clipPath id="seamRevealClip">
          <rect ref="seamRevealRectRef" x="0" y="0" width="100" height="100" />
        </clipPath>
      </defs>

      <g clip-path="url(#seamRevealClip)">
        <path class="seam-aura" :d="S_CURVE_SEAM_PATH" vector-effect="non-scaling-stroke" />
        <path class="seam-hairline" :d="S_CURVE_SEAM_PATH" vector-effect="non-scaling-stroke" />
      </g>
    </svg>

    <main class="right-form-region">
      <div class="login-card-shell">
        <section class="login-transparent-card">
          <div class="morning-sweep" aria-hidden="true" />

          <div class="card-inner">
            <div class="card-header">
              <div>
                <div class="form-eyebrow">
                  <span class="eyebrow-dot" />
                  <span>Aura Secure Access</span>
                </div>
                <h1 class="form-title">系统登录</h1>
                <p class="form-desc">进入生产规范星图协同工作台</p>
              </div>

              <div class="chip-emblem" title="HENGBAO · ISO/IEC 7816 智能卡核心" aria-hidden="true">
                <svg width="38" height="28" viewBox="0 0 62 46" fill="none" class="chip-gold-svg">
                  <defs>
                    <linearGradient
                      id="loginChipGold"
                      x1="0"
                      y1="0"
                      x2="62"
                      y2="46"
                      gradientUnits="userSpaceOnUse"
                    >
                      <stop offset="0%" stop-color="#fef9c3" />
                      <stop offset="35%" stop-color="#fcd34d" />
                      <stop offset="70%" stop-color="#d97706" />
                      <stop offset="100%" stop-color="#fde68a" />
                    </linearGradient>
                  </defs>
                  <rect
                    x="1"
                    y="1"
                    width="60"
                    height="44"
                    rx="8"
                    fill="url(#loginChipGold)"
                    stroke="#b45309"
                    stroke-opacity="0.52"
                    stroke-width="1.4"
                  />
                  <path
                    d="M 21 1.5 V 44.5 M 41 1.5 V 44.5 M 1.5 16 H 21 M 1.5 30 H 21 M 41 16 H 60.5 M 41 30 H 60.5 M 21 23 H 41"
                    stroke="#78350f"
                    stroke-opacity="0.46"
                    stroke-width="1.35"
                  />
                  <rect
                    x="24.5"
                    y="11"
                    width="13"
                    height="24"
                    rx="3"
                    stroke="#78350f"
                    stroke-opacity="0.34"
                    stroke-width="1.1"
                    fill="none"
                  />
                </svg>
                <svg width="18" height="18" viewBox="0 0 24 24" fill="none" class="chip-nfc-svg">
                  <path
                    d="M 6.5 16.5 A 6.5 6.5 0 0 1 6.5 7.5"
                    stroke="currentColor"
                    stroke-width="1.9"
                    stroke-linecap="round"
                  />
                  <path
                    d="M 10.5 18.8 A 10 10 0 0 1 10.5 5.2"
                    stroke="currentColor"
                    stroke-width="1.9"
                    stroke-linecap="round"
                  />
                  <path
                    d="M 14.5 21 A 13.5 13.5 0 0 1 14.5 3"
                    stroke="currentColor"
                    stroke-width="1.9"
                    stroke-linecap="round"
                  />
                </svg>
              </div>
            </div>

            <form class="form-stack" novalidate @submit.prevent="handleSubmit">
              <div>
                <label for="login-username" class="form-label">账号</label>
                <div class="input-wrap">
                  <User :size="16" class="input-icon" aria-hidden="true" />
                  <input
                    id="login-username"
                    v-model="username"
                    type="text"
                    name="username"
                    autocomplete="username"
                    placeholder="请输入企业账号"
                    class="glass-input"
                    :disabled="isSubmitting"
                  />
                </div>
              </div>

              <div>
                <label for="login-password" class="form-label">密码</label>
                <div class="input-wrap">
                  <Lock :size="16" class="input-icon" aria-hidden="true" />
                  <input
                    id="login-password"
                    v-model="password"
                    :type="showPassword ? 'text' : 'password'"
                    name="password"
                    autocomplete="current-password"
                    placeholder="请输入登录密码"
                    class="glass-input has-toggle"
                    :disabled="isSubmitting"
                  />
                  <button
                    type="button"
                    class="pwd-eye-btn"
                    :aria-label="showPassword ? '隐藏密码' : '显示密码'"
                    :aria-pressed="showPassword"
                    title="显示/隐藏密码"
                    :disabled="isSubmitting"
                    @click="showPassword = !showPassword"
                  >
                    <EyeOff v-if="showPassword" :size="15" />
                    <Eye v-else :size="15" />
                  </button>
                </div>
              </div>

              <div class="remember-row">
                <label class="remember-label">
                  <input
                    v-model="rememberCredential"
                    type="checkbox"
                    class="remember-check"
                    :disabled="isSubmitting"
                    @change="handleRememberChange"
                  />
                  <span>记住密码</span>
                </label>
              </div>

              <div class="submit-wrap">
                <button
                  type="submit"
                  class="submit-btn"
                  :class="{
                    'is-verifying': submitState === 'verifying',
                    'is-success': submitState === 'success',
                    'is-error': submitState === 'error',
                  }"
                  :disabled="isSubmitting"
                >
                  <template v-if="submitState === 'verifying'">
                    <span>验证中...</span>
                  </template>
                  <template v-else-if="submitState === 'success'">
                    <Check :size="16" :stroke-width="2.6" />
                    <span>验证通过</span>
                  </template>
                  <template v-else-if="submitState === 'error'">
                    <X :size="16" :stroke-width="2.6" />
                    <span>验证失败</span>
                  </template>
                  <template v-else>
                    <span>登 录</span>
                  </template>
                </button>

                <div
                  class="feedback-row"
                  :class="{
                    'is-err': feedbackKind === 'error' && feedbackText,
                    'is-ok': feedbackKind === 'success' && feedbackText,
                  }"
                  role="status"
                  aria-live="polite"
                >
                  {{ feedbackText }}
                </div>
              </div>
            </form>
          </div>
        </section>
      </div>
    </main>
  </div>
</template>

<style scoped>
.login-stage {
  color-scheme: light;
  --brand-primary: #6344c6;
  --brand-primary-hover: #7355d6;
  --brand-primary-active: #5133b0;
  --text-primary: #182038;
  --text-secondary: #475272;
  --text-muted: #727d9b;
  --status-danger-text: #be123c;
  --status-success-text: #0f7a52;
  --ease-out-expo: cubic-bezier(0.22, 1, 0.36, 1);

  position: relative;
  isolation: isolate;
  width: 100vw;
  height: 100vh;
  overflow: hidden;
  color: var(--text-primary);
  background:
    radial-gradient(620px 620px at 52% 50%, rgba(124, 58, 237, 0.14), transparent 64%),
    radial-gradient(480px 480px at 52% 50%, rgba(56, 189, 248, 0.08), transparent 58%),
    #070a18;
}

.neural-canvas {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
}

.right-reveal-layer {
  position: absolute;
  inset: 0;
  z-index: 2;
  overflow: hidden;
  pointer-events: none;
}

.right-ice-backdrop {
  position: absolute;
  inset: 0;
  background:
    radial-gradient(920px 560px at 18% 18%, rgba(56, 189, 248, 0.14), transparent 64%),
    radial-gradient(860px 540px at 86% 84%, rgba(99, 102, 241, 0.13), transparent 64%),
    radial-gradient(640px 440px at 82% 14%, rgba(14, 165, 233, 0.09), transparent 60%),
    linear-gradient(142deg, #f7f9fc 0%, #eef2f8 52%, #e4ebf5 100%);
}

.right-neural-canvas {
  z-index: 3;
}

.left-reveal-layer {
  position: absolute;
  inset: 0;
  z-index: 10;
  pointer-events: none;
}

.left-hero-wrap {
  position: absolute;
  inset: 0;
  pointer-events: none;
  filter: drop-shadow(12px 0 30px rgba(14, 10, 42, 0.26));
  transition:
    filter 0.38s ease,
    opacity 0.28s ease;
}

.left-hero-panel {
  position: absolute;
  inset: 0;
  overflow: hidden;
  pointer-events: auto;
  background:
    radial-gradient(580px 480px at 31% 45%, rgba(124, 58, 237, 0.19), transparent 70%),
    radial-gradient(460px 400px at 14% 88%, rgba(56, 189, 248, 0.11), transparent 70%),
    linear-gradient(155deg, #0d0a1f 0%, #110d29 52%, #0b0c20 100%);
  clip-path: url(#sCurveLeftClip);
  -webkit-clip-path: url(#sCurveLeftClip);
}

.left-neural-canvas {
  z-index: 4;
}

.left-bottom-scrim {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 210px;
  z-index: 12;
  pointer-events: none;
  background: linear-gradient(
    to top,
    rgba(11, 12, 30, 0.86) 0%,
    rgba(11, 12, 30, 0.44) 55%,
    transparent 100%
  );
}

.outer-brand {
  position: fixed;
  top: 22px;
  left: 34px;
  z-index: 45;
  display: flex;
  align-items: center;
  gap: 12px;
  user-select: none;
  transition:
    top 0.32s var(--ease-out-expo),
    left 0.32s var(--ease-out-expo);
}

.logo-glass-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: 11px;
  background: linear-gradient(
    145deg,
    rgba(255, 255, 255, 0.96) 0%,
    rgba(244, 240, 255, 0.88) 100%
  );
  backdrop-filter: blur(12px) saturate(145%);
  -webkit-backdrop-filter: blur(12px) saturate(145%);
  border: 1px solid rgba(255, 255, 255, 0.92);
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.98),
    0 8px 18px -6px rgba(18, 8, 46, 0.34);
}

.hb-exact-logo {
  width: 25px;
  height: 23px;
  object-fit: contain;
  filter: hue-rotate(54deg) saturate(1.18) brightness(0.95);
}

.brand-title {
  font-size: 16.5px;
  font-weight: 700;
  letter-spacing: 0.01em;
  color: #f8fafc;
  transition: color 0.3s ease;
}

.brand-sub {
  font-size: 10.5px;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  color: rgba(226, 218, 255, 0.72);
  letter-spacing: 0.12em;
  transition: color 0.3s ease;
}

.left-hero-stage {
  position: absolute;
  top: 78px;
  bottom: 114px;
  left: 16px;
  width: 48%;
  z-index: 8;
  display: flex;
  align-items: center;
  justify-content: center;
  perspective: 1100px;
  pointer-events: none;
  transition:
    width 0.35s var(--ease-out-expo),
    left 0.35s var(--ease-out-expo);
}

.hero-parallax-box {
  position: relative;
  width: max(250px, min(460px, 32.5vw, calc(100vh - 220px)));
  aspect-ratio: 1 / 1;
  transform-style: preserve-3d;
  transition: transform 0.22s var(--ease-out-expo);
  will-change: transform;
}

.hero-float-box {
  position: relative;
  width: 100%;
  height: 100%;
  animation: heroLevitate 6.4s ease-in-out infinite;
}

@keyframes heroLevitate {
  0%,
  100% {
    transform: translateY(0px);
  }
  50% {
    transform: translateY(-9px);
  }
}

.hero-mask-radial {
  position: relative;
  width: 100%;
  height: 100%;
  -webkit-mask-image: radial-gradient(
    closest-side at 50% 50%,
    #000000 64%,
    rgba(0, 0, 0, 0.86) 77%,
    rgba(0, 0, 0, 0.36) 89%,
    transparent 99%
  );
  mask-image: radial-gradient(
    closest-side at 50% 50%,
    #000000 64%,
    rgba(0, 0, 0, 0.86) 77%,
    rgba(0, 0, 0, 0.36) 89%,
    transparent 99%
  );
}

.hero-img {
  position: relative;
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
  user-select: none;
  -webkit-user-drag: none;
}

.hero-mote {
  position: absolute;
  border-radius: 50%;
  pointer-events: none;
  opacity: 0.72;
}

.mote-1 {
  top: 15%;
  left: 20%;
  width: 5px;
  height: 5px;
  background: #7dd3fc;
  box-shadow: 0 0 12px 3px rgba(56, 189, 248, 0.55);
  animation: motePulse 4.2s ease-in-out infinite;
}

.mote-2 {
  top: 26%;
  right: 12%;
  width: 4px;
  height: 4px;
  background: #c4b5fd;
  box-shadow: 0 0 10px 3px rgba(167, 139, 250, 0.52);
  animation: motePulse 5.1s ease-in-out -1.4s infinite;
}

.mote-3 {
  bottom: 32%;
  left: 11%;
  width: 4px;
  height: 4px;
  background: #a5b4fc;
  box-shadow: 0 0 10px 2px rgba(129, 140, 248, 0.45);
  animation: motePulse 4.7s ease-in-out -2.6s infinite;
}

@keyframes motePulse {
  0%,
  100% {
    opacity: 0.35;
    transform: scale(0.85);
  }
  50% {
    opacity: 0.95;
    transform: scale(1.25);
  }
}

.hero-bottom-copy {
  position: absolute;
  bottom: 24px;
  left: 34px;
  z-index: 20;
  max-width: calc(46vw - 44px);
  display: flex;
  flex-direction: column;
  gap: 10px;
  user-select: none;
}

.hero-slogan {
  margin: 0;
  font-size: clamp(20px, 1.85vw, 27px);
  font-weight: 700;
  letter-spacing: -0.015em;
  line-height: 1.25;
  color: #f8fafc;
  text-shadow: 0 2px 16px rgba(11, 12, 30, 0.42);
}

.hero-tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.hero-tag {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  border-radius: 999px;
  font-size: 11.5px;
  font-weight: 500;
  letter-spacing: 0.02em;
  color: #e2e8f0;
  background: rgba(255, 255, 255, 0.08);
  border: 1px solid rgba(226, 218, 255, 0.18);
  backdrop-filter: blur(8px);
  -webkit-backdrop-filter: blur(8px);
}

.hero-tag-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: #a78bfa;
}

.hero-tag:first-child .hero-tag-dot {
  background: #38bdf8;
}

.hero-brand-line {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  padding-top: 2px;
  font-size: 11px;
  letter-spacing: 0.14em;
  color: rgba(203, 213, 225, 0.72);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}

.hero-mono {
  font-weight: 600;
  color: #c4b5fd;
}

.hero-dot {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: rgba(203, 213, 225, 0.45);
}

.seam-svg {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  z-index: 18;
  pointer-events: none;
}

.seam-aura {
  fill: none;
  stroke: url(#seamGradEnergy);
  stroke-width: 9px;
  stroke-linecap: round;
  opacity: 0.22;
  transition:
    opacity 0.48s ease,
    stroke-width 0.48s ease;
}

.seam-hairline {
  fill: none;
  stroke: url(#seamGradEnergy);
  stroke-width: 1.5px;
  stroke-linecap: round;
  opacity: 0.9;
  transition:
    opacity 0.48s ease,
    stroke-width 0.48s ease;
}

.is-seam-igniting .seam-aura {
  stroke-width: 13px;
  opacity: 0.46;
}

.is-seam-igniting .seam-hairline {
  stroke-width: 2.2px;
  opacity: 1;
}

.right-form-region {
  position: relative;
  z-index: 25;
  width: 100%;
  height: 100%;
  padding: 40px 32px 40px 54vw;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  pointer-events: none;
}

.login-card-shell {
  position: relative;
  width: clamp(344px, 30.5vw, 412px);
  pointer-events: auto;
}

.login-transparent-card {
  position: relative;
  overflow: hidden;
  width: 100%;
  border-radius: 18px;
  padding: 34px 32px 26px;
  background: linear-gradient(
    145deg,
    rgba(255, 255, 255, 0.62) 0%,
    rgba(247, 244, 255, 0.34) 100%
  );
  backdrop-filter: blur(12px) saturate(145%);
  -webkit-backdrop-filter: blur(12px) saturate(145%);
  border: 1px solid rgba(255, 255, 255, 0.72);
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.85),
    0 24px 54px -18px rgba(36, 22, 88, 0.14),
    0 4px 12px -2px rgba(30, 41, 72, 0.04);
  transition:
    background 0.38s ease,
    border-color 0.38s ease,
    box-shadow 0.38s ease,
    backdrop-filter 0.38s ease;
}

.morning-sweep {
  position: absolute;
  inset: 0;
  z-index: 5;
  pointer-events: none;
  opacity: 0;
  background: linear-gradient(
    165deg,
    transparent 0%,
    rgba(255, 255, 255, 0.56) 46%,
    rgba(196, 181, 253, 0.24) 60%,
    transparent 100%
  );
  transform: translateY(-105%);
}

.is-stage3-pending .outer-brand,
.is-stage3-pending .left-hero-stage,
.is-stage3-pending .hero-bottom-copy,
.is-stage3-pending .login-card-shell {
  opacity: 0;
}

.is-stage3-active .outer-brand {
  animation: stage3BrandIn 500ms var(--ease-out-expo) 360ms both;
}

.is-stage3-active .left-hero-stage {
  animation: stage3HeroIn 600ms var(--ease-out-expo) 420ms both;
}

.is-stage3-active .hero-bottom-copy {
  animation: stage3CopyIn 560ms var(--ease-out-expo) 470ms both;
}

.is-stage3-active .login-card-shell {
  animation: stage3CardIn 540ms var(--ease-out-expo) 420ms both;
}

.is-stage3-active .morning-sweep {
  animation: morningSweepDown 560ms var(--ease-out-expo) 510ms 1 forwards;
}

@keyframes stage3BrandIn {
  0% {
    opacity: 0;
    transform: translateY(-4px);
  }
  100% {
    opacity: 1;
    transform: translateY(0);
  }
}

@keyframes stage3HeroIn {
  0% {
    opacity: 0;
    transform: translateY(14px) scale(0.965);
  }
  100% {
    opacity: 1;
    transform: translateY(0) scale(1);
  }
}

@keyframes stage3CopyIn {
  0% {
    opacity: 0;
    transform: translateY(10px);
  }
  100% {
    opacity: 1;
    transform: translateY(0);
  }
}

@keyframes stage3CardIn {
  0% {
    opacity: 0;
    transform: translateY(14px) scale(0.985);
  }
  100% {
    opacity: 1;
    transform: translateY(0) scale(1);
  }
}

@keyframes morningSweepDown {
  0% {
    opacity: 0;
    transform: translateY(-105%);
  }
  28% {
    opacity: 1;
  }
  100% {
    opacity: 0;
    transform: translateY(115%);
  }
}

.card-header {
  margin-bottom: 24px;
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.form-eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 11.5px;
  font-weight: 600;
  letter-spacing: 0.08em;
  text-transform: uppercase;
  color: var(--brand-primary);
}

.eyebrow-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--brand-primary-hover);
}

.form-title {
  margin: 6px 0 0;
  font-size: 26px;
  font-weight: 700;
  letter-spacing: -0.02em;
  color: var(--text-primary);
}

.form-desc {
  margin: 4px 0 0;
  font-size: 12.5px;
  color: var(--text-secondary);
}

.chip-emblem {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding-top: 4px;
  flex-shrink: 0;
  user-select: none;
}

.chip-gold-svg {
  filter: drop-shadow(0 4px 10px rgba(180, 83, 9, 0.22));
}

.chip-nfc-svg {
  color: var(--brand-primary);
  opacity: 0.78;
}

.form-stack {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.form-label {
  display: block;
  margin-bottom: 6px;
  font-size: 12px;
  font-weight: 500;
  color: var(--text-secondary);
}

.input-wrap {
  position: relative;
}

.input-icon {
  position: absolute;
  left: 13px;
  top: 50%;
  transform: translateY(-50%);
  color: var(--text-muted);
  pointer-events: none;
}

.glass-input {
  width: 100%;
  height: 44px;
  padding: 0 14px 0 40px;
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.84);
  border: 1px solid rgba(76, 40, 150, 0.16);
  color: var(--text-primary);
  caret-color: var(--brand-primary);
  font-family: inherit;
  font-size: 13.5px;
  outline: none;
  transition:
    border-color 0.16s,
    box-shadow 0.16s,
    background 0.2s,
    color 0.2s;
}

.glass-input.has-toggle {
  padding-right: 42px;
}

.glass-input::placeholder {
  color: var(--text-muted);
}

.glass-input::selection {
  background: rgba(109, 40, 217, 0.22);
  color: #261254;
}

.glass-input:focus {
  background: rgba(255, 255, 255, 0.98);
  border-color: rgba(109, 40, 217, 0.72);
  box-shadow: 0 0 0 3px rgba(109, 40, 217, 0.13);
}

.glass-input:disabled {
  opacity: 0.72;
  cursor: default;
}

.glass-input:-webkit-autofill,
.glass-input:-webkit-autofill:hover,
.glass-input:-webkit-autofill:focus {
  -webkit-text-fill-color: #1c1338;
  -webkit-box-shadow: 0 0 0 1000px #f8f6ff inset;
  box-shadow: 0 0 0 1000px #f8f6ff inset;
  transition: background-color 9999s ease-out 0s;
}

.pwd-eye-btn {
  position: absolute;
  right: 8px;
  top: 50%;
  margin-top: -14px;
  width: 28px;
  height: 28px;
  border: none;
  border-radius: 7px;
  background: transparent;
  color: var(--text-muted);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  transform: translateY(0);
  transition:
    transform 0.18s var(--ease-out-expo),
    background 0.16s ease,
    color 0.16s ease,
    box-shadow 0.18s ease;
}

.pwd-eye-btn:hover:not(:disabled) {
  transform: translateY(-2px);
  color: var(--brand-primary);
  background: rgba(99, 68, 198, 0.08);
  box-shadow: 0 4px 10px -4px rgba(99, 68, 198, 0.25);
}

.pwd-eye-btn:active:not(:disabled) {
  transform: translateY(0);
}

.pwd-eye-btn:disabled {
  cursor: default;
  opacity: 0.5;
}

/* 记住密码勾选行 */
.remember-row {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  margin-top: 9px;
}

.remember-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--text-secondary);
  cursor: pointer;
  user-select: none;
  transition: color 0.2s ease;
}

.remember-label:hover {
  color: var(--brand-primary);
}

.remember-check {
  width: 13px;
  height: 13px;
  margin: 0;
  accent-color: var(--brand-primary);
  cursor: pointer;
}

.remember-check:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}

.submit-wrap {
  padding-top: 8px;
}

.submit-btn {
  position: relative;
  overflow: hidden;
  width: 100%;
  height: 45px;
  border: none;
  border-radius: 10px;
  font-family: inherit;
  font-size: 14px;
  font-weight: 600;
  letter-spacing: 0.08em;
  color: #ffffff;
  background: linear-gradient(135deg, #5b21b6 0%, #7c3aed 60%, #8b5cf6 100%);
  box-shadow: 0 12px 24px -8px rgba(109, 40, 217, 0.52);
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  transform: translateY(0);
  transition:
    transform 0.18s var(--ease-out-expo),
    box-shadow 0.18s,
    background 0.2s;
}

.submit-btn:hover:not(:disabled) {
  transform: translateY(-2px);
  box-shadow: 0 16px 28px -8px rgba(109, 40, 217, 0.64);
}

.submit-btn:active:not(:disabled) {
  transform: translateY(0);
}

.submit-btn:disabled {
  cursor: default;
  transform: none;
}

.submit-btn::before {
  content: '';
  position: absolute;
  inset: 0;
  width: 38%;
  background: linear-gradient(
    102deg,
    transparent 0%,
    rgba(255, 255, 255, 0.48) 50%,
    transparent 100%
  );
  transform: translateX(-180%) skewX(-22deg);
  animation: periodicSheen 4.2s var(--ease-out-expo) 1.2s infinite;
  pointer-events: none;
}

.submit-btn.is-verifying::before,
.submit-btn.is-success::before,
.submit-btn.is-error::before {
  display: none;
}

.submit-btn.is-verifying::after {
  content: '';
  position: absolute;
  inset: 0;
  width: 42%;
  background: linear-gradient(90deg, transparent, rgba(255, 255, 255, 0.4), transparent);
  transform: translateX(-140%) skewX(-18deg);
  animation: bandSweep 0.9s cubic-bezier(0.4, 0, 0.2, 1) infinite;
}

.submit-btn.is-success {
  background: linear-gradient(135deg, #16a34a, #22c55e);
  box-shadow: 0 12px 24px -8px rgba(22, 163, 74, 0.48);
}

.submit-btn.is-error {
  background: linear-gradient(135deg, #dc2626, #ef4444);
  box-shadow: 0 12px 24px -8px rgba(220, 38, 38, 0.44);
}

@keyframes periodicSheen {
  0% {
    transform: translateX(-180%) skewX(-22deg);
  }
  22% {
    transform: translateX(380%) skewX(-22deg);
  }
  100% {
    transform: translateX(380%) skewX(-22deg);
  }
}

@keyframes bandSweep {
  0% {
    transform: translateX(-140%) skewX(-18deg);
  }
  100% {
    transform: translateX(340%) skewX(-18deg);
  }
}

.feedback-row {
  margin-top: 10px;
  min-height: 20px;
  text-align: center;
  font-size: 12px;
  line-height: 20px;
  color: var(--text-muted);
}

.feedback-row.is-err {
  color: var(--status-danger-text);
}

.feedback-row.is-ok {
  color: var(--status-success-text);
}

@media (max-width: 1180px) {
  .hero-parallax-box {
    width: max(230px, min(420px, 32vw, calc(100vh - 220px)));
  }
}

@media (max-width: 1023px) {
  .left-reveal-layer,
  .seam-svg {
    display: none;
  }

  .outer-brand {
    top: 18px;
    left: 20px;
  }

  .brand-title {
    color: #182038;
  }

  .brand-sub {
    color: #475272;
  }

  .logo-glass-badge {
    border-color: rgba(30, 41, 72, 0.1);
    box-shadow:
      inset 0 1px 0 rgba(255, 255, 255, 0.98),
      0 8px 18px -6px rgba(30, 41, 72, 0.14);
  }

  .right-form-region {
    padding: 84px 20px 28px;
    align-items: center;
    overflow-y: auto;
  }

  .login-card-shell {
    width: min(92vw, 412px);
  }
}

@media (prefers-reduced-motion: reduce) {
  .hero-float-box,
  .mote-1,
  .mote-2,
  .mote-3,
  .is-stage3-active .outer-brand,
  .is-stage3-active .left-hero-stage,
  .is-stage3-active .hero-bottom-copy,
  .is-stage3-active .login-card-shell,
  .is-stage3-active .morning-sweep {
    animation: none !important;
  }
  .is-stage3-pending .outer-brand,
  .is-stage3-pending .left-hero-stage,
  .is-stage3-pending .hero-bottom-copy,
  .is-stage3-pending .login-card-shell {
    opacity: 1 !important;
  }
  .pwd-eye-btn,
  .submit-btn,
  .glass-input,
  .hero-parallax-box {
    transition: none !important;
    transform: none !important;
  }
  .submit-btn::before,
  .submit-btn.is-verifying::after {
    animation: none !important;
    display: none;
  }
}
</style>
