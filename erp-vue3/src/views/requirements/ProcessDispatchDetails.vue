<script setup lang="ts">
import { computed, h, ref, watch } from 'vue'
import { AlertTriangle, ClipboardList, History } from 'lucide-vue-next'
import {
  NAlert,
  NButton,
  NDataTable,
  NEmpty,
  NInput,
  NModal,
  NTag,
  NTimeline,
  NTimelineItem,
  type DataTableColumns,
} from 'naive-ui'
import TablePagination from '@/components/TablePagination.vue'
import { createIndexColumn, usePagination } from '@/composables/usePagination'
import {
  displayProcessName,
  formatDevLabel,
  operTypeLabel,
  resolveProcessStateMeta,
  type DispatchOperLogItem,
  type DispatchProcessStep,
} from './dispatch.types'

const props = defineProps<{
  loading: boolean
  activeProcesses: DispatchProcessStep[]
  logs: DispatchOperLogItem[]
  logsLoading: boolean
  terminateOpen: boolean
  ending: boolean
  activeLineLabel: string
}>()

const emit = defineEmits<{
  'update:terminateOpen': [val: boolean]
  'confirmTerminate': [remark: string | null]
}>()

const terminateRemark = ref('')
const processPager = usePagination(() => props.activeProcesses)

watch(
  () => props.activeLineLabel,
  () => {
    processPager.resetPage()
  },
)

watch(
  () => props.terminateOpen,
  (open) => {
    if (open) {
      terminateRemark.value = ''
    }
  },
)

const processColumns = computed<DataTableColumns<DispatchProcessStep>>(() => [
  createIndexColumn<DispatchProcessStep>(processPager.rowIndexOffset),
  {
    title: '工序',
    key: 'processName',
    minWidth: 150,
    render: (row) =>
      h('div', { class: 'flex flex-wrap items-center gap-1.5' }, [
        h('span', { class: 'font-medium text-[var(--text-primary)]' }, displayProcessName(row)),
        row.needAttach === '1'
          ? h(NTag, { size: 'tiny', bordered: false, type: 'warning' }, { default: () => '需附件' })
          : null,
      ]),
  },
  {
    title: '状态',
    key: 'status',
    width: 112,
    align: 'center',
    render: (row) => {
      const meta = resolveProcessStateMeta(row)
      return h(NTag, { size: 'small', round: true, type: meta.tone }, { default: () => meta.label })
    },
  },
  {
    title: '承接人',
    key: 'devUserName',
    width: 160,
    align: 'center',
    render: (row) =>
      h(
        'span',
        { class: 'text-[var(--text-secondary)]' },
        formatDevLabel(row.devUserName, row.devUserNickName),
      ),
  },
  {
    title: '完成时间',
    key: 'devFinishTime',
    width: 165,
    align: 'center',
    render: (row) =>
      h(
        'span',
        { class: 'tabular-nums text-[12.5px] text-[var(--text-secondary)]' },
        row.devFinishTime || '--',
      ),
  },
  {
    title: '备注',
    key: 'devRemark',
    minWidth: 320,
    render: (row) =>
      h(
        'span',
        { class: 'whitespace-pre-wrap break-words text-[12.5px] leading-relaxed text-[var(--text-secondary)]' },
        row.devRemark || '--',
      ),
  },
])

function resolveTimelineType(operType?: string): 'success' | 'error' | 'warning' | 'info' | 'default' {
  switch (operType) {
    case 'check_pass':
    case 'archive':
    case 'finish':
    case 'dev_verify':
    case 'dev_finish':
      return 'success'
    case 'check_reject':
    case 'verify_reject':
    case 'invalid':
    case 'delete_file':
    case 'delete':
      return 'error'
    case 'rework':
    case 'end_line':
    case 'close_assign':
      return 'warning'
    case 'assign':
    case 'assign_group':
    case 'assign_staff':
    case 'reassign_staff':
      return 'info'
    default:
      return 'default'
  }
}

function submitTerminate() {
  emit('confirmTerminate', terminateRemark.value.trim() || null)
}
</script>

<template>
  <!-- 工序明细表 -->
  <section class="aura-card overflow-hidden">
    <div
      class="flex flex-wrap items-center justify-between gap-2 border-b border-[var(--border-hairline)] px-5 py-3.5"
    >
      <div class="flex items-center gap-2">
        <ClipboardList :size="16" class="text-[var(--brand-primary)]" />
        <h3 class="text-[14px] font-semibold text-[var(--text-primary)]">工序明细表</h3>
        <n-tag size="tiny" :bordered="false" type="primary">
          {{ activeProcesses.length }} 道工序
        </n-tag>
      </div>
      <span class="text-[12px] text-[var(--text-muted)]">
        仅列当前支线工序，备注与完成记录完整保留
      </span>
    </div>

    <n-data-table
      striped
      :loading="loading"
      :columns="processColumns"
      :data="processPager.pagedItems.value"
      :bordered="false"
      :row-key="(r: DispatchProcessStep) => r.processCode"
      :scroll-x="880"
      class="dispatch-process-table"
    >
      <template #empty>
        <div class="py-10">
          <n-empty description="当前支线暂无工序定义" />
        </div>
      </template>
    </n-data-table>

    <TablePagination
      v-model:page="processPager.page.value"
      v-model:page-size="processPager.pageSize.value"
      :total="processPager.total.value"
    />
  </section>

  <!-- 操作日志 -->
  <section class="aura-card p-5">
    <div
      class="mb-4 flex flex-wrap items-center justify-between gap-2 border-b border-[var(--border-hairline)] pb-3"
    >
      <div class="flex items-center gap-2">
        <History :size="16" class="text-[var(--brand-primary)]" />
        <h3 class="text-[14px] font-semibold text-[var(--text-primary)]">操作日志</h3>
        <n-tag v-if="logs.length" size="tiny" :bordered="false" type="default">
          {{ logs.length }} 条
        </n-tag>
      </div>
      <span class="text-[12px] text-[var(--text-muted)]">
        记录审核、归档、派发到组与派发到人流转轨迹
      </span>
    </div>

    <div v-if="logsLoading" class="py-6 text-center text-[12.5px] text-[var(--text-muted)]">
      正在加载操作日志…
    </div>
    <div v-else-if="!logs.length" class="py-6">
      <n-empty description="暂无操作日志" />
    </div>
    <n-timeline v-else>
      <n-timeline-item
        v-for="(item, idx) in logs"
        :key="item.operId || `${item.operType}-${idx}`"
        :type="resolveTimelineType(item.operType)"
        :title="operTypeLabel(item.operType)"
        :time="item.createTime || item.operTime || ''"
      >
        <div class="flex flex-wrap items-center gap-2 text-[12.5px] text-[var(--text-secondary)]">
          <span v-if="item.operUserNickName || item.operUserName" class="font-medium text-[var(--text-primary)]">
            {{ item.operUserNickName || item.operUserName }}
          </span>
          <span v-if="item.remark" class="text-[var(--text-muted)]">
            · {{ item.remark }}
          </span>
        </div>
      </n-timeline-item>
    </n-timeline>
  </section>

  <!-- 结束本线确认弹窗 -->
  <n-modal
    :show="terminateOpen"
    preset="card"
    title="结束本线"
    style="width: 480px; max-width: 92vw"
    :mask-closable="false"
    @update:show="(v) => emit('update:terminateOpen', v)"
  >
    <div class="space-y-4">
      <n-alert type="warning" :bordered="false">
        <template #icon>
          <AlertTriangle :size="16" />
        </template>
        确认结束「{{ activeLineLabel || '当前支线' }}」后，后续未派出的工序将标记为「不适用」，任务将随之结单。
      </n-alert>

      <div class="space-y-1.5">
        <label class="block text-[12.5px] font-medium text-[var(--text-secondary)]">
          结束原因（可选）
        </label>
        <n-input
          v-model:value="terminateRemark"
          type="textarea"
          :rows="3"
          maxlength="500"
          show-count
          placeholder="例如：本批次样卡无需再做检测表或送检，直接收口结单"
        />
      </div>
    </div>

    <template #footer>
      <div class="flex items-center justify-end gap-2.5">
        <n-button :disabled="ending" @click="emit('update:terminateOpen', false)">
          取消
        </n-button>
        <n-button type="error" :loading="ending" @click="submitTerminate">
          确认结束
        </n-button>
      </div>
    </template>
  </n-modal>
</template>

<style scoped>
:deep(.dispatch-process-table .n-data-table-td) {
  vertical-align: top;
}
</style>
