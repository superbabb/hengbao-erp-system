<script setup lang="ts">
import { ref } from 'vue'
import { useRoute } from 'vue-router'
import { AnimatePresence, Motion } from 'motion-v'
import { PanelLeftClose } from 'lucide-vue-next'
import AppSidebar from './components/AppSidebar.vue'
import AppHeader from './components/AppHeader.vue'
import { useLayoutStore } from '@/stores/layout'

const route = useRoute()
const layoutStore = useLayoutStore()
const mainScrollRef = ref<HTMLElement | null>(null)

function handleAfterLeave() {
  mainScrollRef.value?.scrollTo({ top: 0, behavior: 'instant' as ScrollBehavior })
  window.scrollTo(0, 0)
}
</script>

<template>
  <div
    class="relative flex h-screen w-screen overflow-hidden transition-colors duration-300"
    style="background: var(--canvas-gradient)"
  >

    <!-- Plan A2 Left Sidebar wrapper: smoothly slides to 0px when hidden -->
    <div
      class="relative z-30 h-full shrink-0 transition-[width] duration-250 ease-[cubic-bezier(0.22,1,0.36,1)]"
      :style="{ width: layoutStore.sidebarHidden ? '0px' : 'var(--sidebar-width)' }"
    >
      <div class="h-full w-full overflow-hidden">
        <AppSidebar />
      </div>

      <!-- Floating toggle anchored on the right side of the sidebar edge -->
      <AnimatePresence>
        <Motion
          v-if="!layoutStore.sidebarHidden"
          :initial="{ opacity: 0, scale: 0.9 }"
          :animate="{ opacity: 1, scale: 1 }"
          :exit="{ opacity: 0, scale: 0.9 }"
          :transition="{ duration: 0.15 }"
          class="absolute top-[15px] -right-[13px] z-40"
        >
          <button
            type="button"
            title="完全隐藏导航栏"
            aria-label="完全隐藏导航栏"
            class="aura-btn flex h-[26px] w-[26px] cursor-pointer items-center justify-center rounded-full border border-[var(--border-hairline)] bg-[var(--card-bg)] text-[var(--text-secondary)] shadow-[0_6px_14px_-4px_rgba(15,23,42,0.28)] backdrop-blur-sm hover:border-[var(--brand-tint-border)] hover:text-[var(--brand-primary)]"
            @click="layoutStore.setSidebarHidden(true)"
          >
            <PanelLeftClose :size="14" />
          </button>
        </Motion>
      </AnimatePresence>
    </div>

    <!-- Main workspace column -->
    <div class="relative z-10 flex min-w-0 flex-1 flex-col overflow-hidden">
      <AppHeader />

      <main ref="mainScrollRef" class="aura-scroll flex-1 overflow-y-auto px-4 py-4">
        <div class="mx-auto w-full max-w-[1840px]">
          <RouterView v-slot="{ Component }">
            <Transition name="page-fade-rise" mode="out-in" @after-leave="handleAfterLeave">
              <div :key="route.path" class="page-stage">
                <component :is="Component" />
              </div>
            </Transition>
          </RouterView>
        </div>
      </main>
    </div>
  </div>
</template>

<style scoped>
.page-fade-rise-leave-active {
  transition: opacity 90ms ease-out;
  will-change: opacity;
}

.page-fade-rise-leave-to {
  opacity: 0;
}

.page-fade-rise-enter-active {
  transition:
    opacity 190ms cubic-bezier(0.22, 1, 0.36, 1),
    transform 190ms cubic-bezier(0.22, 1, 0.36, 1);
  will-change: opacity, transform;
}

.page-fade-rise-enter-from {
  opacity: 0;
  transform: translateY(8px);
}

@media (prefers-reduced-motion: reduce) {
  .page-fade-rise-leave-active,
  .page-fade-rise-enter-active {
    transition: none !important;
    will-change: auto;
  }

  .page-fade-rise-enter-from {
    transform: none;
  }
}
</style>
