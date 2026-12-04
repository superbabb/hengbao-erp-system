<script setup lang="ts" generic="T">
import { computed } from 'vue'
import { NCard, NEmpty, NSpin, NTable } from 'naive-ui'
import TablePagination from '@/components/TablePagination.vue'
import { usePagination } from '@/composables/usePagination'
import type { ServerPagination } from './workflowTable'

const props = defineProps<{
  rows: T[]
  rowKey: (row: T) => string
  columns: Array<{ title: string; text: (row: T) => string | number | null | undefined }>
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
    <div v-if="$slots.toolbar" class="mb-4 flex flex-wrap items-center gap-2">
      <slot name="toolbar" />
    </div>
    <n-spin :show="loading">
      <div v-if="visibleRows.length" class="overflow-auto">
        <n-table class="aura-native-table" :bordered="false" size="small" :single-line="false">
          <thead>
            <tr>
              <th>序号</th>
              <th v-for="column in columns" :key="column.title">{{ column.title }}</th>
              <th v-if="$slots.actions">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="(row, index) in visibleRows" :key="rowKey(row)">
              <td>{{ rowOffset + index + 1 }}</td>
              <td v-for="column in columns" :key="column.title">{{ column.text(row) ?? '—' }}</td>
              <td v-if="$slots.actions">
                <div class="flex flex-wrap gap-1"><slot name="actions" :row="row" /></div>
              </td>
            </tr>
          </tbody>
        </n-table>
      </div>
      <n-empty v-else description="暂无数据" class="py-8" />
    </n-spin>
    <TablePagination v-if="paginationState.total > 0" :page="paginationState.page" :page-size="paginationState.pageSize"
      :total="paginationState.total" compact @update:page="paginationState.setPage" @update:page-size="paginationState.setPageSize" />
  </n-card>
</template>
