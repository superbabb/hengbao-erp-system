<script setup lang="ts">
import { computed, ref } from 'vue'
import { ChevronLeft, ChevronRight } from 'lucide-vue-next'
import { NSelect, type SelectOption } from 'naive-ui'

const props = withDefaults(
  defineProps<{
    page: number
    pageSize: number
    total: number
    pageSizes?: number[]
    compact?: boolean
  }>(),
  {
    pageSizes: () => [10, 20, 30, 40, 50, 100],
    compact: false,
  },
)

const emit = defineEmits<{
  'update:page': [page: number]
  'update:pageSize': [size: number]
}>()

const jumpInput = ref('')

const totalPages = computed(() => Math.max(1, Math.ceil(props.total / Math.max(1, props.pageSize))))
const safePage = computed(() => Math.min(Math.max(1, props.page), totalPages.value))

const sizeOptions = computed<SelectOption[]>(() =>
  props.pageSizes.map((size) => ({
    label: `${size}条`,
    value: size,
  })),
)

function goToPage(target: number) {
  const clamped = Math.min(Math.max(1, Math.trunc(target)), totalPages.value)
  if (clamped !== props.page) {
    emit('update:page', clamped)
  }
}

function handlePageSizeChange(size: number) {
  if (size && size !== props.pageSize) {
    emit('update:pageSize', size)
  }
}

function handleJump() {
  if (totalPages.value <= 1) return
  const parsed = Number.parseInt(jumpInput.value.trim(), 10)
  if (!Number.isFinite(parsed)) {
    jumpInput.value = ''
    return
  }
  goToPage(parsed)
  jumpInput.value = ''
}
</script>

<template>
  <div
    class="flex flex-wrap items-center justify-end gap-x-2.5 gap-y-2 border-t border-[var(--border-hairline)] bg-[var(--card-subtle-bg)]/70 text-[12.5px] text-[var(--text-secondary)] select-none"
    :class="compact ? 'px-3.5 py-2' : 'px-5 py-2.5'"
    aria-label="表格分页导航"
  >
    <div class="flex items-center gap-1.5">
      <span class="text-[var(--text-muted)]">每页</span>
      <n-select
        size="small"
        :value="pageSize"
        :options="sizeOptions"
        :consistent-menu-width="false"
        class="w-[84px]"
        @update:value="handlePageSizeChange"
      />
    </div>

    <span class="tabular-nums text-[var(--text-secondary)]">
      共 <strong class="font-semibold text-[var(--text-primary)]">{{ total }}</strong> 条
    </span>

    <div class="flex items-center gap-1.5">
      <button
        type="button"
        class="aura-btn pagination-nav-btn"
        :disabled="safePage <= 1"
        @click="goToPage(safePage - 1)"
      >
        <ChevronLeft :size="13" />
        <span>上一页</span>
      </button>

      <div class="pagination-ratio tabular-nums" aria-live="polite">
        <strong class="font-bold text-[var(--brand-primary)]">{{ safePage }}</strong>
        <span class="text-[var(--text-muted)]">/</span>
        <span class="font-medium text-[var(--text-secondary)]">{{ totalPages }}</span>
      </div>

      <button
        type="button"
        class="aura-btn pagination-nav-btn"
        :disabled="safePage >= totalPages"
        @click="goToPage(safePage + 1)"
      >
        <span>下一页</span>
        <ChevronRight :size="13" />
      </button>
    </div>

    <div class="flex items-center gap-1.5">
      <span class="text-[var(--text-muted)]">跳至</span>
      <input
        v-model="jumpInput"
        type="text"
        inputmode="numeric"
        aria-label="跳转页码"
        :disabled="totalPages <= 1"
        class="pagination-jump-input tabular-nums"
        @keyup.enter="handleJump"
      />
      <span class="text-[var(--text-muted)]">页</span>
      <button
        type="button"
        class="aura-btn pagination-jump-btn"
        :disabled="totalPages <= 1"
        @click="handleJump"
      >
        跳转
      </button>
    </div>
  </div>
</template>

<style scoped>
.pagination-nav-btn {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  height: 28px;
  padding: 0 10px;
  border-radius: 8px;
  border: 1px solid var(--border-hairline);
  background: var(--card-bg);
  color: var(--text-primary);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.pagination-nav-btn:hover:not(:disabled) {
  background: var(--brand-tint-bg);
  border-color: var(--brand-tint-border);
  color: var(--brand-primary);
}

.pagination-nav-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.pagination-ratio {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 28px;
  padding: 0 10px;
  border-radius: 8px;
  border: 1px solid var(--border-hairline);
  background: var(--card-bg);
  font-size: 12.5px;
}

.pagination-jump-input {
  width: 48px;
  height: 28px;
  padding: 0 6px;
  border-radius: 8px;
  border: 1px solid var(--border-hairline);
  background: var(--card-bg);
  color: var(--text-primary);
  font-size: 12.5px;
  text-align: center;
  transition:
    border-color 0.16s ease,
    box-shadow 0.16s ease;
}

.pagination-jump-input:focus {
  outline: none;
  border-color: var(--brand-primary);
  box-shadow: 0 0 0 3px var(--brand-tint-bg);
}

.pagination-jump-input:disabled {
  opacity: 0.55;
  background: var(--card-subtle-bg);
  cursor: not-allowed;
}

.pagination-jump-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 28px;
  padding: 0 11px;
  border-radius: 8px;
  border: 1px solid var(--tbl-primary-border);
  background: var(--tbl-primary-bg);
  color: var(--tbl-primary-text);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.pagination-jump-btn:hover:not(:disabled) {
  background: var(--tbl-primary-bg-hover);
  border-color: var(--tbl-primary-border-hover);
}

.pagination-jump-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
</style>
