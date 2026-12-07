import { computed, ref, shallowRef } from 'vue'
import { useMessage } from 'naive-ui'
import type { Page } from '@/api/workflow'

export interface ServerPagination {
  page: number
  pageSize: number
  total: number
  setPage: (page: number) => void
  setPageSize: (size: number) => void
}

export type WorkflowBadgeTone = 'violet' | 'amber' | 'emerald' | 'sky' | 'rose' | 'neutral'

export interface WorkflowColumn<T = any> {
  title: string
  text: (row: T) => string | number | null | undefined
  badgeTone?: (row: T) => WorkflowBadgeTone | undefined
  width?: string
  minWidth?: string
  align?: 'left' | 'center' | 'right'
  nowrap?: boolean
  mono?: boolean
}

export function useWorkflowActions() {
  const message = useMessage()
  const busy = ref(false)
  async function run(operation: () => Promise<unknown>, success?: string) {
    if (busy.value) return false
    busy.value = true
    try {
      await operation()
      if (success) message.success(success)
      return true
    } catch (error) {
      message.error(error instanceof Error ? error.message.split(/\r?\n/)[0] || '操作失败' : '操作失败')
      return false
    } finally {
      busy.value = false
    }
  }
  return { busy, message, run }
}

export function useWorkflowPage<T>(fetchPage: (page: number, size: number) => Promise<Page<T>>) {
  const message = useMessage()
  const rows = shallowRef<T[]>([])
  const page = ref(1)
  const pageSize = ref(20)
  const total = ref(0)
  const loading = ref(false)
  const pageCount = computed(() => Math.max(1, Math.ceil(total.value / pageSize.value)))
  let request = 0
  async function load(next = page.value) {
    const current = ++request
    loading.value = true
    try {
      const response = await fetchPage(next, pageSize.value)
      if (current !== request) return
      rows.value = response.rows ?? []
      total.value = Number(response.total) || 0
      page.value = next
      if (!rows.value.length && next > pageCount.value) await load(pageCount.value)
    } catch (error) {
      if (current !== request) return
      rows.value = []
      total.value = 0
      page.value = 1
      message.error(error instanceof Error ? error.message.split(/\r?\n/)[0] || '加载失败' : '加载失败')
    } finally {
      if (current === request) loading.value = false
    }
  }
  const pagination = computed<ServerPagination>(() => ({
    page: page.value,
    pageSize: pageSize.value,
    total: total.value,
    setPage: (next) => { void load(next) },
    setPageSize: (size) => { pageSize.value = size; void load(1) },
  }))
  return { rows, page, pagination, loading, load }
}
