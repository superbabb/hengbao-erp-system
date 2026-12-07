<script setup lang="ts" generic="T">
import { computed } from 'vue'
import { NCard, NEmpty, NSpin, NTable } from 'naive-ui'
import TablePagination from '@/components/TablePagination.vue'
import { usePagination } from '@/composables/usePagination'
import type { ServerPagination, WorkflowBadgeTone, WorkflowColumn } from './workflowTable'

const BADGE_TONE_CLASS: Record<WorkflowBadgeTone, string> = {
  violet: 'bg-[var(--brand-tint-bg)] text-[var(--brand-primary)]',
  amber: 'bg-[var(--status-warning-bg)] text-[var(--status-warning-text)]',
  emerald: 'bg-[var(--status-success-bg)] text-[var(--status-success-text)]',
  sky: 'bg-[var(--status-info-bg)] text-[var(--status-info-text)]',
  rose: 'bg-[var(--status-danger-bg)] text-[var(--status-danger-text)]',
  neutral: 'bg-[var(--tbl-neutral-bg)] text-[var(--tbl-neutral-text)]',
}

const props = defineProps<{
  rows: T[]
  rowKey: (row: T) => string
  columns: Array<WorkflowColumn<T>>
  loading?: boolean
  pagination?: ServerPagination
}>()
defineSlots<{ toolbar(): unknown; actions(props: { row: T }): unknown }>()
const local = usePagination(() => props.rows)
const visibleRows = computed(() => props.pagination ? props.rows : local.pagedItems.value)
const paginationState = computed<ServerPagination>(() => props.pagination ?? {
  page: local.page.value,
  pageSize: local.pageSize.value,
  total: local.total.value,
  setPage: (next) => { local.page.value = next },
  setPageSize: (size) => { local.pageSize.value = size },
})
const rowOffset = computed(() => (paginationState.value.page - 1) * paginationState.value.pageSize)
</script>

<template>
  <n-card>
    <div
      v-if="$slots.toolbar"
      class="mb-4 flex flex-wrap items-center gap-2.5 border-b border-[var(--border-hairline)] pb-4"
    >
      <slot name="toolbar" />
    </div>
    <div class="overflow-hidden rounded-[10px] border border-[var(--border-hairline)]">
      <n-spin :show="loading">
        <div v-if="visibleRows.length" class="overflow-x-auto">
          <n-table class="aura-native-table" :bordered="false" :single-line="false">
            <thead>
              <tr>
                <th class="aura-col-index">序号</th>
                <th
                  v-for="column in columns"
                  :key="column.title"
                  :style="{
                    width: column.width,
                    minWidth: column.minWidth,
                    textAlign: column.align,
                  }"
                >
                  {{ column.title }}
                </th>
                <th v-if="$slots.actions" class="aura-col-actions">操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(row, index) in visibleRows" :key="rowKey(row)">
                <td class="aura-col-index">{{ rowOffset + index + 1 }}</td>
                <td
                  v-for="column in columns"
                  :key="column.title"
                  :style="{
                    width: column.width,
                    minWidth: column.minWidth,
                    textAlign: column.align,
                  }"
                  :class="[
                    column.nowrap ? 'whitespace-nowrap' : '',
                    column.mono ? 'tabular-nums text-[var(--text-secondary)]' : '',
                  ]"
                >
                  <span
                    v-if="column.badgeTone?.(row)"
                    class="inline-flex items-center rounded-md px-2.5 py-0.5 text-[12px] font-medium"
                    :class="BADGE_TONE_CLASS[column.badgeTone(row)!]"
                  >
                    {{ column.text(row) ?? '—' }}
                  </span>
                  <template v-else>{{ column.text(row) ?? '—' }}</template>
                </td>
                <td v-if="$slots.actions" class="aura-col-actions">
                  <div class="flex flex-nowrap items-center gap-2">
                    <slot name="actions" :row="row" />
                  </div>
                </td>
              </tr>
            </tbody>
          </n-table>
        </div>
        <n-empty v-else description="暂无数据" class="py-10" />
      </n-spin>
      <TablePagination
        v-if="paginationState.total > 0"
        :page="paginationState.page"
        :page-size="paginationState.pageSize"
        :total="paginationState.total"
        compact
        @update:page="paginationState.setPage"
        @update:page-size="paginationState.setPageSize"
      />
    </div>
  </n-card>
</template>
