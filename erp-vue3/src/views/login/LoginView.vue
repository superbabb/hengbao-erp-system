<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Check, Lock, Moon, Sun, User, X } from 'lucide-vue-next'
import companyLogoUrl from '@/assets/logo.png'
import { useAuthStore } from '@/stores/auth'
import { useLayoutStore, type AppThemeMode } from '@/stores/layout'

type LoginTheme = 'light' | 'dark'
type SubmitState = 'idle' | 'verifying' | 'success' | 'error'

interface NeuralNode {
  x: number
  y: number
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

const OPENING_DATE_KEY = 'erp-atlas-login-opening-date'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const layoutStore = useLayoutStore()

const stageRef = ref<HTMLElement | null>(null)
const cardRef = ref<HTMLElement | null>(null)
const canvasRef = ref<HTMLCanvasElement | null>(null)
const tagMultimodalRef = ref<HTMLElement | null>(null)
const tagEdgeRef = ref<HTMLElement | null>(null)
const tagMfgRef = ref<HTMLElement | null>(null)

const theme = computed<AppThemeMode>(() => layoutStore.theme)
const isEntering = ref(false)
const username = ref('')
const password = ref('')
const rememberCredential = ref(false)
const submitState = ref<SubmitState>('idle')
const feedbackText = ref('')
const feedbackKind = ref<'error' | 'success' | 'info'>('info')

let reducedMotion = false
let rafId: number | null = null
let resizeObserver: ResizeObserver | null = null
let entranceTimer: number | null = null
let errorResetTimer: number | null = null
let cachedNodes: NeuralNode[] = []
let cachedEdges: NeuralEdge[] = []
let stageW = 0
let stageH = 0
let ctx: CanvasRenderingContext2D | null = null

function todayKey(): string {
  const now = new Date()
  const y = now.getFullYear()
  const m = String(now.getMonth() + 1).padStart(2, '0')
  const d = String(now.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

function applyTheme(next: AppThemeMode): void {
  layoutStore.setTheme(next)
  if (reducedMotion) drawFrame(0)
}

function rebuildTopology(): void {
  const stage = stageRef.value
  const canvas = canvasRef.value
  const card = cardRef.value
  if (!stage || !canvas || !card) return

  stageW = stage.clientWidth
  stageH = stage.clientHeight
  const dpr = Math.min(window.devicePixelRatio || 1, 2)
  canvas.width = Math.ceil(stageW * dpr)
  canvas.height = Math.ceil(stageH * dpr)
  ctx = canvas.getContext('2d')
  if (!ctx) return
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0)

  cachedNodes = []
  const layers = 4
  const perLayer = 3
  for (let l = 0; l < layers; l += 1) {
    const u = (l + 0.35) / layers
    for (let i = 0; i < perLayer; i += 1) {
      const v = (i + 0.4) / perLayer
      const jx = Math.sin(l * 2.1 + i * 3.7) * 0.042
      const jy = Math.cos(l * 1.7 - i * 2.9) * 0.055
      const nx = Math.max(0.02, Math.min(0.98, u + jx))
      const ny = Math.max(0.04, Math.min(0.96, v + jy))
      cachedNodes.push({
        x: stageW * nx,
        y: stageH * ny,
        isHub: (l + i) % 5 === 0,
        isCyan: (l * perLayer + i) % 3 === 0,
        phase: (l * 1.37 + i * 2.41) % (Math.PI * 2),
        speed: 0.0014 + ((l + i) % 4) * 0.00045,
      })
    }
  }

  cachedEdges = []
  const maxDist = Math.min(stageW, stageH) * 0.36
  for (let a = 0; a < cachedNodes.length; a += 1) {
    for (let b = a + 1; b < cachedNodes.length; b += 1) {
      const d = Math.hypot(
        cachedNodes[a].x - cachedNodes[b].x,
        cachedNodes[a].y - cachedNodes[b].y,
      )
      if (d < maxDist) {
        cachedEdges.push({
          a,
          b,
          strength: 1 - d / maxDist,
          accent: (a + b) % 3 === 0,
        })
      }
    }
  }

  /* Position 3 distinct floating AI bubbles cleanly in outer space around centered login card */
  const cRect = card.getBoundingClientRect()
  const sRect = stage.getBoundingClientRect()
  const cardLeft = cRect.left - sRect.left
  const cardRight = cardLeft + cRect.width
  const cardTop = cRect.top - sRect.top
  const cardBottom = cardTop + cRect.height

  const placements = [
    { el: tagMultimodalRef.value, x: Math.max(84, cardLeft * 0.48), y: cardTop + cRect.height * 0.18 },
    { el: tagEdgeRef.value, x: Math.max(96, cardLeft * 0.62), y: Math.min(stageH - 84, cardBottom - 20) },
    {
      el: tagMfgRef.value,
      x: Math.min(stageW - 92, cardRight + (stageW - cardRight) * 0.5),
      y: cardTop + cRect.height * 0.44,
    },
  ]
  for (const { el, x, y } of placements) {
    if (!el) continue
    const bw = el.offsetWidth
    const bh = el.offsetHeight
    el.style.left = `${Math.max(16, Math.min(x - bw / 2, stageW - bw - 16))}px`
    el.style.top = `${Math.max(84, Math.min(y, stageH - bh - 56))}px`
  }
}

function drawFrame(now: number): void {
  if (!ctx) return
  const isDark = theme.value === 'dark'
  ctx.clearRect(0, 0, stageW, stageH)

  for (let i = 0; i < cachedEdges.length; i += 1) {
    const e = cachedEdges[i]
    const na = cachedNodes[e.a]
    const nb = cachedNodes[e.b]
    const alpha = (isDark ? 0.34 : 0.25) * e.strength
    ctx.beginPath()
    ctx.moveTo(na.x, na.y)
    ctx.lineTo(nb.x, nb.y)
    ctx.strokeStyle = isDark
      ? e.accent
        ? `rgba(56, 189, 248, ${alpha * 1.25})`
        : `rgba(148, 163, 184, ${alpha})`
      : e.accent
        ? `rgba(2, 132, 199, ${alpha * 1.15})`
        : `rgba(100, 116, 139, ${alpha})`
    ctx.lineWidth = e.accent ? 1.2 : 0.9
    ctx.stroke()
  }

  for (let i = 0; i < cachedNodes.length; i += 1) {
    const n = cachedNodes[i]
    const raw = reducedMotion ? 0.5 : (Math.sin(now * n.speed + n.phase) + 1) * 0.5
    const pulse = Math.pow(raw, 2.2)

    const haloR = (n.isHub ? 10 : 5.5) + pulse * (n.isHub ? 11 : 7)
    const haloAlpha = (isDark ? 0.12 : 0.1) + pulse * (isDark ? 0.42 : 0.3)

    ctx.beginPath()
    ctx.arc(n.x, n.y, haloR, 0, Math.PI * 2)
    ctx.fillStyle = isDark
      ? n.isCyan
        ? `rgba(56, 189, 248, ${haloAlpha})`
        : `rgba(167, 139, 250, ${haloAlpha})`
      : n.isCyan
        ? `rgba(14, 165, 233, ${haloAlpha})`
        : `rgba(109, 40, 217, ${haloAlpha})`
    ctx.fill()

    const coreR = (n.isHub ? 3.2 : 2) + pulse * 1.4
    ctx.beginPath()
    ctx.arc(n.x, n.y, coreR, 0, Math.PI * 2)
    ctx.fillStyle = pulse > 0.72 ? '#ffffff' : isDark ? '#e0f2fe' : '#ffffff'
    ctx.fill()

    ctx.strokeStyle = isDark
      ? n.isCyan
        ? `rgba(125, 211, 252, ${0.55 + pulse * 0.45})`
        : `rgba(196, 181, 253, ${0.55 + pulse * 0.45})`
      : n.isCyan
        ? `rgba(2, 132, 199, ${0.42 + pulse * 0.52})`
        : `rgba(109, 40, 217, ${0.38 + pulse * 0.52})`
    ctx.lineWidth = 1.15 + pulse * 0.5
    ctx.stroke()
  }
}

function tick(now: number): void {
  drawFrame(now)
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
    submitState.value = 'error'
    feedbackKind.value = 'error'
    feedbackText.value = err instanceof Error ? err.message : '登录失败，请重试'
    errorResetTimer = window.setTimeout(() => {
      submitState.value = 'idle'
    }, 850)
    return
  }

  /* Login succeeded: show green check (~400ms) while pre-fetching /getInfo & /getRouters in parallel */
  submitState.value = 'success'
  const minVisualDelay = new Promise((resolve) =>
    window.setTimeout(resolve, reducedMotion ? 120 : 400),
  )

  try {
    await Promise.all([authStore.initSession(), minVisualDelay])
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/dashboard'
    await router.replace(redirect.startsWith('/') && redirect !== '/login' ? redirect : '/dashboard')
  } catch (err) {
    authStore.clearSession()
    submitState.value = 'error'
    feedbackKind.value = 'error'
    feedbackText.value =
      err instanceof Error ? `初始化工作台失败：${err.message}` : '初始化工作台失败，请重新登录'
    errorResetTimer = window.setTimeout(() => {
      submitState.value = 'idle'
    }, 900)
  }
}

onMounted(() => {
  reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  document.documentElement.dataset.theme = theme.value

  /* 记住密码优先于上次账号名，两者都不写密码以外的字段 */
  const remembered = authStore.getRememberedCredential()
  if (remembered) {
    rememberCredential.value = true
    username.value = remembered.username
    password.value = remembered.password
  } else if (!username.value) {
    username.value = authStore.getLastUsername()
  }

  /* Daily once-per-day opening scroll unroll + morning light sweep (<= 800ms, never blocks input) */
  const today = todayKey()
  if (!reducedMotion && localStorage.getItem(OPENING_DATE_KEY) !== today) {
    isEntering.value = true
    localStorage.setItem(OPENING_DATE_KEY, today)
    entranceTimer = window.setTimeout(() => {
      isEntering.value = false
    }, 820)
  }

  if (stageRef.value) {
    resizeObserver = new ResizeObserver(() => {
      rebuildTopology()
      if (reducedMotion) drawFrame(0)
    })
    resizeObserver.observe(stageRef.value)
  }

  rebuildTopology()
  if (reducedMotion) {
    drawFrame(0)
  } else {
    rafId = requestAnimationFrame(tick)
  }
})

onBeforeUnmount(() => {
  if (rafId !== null) cancelAnimationFrame(rafId)
  if (entranceTimer !== null) clearTimeout(entranceTimer)
  if (errorResetTimer !== null) clearTimeout(errorResetTimer)
  resizeObserver?.disconnect()
})
</script>

<template>
  <div
    ref="stageRef"
    class="login-stage"
    :class="theme === 'dark' ? 'theme-night' : 'theme-day'"
  >
    <!-- Fullscreen Twinkling Neural Network Canvas -->
    <canvas ref="canvasRef" class="neural-canvas" aria-hidden="true" />

    <!-- Outer Top-Left Brand: 生产规范星图 / HENGBAO SPEC ATLAS -->
    <header class="outer-brand">
      <div class="logo-glass-badge">
        <img :src="companyLogoUrl" alt="恒宝 Logo" class="hb-exact-logo" draggable="false" />
      </div>
      <div>
        <div class="brand-title">生产规范星图</div>
        <div class="brand-sub">HENGBAO SPEC ATLAS</div>
      </div>
    </header>

    <!-- Outer Top-Right Theme Switcher: 冰晶白银 / 深空夜耀 -->
    <div class="top-controls" role="group" aria-label="切换昼夜主题">
      <button
        type="button"
        class="theme-pill-btn"
        aria-label="切换为亮色主题"
        :class="{ active: theme === 'light' }"
        @click="applyTheme('light')"
      >
        <Sun :size="13" />
      </button>
      <button
        type="button"
        class="theme-pill-btn"
        aria-label="切换为深色主题"
        :class="{ active: theme === 'dark' }"
        @click="applyTheme('dark')"
      >
        <Moon :size="13" />
      </button>
    </div>

    <!-- Centered Sole Focus: Transparent Rounded Login Card with Unroll + Morning Sweep Entrance -->
    <main ref="cardRef" class="login-card-shell" :class="{ 'is-entering': isEntering }">
      <section class="login-transparent-card">
        <div class="morning-sweep" aria-hidden="true" />

        <div class="card-inner">
          <div class="mb-7 flex items-start justify-between gap-3">
            <div>
              <div class="form-eyebrow">
                <span class="eyebrow-dot" />
                <span>Aura Secure Access</span>
              </div>
              <h1 class="form-title">系统登录</h1>
              <p class="form-desc">进入生产规范星图协同工作台</p>
            </div>

            <!-- Golden IC Chip Contact Module + Contactless NFC Signal Arcs -->
            <div class="chip-emblem" title="HENGBAO · ISO/IEC 7816 智能卡核心" aria-hidden="true">
              <svg width="38" height="28" viewBox="0 0 62 46" fill="none" class="chip-gold-svg">
                <defs>
                  <linearGradient id="loginChipGold" x1="0" y1="0" x2="62" y2="46" gradientUnits="userSpaceOnUse">
                    <stop offset="0%" stop-color="#fef9c3" />
                    <stop offset="35%" stop-color="#fcd34d" />
                    <stop offset="70%" stop-color="#d97706" />
                    <stop offset="100%" stop-color="#fde68a" />
                  </linearGradient>
                </defs>
                <rect x="1" y="1" width="60" height="44" rx="8" fill="url(#loginChipGold)" stroke="#b45309" stroke-opacity="0.52" stroke-width="1.4" />
                <path d="M 21 1.5 V 44.5 M 41 1.5 V 44.5 M 1.5 16 H 21 M 1.5 30 H 21 M 41 16 H 60.5 M 41 30 H 60.5 M 21 23 H 41" stroke="#78350f" stroke-opacity="0.46" stroke-width="1.35" />
                <rect x="24.5" y="11" width="13" height="24" rx="3" stroke="#78350f" stroke-opacity="0.34" stroke-width="1.1" fill="none" />
              </svg>
              <svg width="18" height="18" viewBox="0 0 24 24" fill="none" class="chip-nfc-svg">
                <path d="M 6.5 16.5 A 6.5 6.5 0 0 1 6.5 7.5" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" />
                <path d="M 10.5 18.8 A 10 10 0 0 1 10.5 5.2" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" />
                <path d="M 14.5 21 A 13.5 13.5 0 0 1 14.5 3" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" />
              </svg>
            </div>
          </div>

          <form class="space-y-4" novalidate @submit.prevent="handleSubmit">
            <div>
              <label for="login-username" class="form-label">账号</label>
              <div class="input-wrap">
                <User :size="16" class="input-icon" />
                <input
                  id="login-username"
                  v-model="username"
                  type="text"
                  name="username"
                  autocomplete="username"
                  placeholder="请输入企业账号"
                  class="glass-input"
                  :disabled="submitState === 'verifying' || submitState === 'success'"
                />
              </div>
            </div>

            <div>
              <label for="login-password" class="form-label">密码</label>
              <div class="input-wrap">
                <Lock :size="16" class="input-icon" />
                <input
                  id="login-password"
                  v-model="password"
                  type="password"
                  name="password"
                  autocomplete="current-password"
                  placeholder="请输入登录密码"
                  class="glass-input"
                  :disabled="submitState === 'verifying' || submitState === 'success'"
                />
              </div>
              <div class="remember-row">
                <label class="remember-label">
                  <input
                    v-model="rememberCredential"
                    type="checkbox"
                    class="remember-check"
                    :disabled="submitState === 'verifying' || submitState === 'success'"
                    @change="handleRememberChange"
                  />
                  <span>记住密码</span>
                </label>
              </div>
            </div>

            <div class="pt-3">
              <button
                type="submit"
                class="submit-btn"
                :class="{
                  'is-verifying': submitState === 'verifying',
                  'is-success': submitState === 'success',
                  'is-error': submitState === 'error',
                }"
                :disabled="submitState === 'verifying' || submitState === 'success'"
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

              <!-- Reserved 1-line feedback slot (zero layout shift) -->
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
    </main>

    <!-- Enriched Smart-Card Brand Footer -->
    <footer class="login-footer">
      <div class="footer-primary">
        <span class="footer-brand">HENGBAO · SMART CARD</span>
        <span class="footer-sep" aria-hidden="true">|</span>
        <span class="footer-slogan">数字驱动 · 掌控智能卡未来</span>
      </div>
      <div class="footer-secondary">
        <span>芯片个人化 · 规范版本化 · 产线协调</span>
        <span class="footer-iso">ISO/IEC 7816</span>
      </div>
    </footer>
  </div>
</template>

<style scoped>
.login-stage {
  position: relative;
  isolation: isolate;
  width: 100vw;
  height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  transition: background 0.45s ease;
}

.theme-day {
  background:
    radial-gradient(900px 540px at 16% 18%, rgba(56, 189, 248, 0.12), transparent 64%),
    radial-gradient(840px 520px at 84% 84%, rgba(99, 102, 241, 0.11), transparent 64%),
    radial-gradient(640px 420px at 82% 14%, rgba(14, 165, 233, 0.08), transparent 60%),
    linear-gradient(142deg, #f7f9fc 0%, #eef2f8 52%, #e4ebf5 100%);
}

.theme-night {
  background:
    radial-gradient(960px 580px at 15% 18%, rgba(56, 189, 248, 0.2), transparent 62%),
    radial-gradient(900px 540px at 85% 84%, rgba(124, 58, 237, 0.24), transparent 64%),
    linear-gradient(145deg, #080d1a 0%, #0f172a 52%, #151e38 100%);
}

.neural-canvas {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  z-index: 1;
  pointer-events: none;
}

/* Top-left Brand */
.outer-brand {
  position: fixed;
  top: 26px;
  left: 36px;
  z-index: 40;
  display: flex;
  align-items: center;
  gap: 12px;
  user-select: none;
}

.logo-glass-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: 11px;
  background: linear-gradient(145deg, rgba(255, 255, 255, 0.86) 0%, rgba(243, 238, 255, 0.6) 100%);
  backdrop-filter: blur(14px) saturate(150%);
  -webkit-backdrop-filter: blur(14px) saturate(150%);
  border: 1px solid rgba(255, 255, 255, 0.82);
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.95),
    0 8px 20px -8px rgba(46, 26, 94, 0.2);
  transition: background 0.35s, border-color 0.35s, box-shadow 0.35s;
}

.theme-night .logo-glass-badge {
  background: linear-gradient(145deg, rgba(30, 41, 72, 0.72) 0%, rgba(18, 26, 52, 0.56) 100%);
  border-color: rgba(148, 163, 184, 0.24);
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.18),
    0 10px 24px -8px rgba(0, 0, 0, 0.5);
}

.hb-exact-logo {
  width: 25px;
  height: 23px;
  object-fit: contain;
  filter: hue-rotate(54deg) saturate(1.18) brightness(0.95);
  transition: filter 0.35s ease;
}

.theme-night .hb-exact-logo {
  filter: brightness(0) invert(1) drop-shadow(0 0 8px rgba(167, 139, 250, 0.6));
}

.brand-title {
  font-size: 16.5px;
  font-weight: 700;
  letter-spacing: 0.01em;
  color: var(--text-primary);
  transition: color 0.35s;
}

.brand-sub {
  font-size: 10.5px;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  color: var(--text-muted);
  letter-spacing: 0.12em;
  transition: color 0.35s;
}

/* Top-right Theme Switcher */
.top-controls {
  position: fixed;
  top: 26px;
  right: 36px;
  z-index: 40;
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 4px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.78);
  backdrop-filter: blur(14px);
  -webkit-backdrop-filter: blur(14px);
  border: 1px solid rgba(15, 23, 42, 0.08);
  box-shadow: 0 8px 20px -8px rgba(15, 23, 42, 0.12);
  transition: background 0.35s, border-color 0.35s;
}

.theme-night .top-controls {
  background: rgba(15, 23, 42, 0.68);
  border-color: rgba(148, 163, 184, 0.22);
  box-shadow: 0 10px 24px -8px rgba(0, 0, 0, 0.45);
}

.theme-pill-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: none;
  background: transparent;
  color: #475569;
  padding: 6px 9px;
  border-radius: 999px;
  cursor: pointer;
  transition:
    background 0.2s,
    color 0.2s,
    transform 0.18s cubic-bezier(0.22, 1, 0.36, 1);
}

.theme-pill-btn:hover {
  transform: translateY(-1px);
}

.theme-night .theme-pill-btn {
  color: #94a3b8;
}

.theme-pill-btn.active {
  background: linear-gradient(135deg, #5b21b6, #7c3aed);
  color: #ffffff;
  box-shadow: 0 4px 12px -3px rgba(109, 40, 217, 0.5);
}

/* Three Distinct Floating AI Bubbles */
.ai-bubble {
  position: absolute;
  z-index: 8;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 10.5px;
  font-weight: 500;
  letter-spacing: 0.03em;
  white-space: nowrap;
  pointer-events: none;
  user-select: none;
  opacity: 0.55;
  backdrop-filter: blur(8px) saturate(120%);
  -webkit-backdrop-filter: blur(8px) saturate(120%);
  transition: background 0.35s, color 0.35s, border-color 0.35s;
}

.bubble-multimodal {
  padding: 4px 10px;
  border-radius: 999px;
  color: #0c4a6e;
  background: rgba(240, 249, 255, 0.7);
  border: 1px solid rgba(56, 189, 248, 0.26);
  box-shadow:
    0 6px 14px -6px rgba(2, 132, 199, 0.14),
    inset 0 1px 0 rgba(255, 255, 255, 0.8);
  animation: floatBobA 5.4s ease-in-out infinite;
}

.theme-night .bubble-multimodal {
  color: #bae6fd;
  background: rgba(12, 32, 58, 0.62);
  border-color: rgba(56, 189, 248, 0.38);
  box-shadow: 0 10px 24px -6px rgba(0, 0, 0, 0.45);
}

.dot-cyan {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #0ea5e9;
  box-shadow: 0 0 0 3px rgba(56, 189, 248, 0.24);
}

.bubble-edge {
  padding: 4px 9px;
  border-radius: 8px;
  color: #4c1d95;
  background: rgba(245, 243, 255, 0.7);
  border: 1px solid rgba(139, 92, 246, 0.24);
  box-shadow:
    0 6px 14px -6px rgba(109, 40, 217, 0.13),
    inset 0 1px 0 rgba(255, 255, 255, 0.8);
  animation: floatBobB 6.2s ease-in-out -1.8s infinite;
}

.theme-night .bubble-edge {
  color: #ddd6fe;
  background: rgba(36, 22, 74, 0.62);
  border-color: rgba(167, 139, 250, 0.36);
  box-shadow: 0 10px 24px -6px rgba(0, 0, 0, 0.45);
}

.bar-violet {
  width: 3px;
  height: 12px;
  border-radius: 999px;
  background: #8b5cf6;
}

.bubble-mfg {
  padding: 4px 10px 4px 8px;
  border-radius: 12px 4px 12px 12px;
  color: #1e293b;
  background: rgba(255, 255, 255, 0.7);
  border: 1px solid rgba(99, 102, 241, 0.22);
  box-shadow:
    0 6px 14px -6px rgba(15, 23, 42, 0.11),
    inset 0 1px 0 rgba(255, 255, 255, 0.82);
  animation: floatBobC 5.8s ease-in-out -3.1s infinite;
}

.theme-night .bubble-mfg {
  color: #e2e8f0;
  background: rgba(22, 30, 54, 0.66);
  border-color: rgba(129, 140, 248, 0.34);
  box-shadow: 0 10px 24px -6px rgba(0, 0, 0, 0.48);
}

@keyframes floatBobA {
  0%,
  100% {
    transform: translateY(0);
  }
  50% {
    transform: translateY(-4px);
  }
}

@keyframes floatBobB {
  0%,
  100% {
    transform: translateY(0);
  }
  50% {
    transform: translateY(-5px);
  }
}

@keyframes floatBobC {
  0%,
  100% {
    transform: translateY(0);
  }
  50% {
    transform: translateY(-3.5px);
  }
}

/* Centered Transparent Login Form Card (Strictly static, neural network faintly visible behind) */
.login-card-shell {
  position: relative;
  z-index: 20;
  width: min(90vw, 412px);
}

.login-transparent-card {
  position: relative;
  overflow: hidden;
  width: 100%;
  border-radius: 18px;
  padding: 36px 34px 28px;
  background: linear-gradient(
    145deg,
    rgba(255, 255, 255, 0.24) 0%,
    rgba(247, 244, 255, 0.1) 100%
  );
  backdrop-filter: blur(5px);
  -webkit-backdrop-filter: blur(5px);
  border: 1px solid rgba(255, 255, 255, 0.44);
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.56),
    0 24px 54px -18px rgba(36, 22, 88, 0.14);
  transition: background 0.35s, border-color 0.35s, box-shadow 0.35s;
}

.theme-night .login-transparent-card {
  background: linear-gradient(
    145deg,
    rgba(16, 24, 48, 0.34) 0%,
    rgba(10, 16, 36, 0.18) 100%
  );
  border-color: rgba(186, 200, 255, 0.2);
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.14),
    0 28px 62px -18px rgba(0, 0, 0, 0.55);
}

/* Scroll Unroll + Morning Light Sweep Entrance (<= 800ms, auto-cleaned after animation) */
.is-entering .login-transparent-card {
  animation: cardUnroll 620ms cubic-bezier(0.22, 0.9, 0.16, 1) forwards;
}

.morning-sweep {
  position: absolute;
  inset: 0;
  z-index: 5;
  pointer-events: none;
  opacity: 0;
  background: linear-gradient(
    180deg,
    transparent 0%,
    rgba(255, 255, 255, 0.46) 48%,
    rgba(196, 181, 253, 0.22) 60%,
    transparent 100%
  );
  transform: translateY(-100%);
}

.is-entering .morning-sweep {
  animation: morningSweepDown 640ms cubic-bezier(0.22, 1, 0.36, 1) 140ms 1 forwards;
}

.is-entering .card-inner {
  animation: contentRiseIn 400ms cubic-bezier(0.22, 1, 0.36, 1) 240ms both;
}

@keyframes cardUnroll {
  0% {
    clip-path: inset(49.5% 0 49.5% 0 round 18px);
  }
  100% {
    clip-path: inset(0 0 0 0 round 18px);
  }
}

@keyframes morningSweepDown {
  0% {
    opacity: 0;
    transform: translateY(-100%);
  }
  25% {
    opacity: 1;
  }
  100% {
    opacity: 0;
    transform: translateY(115%);
  }
}

@keyframes contentRiseIn {
  0% {
    opacity: 0;
    transform: translateY(8px);
  }
  100% {
    opacity: 1;
    transform: translateY(0);
  }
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
  margin-top: 6px;
  font-size: 26px;
  font-weight: 700;
  letter-spacing: -0.02em;
  color: var(--text-primary);
}

.form-desc {
  margin-top: 4px;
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

.theme-night .chip-nfc-svg {
  color: #a78bfa;
  opacity: 0.88;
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
  background: rgba(255, 255, 255, 0.78);
  border: 1px solid rgba(76, 40, 150, 0.16);
  color: var(--text-primary);
  caret-color: var(--brand-primary);
  font-size: 13.5px;
  outline: none;
  transition:
    border-color 0.16s,
    box-shadow 0.16s,
    background 0.2s,
    color 0.2s;
}

.glass-input::placeholder {
  color: var(--text-muted);
}

.glass-input::selection {
  background: rgba(109, 40, 217, 0.22);
  color: #261254;
}

.glass-input:focus {
  background: rgba(255, 255, 255, 0.96);
  border-color: rgba(109, 40, 217, 0.72);
  box-shadow: 0 0 0 3px rgba(109, 40, 217, 0.13);
}

.theme-night .glass-input {
  background: rgba(15, 23, 42, 0.56);
  border-color: rgba(148, 163, 184, 0.26);
  color: #f8fafc;
  caret-color: #a78bfa;
}

.theme-night .glass-input::selection {
  background: rgba(139, 92, 246, 0.42);
  color: #ffffff;
}

.theme-night .glass-input:focus {
  background: rgba(15, 23, 42, 0.82);
  border-color: rgba(167, 139, 250, 0.74);
  box-shadow: 0 0 0 3px rgba(139, 92, 246, 0.22);
}

.glass-input:-webkit-autofill,
.glass-input:-webkit-autofill:hover,
.glass-input:-webkit-autofill:focus {
  -webkit-text-fill-color: #1c1338;
  -webkit-box-shadow: 0 0 0 1000px #f8f6ff inset;
  box-shadow: 0 0 0 1000px #f8f6ff inset;
  transition: background-color 9999s ease-out 0s;
}

.theme-night .glass-input:-webkit-autofill,
.theme-night .glass-input:-webkit-autofill:hover,
.theme-night .glass-input:-webkit-autofill:focus {
  -webkit-text-fill-color: #f8fafc;
  -webkit-box-shadow: 0 0 0 1000px #162038 inset;
  box-shadow: 0 0 0 1000px #162038 inset;
}

/* Remember Credential Toggle */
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

/* Submit Button: Periodic Flash Sheen + ui-taste Hover Lift + Verifying Band */
.submit-btn {
  position: relative;
  overflow: hidden;
  width: 100%;
  height: 45px;
  border: none;
  border-radius: 10px;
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
  transition:
    transform 0.18s cubic-bezier(0.22, 1, 0.36, 1),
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
  animation: periodicSheen 4.2s cubic-bezier(0.22, 1, 0.36, 1) 0.5s infinite;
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

/* Enriched Smart-Card Brand Footer */
.login-footer {
  position: fixed;
  bottom: 18px;
  left: 50%;
  transform: translateX(-50%);
  z-index: 30;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  text-align: center;
  white-space: nowrap;
  user-select: none;
}

.footer-primary {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  font-size: 12px;
  color: var(--text-secondary);
}

.footer-brand {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-weight: 600;
  letter-spacing: 0.16em;
  color: var(--brand-primary);
}

.footer-sep {
  opacity: 0.35;
}

.footer-slogan {
  font-weight: 600;
  letter-spacing: 0.04em;
  color: var(--text-primary);
  opacity: 0.86;
}

.footer-secondary {
  display: inline-flex;
  align-items: center;
  gap: 12px;
  font-size: 11px;
  color: var(--text-muted);
  letter-spacing: 0.04em;
}

.footer-iso {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  letter-spacing: 0.12em;
  padding: 1px 7px;
  border-radius: 999px;
  border: 1px solid var(--border-hairline);
  background: color-mix(in srgb, var(--card-bg) 55%, transparent);
}

@media (max-width: 720px) {
  .ai-bubble {
    display: none;
  }
  .outer-brand {
    top: 18px;
    left: 20px;
  }
  .top-controls {
    top: 18px;
    right: 20px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .bubble-multimodal,
  .bubble-edge,
  .bubble-mfg,
  .is-entering .login-transparent-card,
  .is-entering .morning-sweep,
  .is-entering .card-inner {
    animation: none !important;
  }
  .submit-btn,
  .glass-input,
  .theme-pill-btn {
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
