import { computed, h, ref, toValue, watch, type MaybeRefOrGetter } from 'vue'
import type { DataTableBaseColumn } from 'naive-ui'

/**
 * 统一前端本地分页切片与页码自愈（列表缩短超界自动回退末页，切换每页条数回到第 1 页）。
 */
export function usePagination<T>(
  itemsSource: MaybeRefOrGetter<readonly T[]>,
  defaultPageSize = 20,
) {
  const page = ref(1)
  const pageSize = ref(defaultPageSize)

  const list = computed(() => toValue(itemsSource))
  const total = computed(() => list.value.length)
  const totalPages = computed(() => Math.max(1, Math.ceil(total.value / pageSize.value)))

  watch(pageSize, () => {
    page.value = 1
  })

  watch([total, pageSize], () => {
    if (page.value > totalPages.value) {
      page.value = totalPages.value
    } else if (page.value < 1) {
      page.value = 1
    }
  })

  const pagedItems = computed<T[]>(() => {
    const safePage = Math.min(Math.max(1, page.value), totalPages.value)
    const start = (safePage - 1) * pageSize.value
    return list.value.slice(start, start + pageSize.value) as T[]
  })

  const rowIndexOffset = computed(() => (page.value - 1) * pageSize.value)

  function resetPage() {
    page.value = 1
  }

  return {
    page,
    pageSize,
    total,
    totalPages,
    pagedItems,
    rowIndexOffset,
    resetPage,
  }
}

/**
 * 统一业务表格「序号」列（从 1 开始，跨页按 offset + index + 1 连续递增）。
 */
export function createIndexColumn<T>(
  offset: MaybeRefOrGetter<number> = 0,
): DataTableBaseColumn<T> {
  return {
    title: '序号',
    key: '__rowIndex',
    width: 60,
    align: 'center',
    render: (_row, index) =>
      h(
        'span',
        { class: 'tabular-nums text-[12.5px] font-medium text-[var(--text-muted)]' },
        String(toValue(offset) + index + 1),
      ),
  }
}
