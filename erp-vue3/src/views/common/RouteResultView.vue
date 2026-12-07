<script setup lang="ts">
import { computed } from 'vue'
import { ArrowLeft, Compass, Home, ShieldAlert } from 'lucide-vue-next'
import { NButton } from 'naive-ui'
import { useRouter } from 'vue-router'

const props = defineProps<{ status: '403' | '404' }>()
const router = useRouter()

const meta = computed(() =>
  props.status === '403'
    ? {
        code: '403',
        badge: 'ACCESS RESTRICTED',
        title: '无权访问该页面',
        description: '当前账号缺少访问此模块所需的权限，请联系管理员分配对应角色或返回首页。',
        icon: ShieldAlert,
        toneClass: 'bg-[var(--status-warning-bg)] text-[var(--status-warning-text)]',
      }
    : {
        code: '404',
        badge: 'PAGE NOT FOUND',
        title: '页面不存在',
        description: '访问的地址无效或已被迁移，请检查路径后重试，或直接返回首页总览。',
        icon: Compass,
        toneClass: 'bg-[var(--brand-tint-bg)] text-[var(--brand-primary)]',
      },
)

function goBack() {
  if (window.history.length > 1) {
    router.back()
  } else {
    void router.push('/dashboard')
  }
}
</script>

<template>
  <main class="grid min-h-screen place-items-center bg-[var(--canvas-bg)] px-4 py-10">
    <section class="aura-card w-full max-w-[480px] p-8 text-center">
      <div class="mx-auto mb-5 flex h-14 w-14 items-center justify-center rounded-[14px]" :class="meta.toneClass">
        <component :is="meta.icon" :size="26" />
      </div>

      <div class="mb-2 inline-flex items-center gap-2 rounded-full border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3 py-1 font-mono text-[11px] font-semibold tracking-[0.14em] text-[var(--text-muted)]">
        <span>{{ meta.code }}</span>
        <span>·</span>
        <span>{{ meta.badge }}</span>
      </div>

      <h1 class="mt-2 text-[22px] font-semibold tracking-tight text-[var(--text-primary)]">
        {{ meta.title }}
      </h1>
      <p class="mt-2.5 text-[13.5px] leading-relaxed text-[var(--text-secondary)]">
        {{ meta.description }}
      </p>

      <div class="mt-7 flex flex-wrap items-center justify-center gap-3 border-t border-[var(--border-hairline)] pt-5">
        <n-button secondary @click="goBack">
          <template #icon>
            <ArrowLeft :size="15" />
          </template>
          返回上一页
        </n-button>
        <n-button type="primary" @click="router.push('/dashboard')">
          <template #icon>
            <Home :size="15" />
          </template>
          返回首页总览
        </n-button>
      </div>
    </section>
  </main>
</template>
