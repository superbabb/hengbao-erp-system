<script setup lang="ts">
import { computed, h, reactive, ref, watch } from 'vue'
import {
  AlertTriangle,
  CheckCircle2,
  Download,
  FileText,
  FolderKanban,
  GitBranch,
  History,
  Paperclip,
  RotateCcw,
  Search,
  Send,
  UploadCloud,
  UserCheck,
  X,
  XCircle,
} from 'lucide-vue-next'
import {
  NAlert,
  NButton,
  NDataTable,
  NDrawer,
  NDrawerContent,
  NEmpty,
  NForm,
  NFormItem,
  NInput,
  NModal,
  NRadioButton,
  NRadioGroup,
  NSelect,
  NSkeleton,
  NTag,
  NTimeline,
  NTimelineItem,
  useDialog,
  useMessage,
  type DataTableColumns,
  type DataTableRowKey,
  type SelectOption,
} from 'naive-ui'
import TablePagination from '@/components/TablePagination.vue'
import { createIndexColumn, usePagination } from '@/composables/usePagination'
import {
  formatDateTime,
  formatDevLabel,
  getCategoryLabel,
  getGroupLabel,
  getLatestDevText,
  getLineLabel,
  getProcessStatusMeta,
  getTaskLineLabel,
  getTaskStatusMeta,
  type DevProcessItem,
  type DevUserOption,
  type DispatchRouteQuery,
  type MyTaskDataHandlers,
  type PendingDispatchItem,
  type ReassignableItem,
  type ReqReportData,
  type ReworkPointOption,
  type ReworkableTaskItem,
  type TaskDetailData,
  type TempSearchFileItem,
  type UserGroupOption,
} from './mytask.types'

export interface VerifyModalTarget {
  process: DevProcessItem
  taskNo?: string | null
  fileName?: string | null
  initialPass: boolean
}

export interface ReportModalTarget {
  fileId: string
  taskId?: string | null
  fileName?: string
  reqCode?: string
}

const props = defineProps<{
  handlers: MyTaskDataHandlers
  isIndustrialDispatcher: boolean
  myGroups: UserGroupOption[]

  completeOpen: boolean
  completeTarget: DevProcessItem | null

  verifyOpen: boolean
  verifyTarget: VerifyModalTarget | null

  reassignOpen: boolean
  reassignTarget: ReassignableItem | null

  reportOpen: boolean
  reportTarget: ReportModalTarget | null

  tempDispatchOpen: boolean

  reworkOpen: boolean
  reworkTarget: ReworkableTaskItem | null

  terminateOpen: boolean
  terminateTarget: PendingDispatchItem | null

  detailOpen: boolean
  detailTaskId: string | null
  detailEditHint: boolean

  dispatchPreviewOpen: boolean
  dispatchPreviewQuery: DispatchRouteQuery | null
}>()

const emit = defineEmits<{
  'update:completeOpen': [val: boolean]
  'update:verifyOpen': [val: boolean]
  'update:reassignOpen': [val: boolean]
  'update:reportOpen': [val: boolean]
  'update:tempDispatchOpen': [val: boolean]
  'update:reworkOpen': [val: boolean]
  'update:terminateOpen': [val: boolean]
  'update:detailOpen': [val: boolean]
  'update:dispatchPreviewOpen': [val: boolean]
  'mutated': [scope: 'process' | 'dispatcher' | 'all']
}>()

const message = useMessage()
const dialog = useDialog()

// ==================== 1. 提交完成弹窗 ====================
const completeSubmitting = ref(false)
const reqDownloading = ref(false)
const completeRemark = ref('')
const completeFile = ref<File | null>(null)
const attachInputRef = ref<HTMLInputElement | null>(null)

const isDataComplete = computed(() => props.completeTarget?.lineType === 'data')

watch(
  () => [props.completeOpen, props.completeTarget] as const,
  ([open]) => {
    if (!open) return
    completeSubmitting.value = false
    reqDownloading.value = false
    completeRemark.value = ''
    completeFile.value = null
    if (attachInputRef.value) attachInputRef.value.value = ''
  },
)

function handleCompleteFileChange(e: Event) {
  const input = e.target as HTMLInputElement
  completeFile.value = input.files?.[0] || null
}

function handleCompleteDrop(e: DragEvent) {
  const file = e.dataTransfer?.files?.[0] || null
  if (file) completeFile.value = file
}

async function handleDownloadReqInComplete() {
  const fileId = props.completeTarget?.fileId
  if (!fileId) {
    message.warning('拿不到需求 ID，无法下载')
    return
  }
  reqDownloading.value = true
  try {
    await props.handlers.downloadRequirementFile(fileId, props.completeTarget?.fileName)
  } catch (err) {
    message.error(err instanceof Error ? err.message : '需求表下载失败')
  } finally {
    reqDownloading.value = false
  }
}

function handleSubmitComplete() {
  const target = props.completeTarget
  if (!target || completeSubmitting.value) return
  if (!isDataComplete.value && target.needAttach === '1' && !completeFile.value) {
    message.warning('该过程需要上传附件后才能提交')
    return
  }
  const confirmContent = isDataComplete.value
    ? '确认完成？「数据组线」不需要验收，完成后这条线即结束。'
    : '确认提交？提交后由派发人员验收，通过才算完成。'
  dialog.info({
    title: isDataComplete.value ? '确认完成工序' : '确认提交验收',
    content: confirmContent,
    positiveText: '确认提交',
    negativeText: '取消',
    onPositiveClick: async () => {
      completeSubmitting.value = true
      try {
        const msg = await props.handlers.completeProcess({
          processId: target.processId,
          lineType: target.lineType || '',
          remark: completeRemark.value.trim(),
          file: completeFile.value,
        })
        message.success(msg || '已提交')
        emit('update:completeOpen', false)
        emit('mutated', 'process')
      } catch (err) {
        message.error(err instanceof Error ? err.message : '提交完成失败')
      } finally {
        completeSubmitting.value = false
      }
    },
  })
}

// ==================== 2. 验收通过 / 退回意见弹窗 ====================
const verifySubmitting = ref(false)
const verifyPass = ref(true)
const verifyRemark = ref('')

watch(
  () => [props.verifyOpen, props.verifyTarget] as const,
  ([open, target]) => {
    if (!open || !target) return
    verifySubmitting.value = false
    verifyPass.value = target.initialPass
    verifyRemark.value = ''
  },
)

async function handleSubmitVerify() {
  const target = props.verifyTarget
  if (!target || verifySubmitting.value) return
  verifySubmitting.value = true
  try {
    const msg = await props.handlers.verifyProcess({
      processId: target.process.processId,
      pass: verifyPass.value,
      remark: verifyRemark.value.trim() || null,
    })
    message.success(msg || '已处理')
    emit('update:verifyOpen', false)
    emit('mutated', 'all')
  } catch (err) {
    message.error(err instanceof Error ? err.message : '验收处理失败')
  } finally {
    verifySubmitting.value = false
  }
}

async function handleDownloadVerifyAttach(proc: DevProcessItem) {
  try {
    await props.handlers.downloadProcessAttach(proc)
  } catch (err) {
    message.error(err instanceof Error ? err.message : '附件下载失败')
  }
}

// ==================== 3. 更换开发人员弹窗（共用人员加载） ====================
const devUserLoading = ref(false)
const devUserOptions = ref<DevUserOption[]>([])
let devUserSeq = 0

async function loadDevUsers(groupCode: string) {
  const seq = ++devUserSeq
  devUserLoading.value = true
  devUserOptions.value = []
  try {
    const list = await props.handlers.fetchDevUsers(groupCode)
    if (seq !== devUserSeq) return
    devUserOptions.value = list.filter((u) => u && u.userId)
  } catch {
    if (seq === devUserSeq) devUserOptions.value = []
  } finally {
    if (seq === devUserSeq) devUserLoading.value = false
  }
}

const reassignSubmitting = ref(false)
const reassignForm = reactive({
  newDevUserId: null as string | null,
  remark: '',
})

const isSystemReassign = computed(() => (props.reassignTarget?.groupCode || '') === 'system')
const isMixedReassign = computed(() => (props.reassignTarget?.devUserCount || 1) > 1)
const reassignSelectOptions = computed<SelectOption[]>(() =>
  devUserOptions.value.map((u) => ({
    label: u.nickName ? `${u.nickName}（${u.userName}）` : u.userName,
    value: u.userId,
    disabled: u.userId === props.reassignTarget?.devUserId && !isMixedReassign.value,
  })),
)

watch(
  () => [props.reassignOpen, props.reassignTarget] as const,
  ([open, target]) => {
    if (!open || !target) return
    reassignSubmitting.value = false
    reassignForm.newDevUserId = null
    reassignForm.remark = ''
    void loadDevUsers(target.groupCode || 'system')
  },
)

function handleSubmitReassign() {
  const target = props.reassignTarget
  if (!target || reassignSubmitting.value) return
  if (!reassignForm.newDevUserId) {
    message.warning('请选择新的开发人员')
    return
  }
  if (reassignForm.newDevUserId === target.devUserId && !isMixedReassign.value) {
    message.warning('新人员与当前人员是同一个人，无需更换')
    return
  }
  const tip = isSystemReassign.value
    ? '确认把该任务下全部需求表的这道工序一起改派给新的人员？'
    : '确认把这道工序改派给新的人员？'
  dialog.warning({
    title: '确认更换开发人员',
    content: tip,
    positiveText: '确认更换',
    negativeText: '取消',
    onPositiveClick: async () => {
      reassignSubmitting.value = true
      try {
        const msg = await props.handlers.reassignProcess({
          processId: target.processId,
          devUserId: reassignForm.newDevUserId!,
          remark: reassignForm.remark.trim(),
        })
        message.success(msg || '已更换')
        emit('update:reassignOpen', false)
        emit('mutated', 'dispatcher')
      } catch (err) {
        message.error(err instanceof Error ? err.message : '更换人员失败')
      } finally {
        reassignSubmitting.value = false
      }
    },
  })
}

// ==================== 4. 报告汇总弹窗 ====================
const reportLoading = ref(false)
const reportDownloading = ref(false)
const reportData = ref<ReqReportData>({
  fileId: '',
  taskId: null,
  fileName: '',
  reqCode: '',
  processCount: 0,
  attachCount: 0,
  lines: [],
})

watch(
  () => [props.reportOpen, props.reportTarget] as const,
  async ([open, target]) => {
    if (!open || !target) return
    reportLoading.value = true
    reportData.value = {
      fileId: target.fileId,
      taskId: target.taskId ?? null,
      fileName: target.fileName || '',
      reqCode: target.reqCode || '',
      processCount: 0,
      attachCount: 0,
      lines: [],
    }
    try {
      reportData.value = await props.handlers.fetchReqReport(target.fileId, target.taskId)
    } catch (err) {
      message.error(err instanceof Error ? err.message : '加载报告汇总失败')
    } finally {
      reportLoading.value = false
    }
  },
)

async function handleDownloadReportAttach(proc: DevProcessItem) {
  try {
    await props.handlers.downloadProcessAttach(proc)
  } catch (err) {
    message.error(err instanceof Error ? err.message : '附件下载失败')
  }
}

async function handleDownloadReportAll() {
  if (!reportData.value.attachCount || reportDownloading.value) return
  reportDownloading.value = true
  try {
    await props.handlers.downloadReportZip(reportData.value)
  } catch (err) {
    message.error(err instanceof Error ? err.message : '打包下载失败')
  } finally {
    reportDownloading.value = false
  }
}

// ==================== 5. 临时派单 · 选需求弹窗 ====================
const tempLoading = ref(false)
const tempKeyword = ref('')
const tempGroup = ref('')
const tempFiles = ref<TempSearchFileItem[]>([])
const tempCheckedKeys = ref<DataTableRowKey[]>([])
const tempPager = usePagination(tempFiles)

const tempGroupOptions = computed<SelectOption[]>(() =>
  props.myGroups.map((g) => ({ label: g.groupLabel, value: g.groupCode })),
)

const tempGroupCode = computed(
  () => tempGroup.value || props.myGroups[0]?.groupCode || '',
)
const tempMultiSelect = computed(() => tempGroupCode.value === 'system')
const tempSelectedRows = computed(() => {
  const set = new Set(tempCheckedKeys.value.map(String))
  return tempFiles.value.filter((f) => set.has(f.fileId))
})
const tempSelectedProjectId = computed(() => tempSelectedRows.value[0]?.projectId || '')
const tempSelectedProjectName = computed(() => tempSelectedRows.value[0]?.projectName || '')

async function searchTempFiles() {
  tempLoading.value = true
  tempCheckedKeys.value = []
  tempPager.resetPage()
  try {
    tempFiles.value = await props.handlers.searchTempFiles(tempKeyword.value)
  } catch {
    tempFiles.value = []
  } finally {
    tempLoading.value = false
  }
}

watch(
  () => props.tempDispatchOpen,
  (open) => {
    if (!open) return
    tempKeyword.value = ''
    tempGroup.value = props.myGroups[0]?.groupCode || ''
    tempCheckedKeys.value = []
    tempPager.resetPage()
    void searchTempFiles()
  },
)

watch(tempGroup, () => {
  tempCheckedKeys.value = []
})

function handleTempCheckChange(keys: DataTableRowKey[]) {
  if (!tempMultiSelect.value && keys.length > 1) {
    tempCheckedKeys.value = [keys[keys.length - 1]!]
    return
  }
  tempCheckedKeys.value = keys
}

const tempColumns = computed<DataTableColumns<TempSearchFileItem>>(() => [
  {
    type: 'selection',
    width: 44,
    disabled: (row) => {
      if (row.inProgress === '1') return true
      if (!tempMultiSelect.value) return false
      const pid = tempSelectedProjectId.value
      return Boolean(pid && (row.projectId || '') !== pid)
    },
  },
  createIndexColumn<TempSearchFileItem>(tempPager.rowIndexOffset),
  {
    title: '需求名称',
    key: 'fileName',
    minWidth: 260,
    ellipsis: { tooltip: true },
    render: (row) =>
      h('div', { class: 'flex items-center gap-2' }, [
        h('span', { class: 'font-medium text-[var(--text-primary)]' }, row.fileName),
        row.inProgress === '1'
          ? h(NTag, { size: 'tiny', round: true, type: 'warning' }, { default: () => '进行中' })
          : null,
      ]),
  },
  {
    title: '需求编号',
    key: 'reqCode',
    width: 150,
    render: (row) =>
      h(
        'span',
        { class: 'font-mono text-[12px] text-[var(--text-secondary)]' },
        row.reqCode || '---',
      ),
  },
  {
    title: '项目名称',
    key: 'projectName',
    minWidth: 180,
    ellipsis: { tooltip: true },
    render: (row) =>
      h('span', { class: 'text-[12.5px] text-[var(--text-secondary)]' }, row.projectName || '--'),
  },
])

function handlePickTempFiles() {
  const picked = tempSelectedRows.value
  if (!picked.length) {
    message.warning('请先勾选要派发的需求表')
    return
  }
  const groupCode = tempGroupCode.value
  if (!groupCode) {
    message.warning('你不在任何可派发的组里，无法临时派单')
    return
  }
  const finalPicked = tempMultiSelect.value ? picked : [picked[0]!]
  const first = finalPicked[0]!
  const fileIds = finalPicked.map((r) => r.fileId).filter(Boolean)

  emit('update:tempDispatchOpen', false)
  props.handlers.openDispatchPage({
    groupCode,
    fileId: first.fileId,
    fileName: finalPicked.length > 1 ? first.projectName || first.fileName : first.fileName,
    reqCode: finalPicked.length > 1 ? undefined : first.reqCode || undefined,
    projectId: first.projectId || undefined,
    projectName: first.projectName || undefined,
    temp: 1,
    fileIds: fileIds.length > 1 ? fileIds.join(',') : undefined,
  })
}

// ==================== 6. 返工 / 逐工序返工弹窗 ====================
const reworkLoadingProcs = ref(false)
const reworkSubmitting = ref(false)
const reworkProcesses = ref<ReworkPointOption[]>([])
const reworkForm = reactive({
  fromProcessId: null as string | null,
  newDevUserId: null as string | null,
  remark: '',
})

const reworkProcessLevel = computed(() => props.reworkTarget?.groupCode === 'industrial')
const reworkProcessOptions = computed<SelectOption[]>(() =>
  reworkProcesses.value.map((p) => ({
    label: `${p.seqNo}. ${p.processName}`,
    value: p.processId,
  })),
)
const reworkDevOptions = computed<SelectOption[]>(() =>
  devUserOptions.value.map((u) => ({
    label: u.nickName ? `${u.nickName}（${u.userName}）` : u.userName,
    value: u.userId,
  })),
)

watch(
  () => [props.reworkOpen, props.reworkTarget] as const,
  async ([open, target]) => {
    if (!open || !target) return
    reworkSubmitting.value = false
    reworkProcesses.value = []
    reworkForm.fromProcessId = null
    reworkForm.newDevUserId = target.devUserId || null
    reworkForm.remark = ''

    void loadDevUsers(target.groupCode || 'system')

    if (!target.fileId) return
    reworkLoadingProcs.value = true
    try {
      const list = await props.handlers.fetchReworkProcesses(target.fileId, {
        taskId: target.taskId,
        assignId: target.assignId,
        processLevel: target.groupCode === 'industrial',
      })
      reworkProcesses.value = list
      reworkForm.fromProcessId = list[0]?.processId ?? null
    } catch {
      reworkProcesses.value = []
    } finally {
      reworkLoadingProcs.value = false
    }
  },
)

function handleSubmitRework() {
  const target = props.reworkTarget
  if (!target || reworkSubmitting.value) return
  if (!reworkForm.newDevUserId) {
    message.warning('请选择返工后派给谁')
    return
  }
  if (!reworkForm.fromProcessId) {
    message.warning('请选择返工点（从哪个过程开始重做）')
    return
  }
  const fromOpt = reworkProcesses.value.find((p) => p.processId === reworkForm.fromProcessId)
  const fromName = fromOpt?.processName || (target.taskId ? '第一道工序' : '第一个过程')
  const tip = reworkProcessLevel.value
    ? `从「${fromName}」重做？`
    : target.taskId
      ? `任务下全部需求表从「${fromName}」重做？`
      : `从「${fromName}」重做？`

  dialog.warning({
    title: reworkProcessLevel.value ? '确认逐工序返工' : '确认发起返工',
    content: tip,
    positiveText: '确认返工',
    negativeText: '取消',
    onPositiveClick: async () => {
      reworkSubmitting.value = true
      try {
        const msg = await props.handlers.submitRework({
          taskId: target.taskId,
          assignId: target.assignId,
          processLevel: reworkProcessLevel.value,
          fromProcessId: reworkForm.fromProcessId!,
          newDevUserId: reworkForm.newDevUserId!,
          remark: reworkForm.remark.trim(),
        })
        message.success(msg || '已返工')
        emit('update:reworkOpen', false)
        emit('mutated', 'all')
      } catch (err) {
        message.error(err instanceof Error ? err.message : '发起返工失败')
      } finally {
        reworkSubmitting.value = false
      }
    },
  })
}

// ==================== 7. 终止本线弹窗 ====================
const terminateSubmitting = ref(false)
const terminateRemark = ref('')

watch(
  () => [props.terminateOpen, props.terminateTarget] as const,
  ([open]) => {
    if (!open) return
    terminateSubmitting.value = false
    terminateRemark.value = ''
  },
)

async function handleSubmitTerminate() {
  const target = props.terminateTarget
  if (!target || terminateSubmitting.value) return
  terminateSubmitting.value = true
  try {
    const msg = await props.handlers.terminateLine({
      assignId: target.assignId,
      lineType: target.lineType || null,
      remark: terminateRemark.value.trim() || null,
    })
    message.success(msg || '已终止')
    emit('update:terminateOpen', false)
    emit('mutated', 'dispatcher')
  } catch (err) {
    message.error(err instanceof Error ? err.message : '终止本线失败')
  } finally {
    terminateSubmitting.value = false
  }
}

// ==================== 8. 任务详情抽屉（兜底内置视图） ====================
const detailLoading = ref(false)
const detailData = ref<TaskDetailData | null>(null)

watch(
  () => [props.detailOpen, props.detailTaskId] as const,
  async ([open, taskId]) => {
    if (!open || !taskId) return
    detailLoading.value = true
    detailData.value = null
    try {
      detailData.value = await props.handlers.fetchTaskDetail(taskId)
    } catch {
      detailData.value = null
    } finally {
      detailLoading.value = false
    }
  },
)

async function handleDownloadDetailFile(fileId: string, fileName: string) {
  try {
    await props.handlers.downloadRequirementFile(fileId, fileName)
  } catch (err) {
    message.error(err instanceof Error ? err.message : '需求表下载失败')
  }
}
</script>

<template>
  <!-- 1. 提交完成弹窗 -->
  <n-modal
    :show="completeOpen"
    preset="card"
    :title="isDataComplete ? '数据组确认完成' : '提交完成'"
    style="width: 540px; max-width: 92vw"
    :mask-closable="false"
    @update:show="(v) => emit('update:completeOpen', v)"
  >
    <n-form label-placement="top" class="space-y-1">
      <n-form-item label="需求">
        <div
          class="w-full rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3 py-2 text-[13px] font-medium text-[var(--text-primary)]"
        >
          {{ completeTarget?.fileName || '--' }}
        </div>
      </n-form-item>

      <n-form-item label="过程">
        <div
          class="flex w-full items-center justify-between gap-2 rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3 py-2 text-[13px] text-[var(--text-primary)]"
        >
          <span>
            {{ completeTarget?.seqNo ? `${completeTarget.seqNo}. ` : '' }}{{ completeTarget?.processName || '--' }}
          </span>
          <n-tag v-if="completeTarget?.lineType" size="small" :bordered="false" type="primary">
            {{ getLineLabel(completeTarget.lineType) }}
          </n-tag>
        </div>
      </n-form-item>

      <!-- 数据组分支：下载需求表，不要附件和开发说明 -->
      <n-form-item v-if="isDataComplete" label="需求表">
        <div
          class="flex w-full items-center justify-between gap-3 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3.5 py-3"
        >
          <div class="space-y-0.5">
            <div class="text-[13px] font-medium text-[var(--text-primary)]">
              核对需求表当前版本
            </div>
            <div class="text-[12px] text-[var(--text-muted)]">
              下载该需求当前版本的文件，确认完毕即可直接提交完成（无需验收）
            </div>
          </div>
          <n-button
            size="small"
            secondary
            type="primary"
            :loading="reqDownloading"
            @click="handleDownloadReqInComplete"
          >
            <template #icon>
              <Download :size="14" />
            </template>
            下载需求表
          </n-button>
        </div>
      </n-form-item>

      <!-- 研发分支：附件 + 开发说明 -->
      <template v-else>
        <n-form-item
          :label="completeTarget?.needAttach === '1' ? '交付附件（必传）' : '交付附件（可选）'"
          :required="completeTarget?.needAttach === '1'"
        >
          <div class="w-full space-y-2">
            <div
              class="flex cursor-pointer flex-col items-center justify-center gap-1.5 rounded-[10px] border border-dashed border-[var(--brand-tint-border)] bg-[var(--card-subtle-bg)] px-4 py-5 text-center transition-colors hover:bg-[var(--surface-hover)]"
              @click="attachInputRef?.click()"
              @dragover.prevent
              @drop.prevent="handleCompleteDrop"
            >
              <UploadCloud :size="24" class="text-[var(--brand-primary)]" />
              <div class="text-[13px] font-medium text-[var(--text-primary)]">
                点击选择或拖拽单个附件到此区域
              </div>
              <div class="text-[11.5px] text-[var(--text-muted)]">
                {{
                  completeTarget?.needAttach === '1'
                    ? '该过程必须上传附件才能提交验收。'
                    : '如无输出包可跳过上传，直接填写开发说明。'
                }}
              </div>
              <input
                ref="attachInputRef"
                type="file"
                class="hidden"
                @change="handleCompleteFileChange"
              />
            </div>

            <div
              v-if="completeFile"
              class="flex items-center justify-between gap-2 rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-bg)] px-3 py-2 text-[12.5px]"
            >
              <div class="flex min-w-0 items-center gap-2">
                <Paperclip :size="14" class="shrink-0 text-[var(--brand-primary)]" />
                <span class="truncate font-medium text-[var(--text-primary)]">
                  {{ completeFile.name }}
                </span>
              </div>
              <n-button
                size="tiny"
                quaternary
                circle
                class="no-lift"
                aria-label="移除已选附件"
                @click="completeFile = null"
              >
                <template #icon>
                  <X :size="13" />
                </template>
              </n-button>
            </div>
          </div>
        </n-form-item>

        <n-form-item label="开发说明">
          <n-input
            v-model:value="completeRemark"
            type="textarea"
            :rows="4"
            maxlength="1000"
            show-count
            placeholder="可选。会记入过程记录"
          />
        </n-form-item>
      </template>
    </n-form>

    <template #footer>
      <div class="flex items-center justify-end gap-2.5">
        <n-button :disabled="completeSubmitting" @click="emit('update:completeOpen', false)">
          取消
        </n-button>
        <n-button type="primary" :loading="completeSubmitting" @click="handleSubmitComplete">
          提交
        </n-button>
      </div>
    </template>
  </n-modal>

  <!-- 2. 一级验收 / 退回意见弹窗 -->
  <n-modal
    :show="verifyOpen"
    preset="card"
    title="工序验收确认"
    style="width: 540px; max-width: 92vw"
    :mask-closable="false"
    @update:show="(v) => emit('update:verifyOpen', v)"
  >
    <div v-if="verifyTarget" class="space-y-4">
      <div
        class="space-y-2 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-3.5 text-[12.5px]"
      >
        <div class="flex flex-wrap items-center justify-between gap-2">
          <span class="font-semibold text-[var(--text-primary)]">
            {{ verifyTarget.fileName || verifyTarget.process.fileName || '--' }}
          </span>
          <span
            v-if="verifyTarget.taskNo || verifyTarget.process.taskNo"
            class="rounded-[5px] bg-[var(--brand-tint-bg)] px-2 py-0.5 font-mono text-[11px] font-semibold text-[var(--brand-primary)]"
          >
            {{ verifyTarget.taskNo || verifyTarget.process.taskNo }}
          </span>
        </div>

        <div class="flex flex-wrap items-center gap-x-4 gap-y-1 text-[var(--text-secondary)]">
          <span>
            工序：{{ verifyTarget.process.seqNo }}. {{ verifyTarget.process.processName }}
          </span>
          <span>
            提交人：{{ verifyTarget.process.devUserNickName || verifyTarget.process.devUserName || '--' }}
          </span>
          <span>完成时间：{{ formatDateTime(verifyTarget.process.devFinishTime) }}</span>
        </div>

        <div
          v-if="verifyTarget.process.devRemark"
          class="rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-bg)] px-3 py-2 text-[var(--text-secondary)]"
        >
          <span class="font-medium text-[var(--text-primary)]">开发说明：</span>
          {{ verifyTarget.process.devRemark }}
        </div>

        <div v-if="verifyTarget.process.hasAttach" class="flex items-center justify-between pt-0.5">
          <span class="text-[var(--text-muted)]">交付附件：</span>
          <n-button
            size="tiny"
            secondary
            type="primary"
            @click="handleDownloadVerifyAttach(verifyTarget.process)"
          >
            <template #icon>
              <Download :size="12" />
            </template>
            {{ verifyTarget.process.attachName || '下载附件' }}
          </n-button>
        </div>
      </div>

      <n-form label-placement="top" class="space-y-1">
        <n-form-item label="验收结论">
          <n-radio-group v-model:value="verifyPass">
            <n-radio-button :value="true">
              <span class="inline-flex items-center gap-1.5">
                <CheckCircle2 :size="14" class="text-[var(--status-success-text)]" />
                验收通过
              </span>
            </n-radio-button>
            <n-radio-button :value="false">
              <span class="inline-flex items-center gap-1.5">
                <XCircle :size="14" class="text-[var(--status-danger-text)]" />
                退回重提
              </span>
            </n-radio-button>
          </n-radio-group>
        </n-form-item>

        <n-form-item :label="verifyPass ? '验收意见（可选）' : '退回原因（建议填写，便于开发定位）'">
          <n-input
            v-model:value="verifyRemark"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-count
            :placeholder="verifyPass ? '可选，记录验收通过说明' : '请说明需要修改或补充的内容'"
          />
        </n-form-item>
      </n-form>
    </div>

    <template #footer>
      <div class="flex items-center justify-end gap-2.5">
        <n-button :disabled="verifySubmitting" @click="emit('update:verifyOpen', false)">
          取消
        </n-button>
        <n-button
          :type="verifyPass ? 'primary' : 'error'"
          :loading="verifySubmitting"
          @click="handleSubmitVerify"
        >
          {{ verifyPass ? '确认通过' : '确认退回' }}
        </n-button>
      </div>
    </template>
  </n-modal>

  <!-- 3. 更换开发人员弹窗 -->
  <n-modal
    :show="reassignOpen"
    preset="card"
    title="更换开发人员"
    style="width: 520px; max-width: 92vw"
    :mask-closable="false"
    @update:show="(v) => emit('update:reassignOpen', v)"
  >
    <n-form v-if="reassignTarget" label-placement="top" class="space-y-1">
      <n-form-item :label="isSystemReassign ? '项目名称' : '需求名称'">
        <div
          class="flex w-full items-center justify-between gap-2 rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3 py-2 text-[13px] font-medium text-[var(--text-primary)]"
        >
          <span class="truncate">{{ reassignTarget.fileName || reassignTarget.projectName || '--' }}</span>
          <n-tag size="small" :bordered="false" type="primary">
            {{ getLineLabel(reassignTarget.lineType) }}
          </n-tag>
        </div>
      </n-form-item>

      <n-form-item label="当前开发人员">
        <div
          class="flex w-full items-center gap-2 rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3 py-2 text-[13px] text-[var(--text-secondary)]"
        >
          <UserCheck :size="14" class="text-[var(--brand-primary)]" />
          <span>{{ reassignTarget.devUserNickName || reassignTarget.devUserName || '--' }}</span>
          <n-tag v-if="isMixedReassign" size="tiny" :bordered="false" type="warning">
            多人混合
          </n-tag>
        </div>
      </n-form-item>

      <n-form-item label="新开发人员" required>
        <div class="w-full space-y-1.5">
          <n-select
            v-model:value="reassignForm.newDevUserId"
            filterable
            :loading="devUserLoading"
            :options="reassignSelectOptions"
            placeholder="请选择新的开发人员"
          />
          <p class="text-[11.5px] text-[var(--text-muted)]">
            已提交/已完成的过程保留在原人员名下。
            <span v-if="!devUserLoading && !devUserOptions.length" class="text-[var(--status-warning-text)]">
              该组暂无可派发的开发人员（需先为用户分配成员角色）
            </span>
          </p>
        </div>
      </n-form-item>

      <n-form-item label="更换说明">
        <n-input
          v-model:value="reassignForm.remark"
          type="textarea"
          :rows="3"
          maxlength="1000"
          show-count
          placeholder="可选。会记入时间线"
        />
      </n-form-item>
    </n-form>

    <template #footer>
      <div class="flex items-center justify-end gap-2.5">
        <n-button :disabled="reassignSubmitting" @click="emit('update:reassignOpen', false)">
          取消
        </n-button>
        <n-button type="primary" :loading="reassignSubmitting" @click="handleSubmitReassign">
          确定
        </n-button>
      </div>
    </template>
  </n-modal>

  <!-- 4. 报告汇总弹窗 -->
  <n-modal
    :show="reportOpen"
    preset="card"
    title="报告汇总"
    style="width: 820px; max-width: 94vw"
    @update:show="(v) => emit('update:reportOpen', v)"
  >
    <div class="space-y-4">
      <div
        class="flex flex-wrap items-center justify-between gap-2 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-4 py-2.5"
      >
        <div class="flex flex-wrap items-center gap-2">
          <FileText :size="16" class="text-[var(--brand-primary)]" />
          <span class="text-[14px] font-semibold text-[var(--text-primary)]">
            {{ reportData.fileName || '--' }}
          </span>
          <n-tag size="small" :bordered="false" type="primary">
            <span class="font-mono">{{ reportData.reqCode || '---' }}</span>
          </n-tag>
        </div>
        <span class="text-[12px] text-[var(--text-muted)] tabular-nums">
          共 {{ reportData.processCount }} 个过程 / {{ reportData.attachCount }} 个附件
        </span>
      </div>

      <div v-if="reportLoading" class="space-y-3">
        <n-skeleton text :repeat="4" />
      </div>

      <div v-else-if="!reportData.lines.length" class="py-8">
        <n-empty description="该需求还没有任何派发记录" />
      </div>

      <div v-else class="aura-scroll max-h-[56vh] space-y-4 overflow-y-auto pr-1">
        <div
          v-for="line in reportData.lines"
          :key="line.assignId"
          class="rounded-[12px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-3.5"
        >
          <div class="mb-2.5 flex flex-wrap items-center gap-2">
            <n-tag size="small" :bordered="false" type="primary">
              {{ getLineLabel(line.lineType) }}
            </n-tag>
            <span class="text-[13px] font-semibold text-[var(--text-primary)]">
              {{ line.devUserNickName || line.devUserName || '--' }}
            </span>
            <n-tag v-if="line.assignLevel === 'rework'" size="tiny" :bordered="false" type="error">
              返工
            </n-tag>
            <n-tag v-if="line.done" size="tiny" :bordered="false" type="success">
              已完成
            </n-tag>
          </div>

          <div class="overflow-x-auto rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-bg)]">
            <table class="aura-native-table w-full border-collapse text-left text-[12.5px]">
              <thead>
                <tr class="border-b border-[var(--border-hairline)] text-[var(--text-secondary)]">
                  <th class="w-[56px] px-3 py-2 text-center font-semibold">序号</th>
                  <th
                    v-if="isIndustrialDispatcher || line.lineType !== 'system'"
                    class="px-3 py-2 font-semibold"
                  >
                    过程
                  </th>
                  <th
                    v-if="isIndustrialDispatcher || line.lineType !== 'system'"
                    class="w-[90px] px-3 py-2 font-semibold"
                  >
                    状态
                  </th>
                  <th class="w-[220px] px-3 py-2 font-semibold">附件</th>
                  <th class="px-3 py-2 font-semibold">说明 / 意见</th>
                </tr>
              </thead>
              <tbody>
                <tr
                  v-for="(proc, procIdx) in line.processes"
                  :key="proc.processId"
                  class="border-b border-[var(--border-hairline)] last:border-b-0"
                >
                  <td class="px-3 py-2 text-center tabular-nums font-medium text-[var(--text-muted)]">
                    {{ procIdx + 1 }}
                  </td>
                  <td
                    v-if="isIndustrialDispatcher || line.lineType !== 'system'"
                    class="px-3 py-2 font-medium text-[var(--text-primary)]"
                  >
                    {{ proc.seqNo }}. {{ proc.processName }}
                  </td>
                  <td
                    v-if="isIndustrialDispatcher || line.lineType !== 'system'"
                    class="px-3 py-2"
                  >
                    <n-tag
                      size="tiny"
                      round
                      :type="getProcessStatusMeta(proc.status, proc).type"
                    >
                      {{ getProcessStatusMeta(proc.status, proc).label }}
                    </n-tag>
                  </td>
                  <td class="px-3 py-2">
                    <button
                      v-if="proc.hasAttach"
                      type="button"
                      class="aura-btn inline-flex cursor-pointer items-center gap-1 rounded-[7px] border border-[var(--tbl-primary-border)] bg-[var(--tbl-primary-bg)] px-2.5 py-0.5 text-[12px] font-medium text-[var(--tbl-primary-text)] hover:border-[var(--tbl-primary-border-hover)] hover:bg-[var(--tbl-primary-bg-hover)]"
                      @click="handleDownloadReportAttach(proc)"
                    >
                      <Download :size="12" />
                      <span class="max-w-[170px] truncate">{{ proc.attachName || '下载' }}</span>
                    </button>
                    <span v-else class="text-[12px] text-[var(--text-muted)]">
                      {{ proc.needAttach === '1' ? '（要求附件，尚未上传）' : '--' }}
                    </span>
                  </td>
                  <td class="px-3 py-2 text-[var(--text-secondary)]">
                    {{ proc.verifyRemark || proc.devRemark || '--' }}
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>
    </div>

    <template #footer>
      <div class="flex items-center justify-end gap-2.5">
        <n-button
          type="primary"
          :loading="reportDownloading"
          :disabled="!reportData.attachCount"
          @click="handleDownloadReportAll"
        >
          <template #icon>
            <Download :size="14" />
          </template>
          打包下载全部附件（{{ reportData.attachCount }}）
        </n-button>
        <n-button @click="emit('update:reportOpen', false)">关闭</n-button>
      </div>
    </template>
  </n-modal>

  <!-- 5. 临时派单 · 选需求弹窗 -->
  <n-modal
    :show="tempDispatchOpen"
    preset="card"
    title="临时派单 · 选择已归档需求"
    style="width: 780px; max-width: 94vw"
    :mask-closable="false"
    @update:show="(v) => emit('update:tempDispatchOpen', v)"
  >
    <div class="space-y-3.5">
      <div class="flex flex-wrap items-center gap-2.5">
        <n-input
          v-model:value="tempKeyword"
          clearable
          placeholder="需求名 / 项目名 / 需求编号"
          class="w-full sm:w-[270px]"
          @keyup.enter="searchTempFiles"
        >
          <template #prefix>
            <Search :size="14" class="text-[var(--text-muted)]" />
          </template>
        </n-input>

        <n-select
          v-if="myGroups.length > 1"
          v-model:value="tempGroup"
          :options="tempGroupOptions"
          placeholder="派到哪个组"
          class="w-[160px]"
        />

        <n-button type="primary" secondary @click="searchTempFiles">
          <template #icon>
            <Search :size="14" />
          </template>
          搜索
        </n-button>
      </div>

      <n-alert type="info" :bordered="false">
        {{
          tempMultiSelect
            ? '系统组支持一次勾选同项目下的多张已归档需求表；进行中的需求或跨项目行将自动禁用。'
            : '当前组别一表一派，仅可单选一张需求表进行派发。'
        }}
      </n-alert>

      <div class="overflow-hidden rounded-[10px] border border-[var(--border-hairline)]">
        <n-data-table
          v-model:checked-row-keys="tempCheckedKeys"
          striped
          :loading="tempLoading"
          :columns="tempColumns"
          :data="tempPager.pagedItems.value"
          :bordered="false"
          :max-height="330"
          :row-key="(r: TempSearchFileItem) => r.fileId"
          @update:checked-row-keys="handleTempCheckChange"
        >
          <template #empty>
            <div class="py-6">
              <n-empty description="没有匹配的已归档需求" />
            </div>
          </template>
        </n-data-table>

        <TablePagination
          compact
          v-model:page="tempPager.page.value"
          v-model:page-size="tempPager.pageSize.value"
          :total="tempPager.total.value"
        />
      </div>

      <div
        v-if="tempSelectedRows.length"
        class="flex items-center gap-2 rounded-[8px] border border-[var(--brand-tint-border)] bg-[var(--brand-tint-bg)] px-3 py-1.5 text-[12.5px] font-medium text-[var(--brand-primary)]"
      >
        <FolderKanban :size="14" />
        <span>已选 {{ tempSelectedRows.length }} 张</span>
        <span v-if="tempSelectedProjectName">· {{ tempSelectedProjectName }}</span>
      </div>
    </div>

    <template #footer>
      <div class="flex items-center justify-end gap-2.5">
        <n-button @click="emit('update:tempDispatchOpen', false)">取消</n-button>
        <n-button type="primary" :disabled="!tempSelectedRows.length" @click="handlePickTempFiles">
          <template #icon>
            <Send :size="14" />
          </template>
          去派发{{ tempSelectedRows.length ? `（${tempSelectedRows.length} 张）` : '' }}
        </n-button>
      </div>
    </template>
  </n-modal>

  <!-- 6. 返工 / 逐工序返工弹窗 -->
  <n-modal
    :show="reworkOpen"
    preset="card"
    :title="reworkProcessLevel ? '逐工序返工' : '临时派单（返工）'"
    style="width: 540px; max-width: 92vw"
    :mask-closable="false"
    @update:show="(v) => emit('update:reworkOpen', v)"
  >
    <n-form v-if="reworkTarget" label-placement="top" class="space-y-1">
      <n-form-item label="任务名称">
        <div
          class="flex w-full items-center justify-between gap-2 rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3 py-2 text-[13px] font-medium text-[var(--text-primary)]"
        >
          <span class="truncate">
            {{ reworkTarget.projectName || reworkTarget.fileName || reworkTarget.taskNo || '--' }}
          </span>
          <n-tag size="small" :bordered="false" type="primary">
            {{ getLineLabel(reworkTarget.lineType) }}
          </n-tag>
        </div>
      </n-form-item>

      <n-form-item label="当前开发人员">
        <div
          class="w-full rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3 py-2 text-[13px] text-[var(--text-secondary)]"
        >
          {{ reworkTarget.devUserNickName || reworkTarget.devUserName || '--' }}
        </div>
      </n-form-item>

      <n-form-item label="返工点" required>
        <div class="w-full space-y-1">
          <n-select
            v-model:value="reworkForm.fromProcessId"
            :loading="reworkLoadingProcs"
            :options="reworkProcessOptions"
            :placeholder="reworkProcessLevel ? '从哪道已完成工序开始重做' : '从哪个过程开始重做'"
          />
          <p
            v-if="reworkProcessLevel && !reworkLoadingProcs && !reworkProcesses.length"
            class="text-[11.5px] text-[var(--status-warning-text)]"
          >
            该任务还没有已完成的工序，无返工点。
          </p>
        </div>
      </n-form-item>

      <n-form-item label="返工后派给" required>
        <n-select
          v-model:value="reworkForm.newDevUserId"
          filterable
          :loading="devUserLoading"
          :options="reworkDevOptions"
          placeholder="选择开发人员"
        />
      </n-form-item>

      <n-form-item label="返工说明">
        <n-input
          v-model:value="reworkForm.remark"
          type="textarea"
          :rows="3"
          maxlength="1000"
          show-count
          placeholder="可选。会记入时间线"
        />
      </n-form-item>
    </n-form>

    <template #footer>
      <div class="flex items-center justify-end gap-2.5">
        <n-button :disabled="reworkSubmitting" @click="emit('update:reworkOpen', false)">
          取消
        </n-button>
        <n-button type="primary" :loading="reworkSubmitting" @click="handleSubmitRework">
          <template #icon>
            <RotateCcw :size="14" />
          </template>
          确定返工
        </n-button>
      </div>
    </template>
  </n-modal>

  <!-- 7. 终止本线弹窗 -->
  <n-modal
    :show="terminateOpen"
    preset="card"
    title="终止本线"
    style="width: 480px; max-width: 92vw"
    :mask-closable="false"
    @update:show="(v) => emit('update:terminateOpen', v)"
  >
    <div v-if="terminateTarget" class="space-y-3.5">
      <n-alert type="warning" :bordered="false">
        <template #icon>
          <AlertTriangle :size="16" />
        </template>
        终止后本组不再继续这条线。尚未派人将撤回本次派发；已派人则把后续未派出工序标为「不适用」并随即结单。
      </n-alert>

      <div
        class="rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3 py-2 text-[13px]"
      >
        <div class="font-medium text-[var(--text-primary)]">
          {{ terminateTarget.fileName || terminateTarget.projectName || '--' }}
        </div>
        <div class="mt-1 flex items-center gap-2 text-[11.5px] text-[var(--text-muted)]">
          <span>组别：{{ getGroupLabel(terminateTarget.groupCode) }}</span>
          <span v-if="terminateTarget.reqCode" class="font-mono">
            · {{ terminateTarget.reqCode }}
          </span>
        </div>
      </div>

      <n-form label-placement="top">
        <n-form-item label="终止原因（可选）">
          <n-input
            v-model:value="terminateRemark"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-count
            placeholder="请说明终止原因（可选）"
          />
        </n-form-item>
      </n-form>
    </div>

    <template #footer>
      <div class="flex items-center justify-end gap-2.5">
        <n-button :disabled="terminateSubmitting" @click="emit('update:terminateOpen', false)">
          取消
        </n-button>
        <n-button type="error" :loading="terminateSubmitting" @click="handleSubmitTerminate">
          确认终止
        </n-button>
      </div>
    </template>
  </n-modal>

  <!-- 8. 任务详情抽屉（当 /aux/taskdetail 路由尚未迁移时提供完整查看视图） -->
  <n-drawer
    :show="detailOpen"
    :width="680"
    style="max-width: 94vw"
    placement="right"
    @update:show="(v) => emit('update:detailOpen', v)"
  >
    <n-drawer-content closable>
      <template #header>
        <div class="flex flex-wrap items-center gap-2 pr-5">
          <GitBranch :size="16" class="text-[var(--brand-primary)]" />
          <span class="text-[15.5px] font-semibold text-[var(--text-primary)]">
            任务详情与工序进度
          </span>
          <span
            v-if="detailData?.task.taskNo"
            class="rounded-[6px] bg-[var(--brand-tint-bg)] px-2 py-0.5 font-mono text-[12px] font-semibold text-[var(--brand-primary)]"
          >
            {{ detailData.task.taskNo }}
          </span>
        </div>
      </template>

      <div v-if="detailLoading" class="space-y-3">
        <n-skeleton text :repeat="6" />
      </div>

      <div v-else-if="!detailData" class="py-12">
        <n-empty description="未找到该任务的详情数据" />
      </div>

      <div v-else class="space-y-5">
        <n-alert v-if="detailEditHint" type="info" :bordered="false">
          独立任务详情页（/aux/taskdetail）将由 Codex 迁移接入完整行内编辑；当前抽屉展示任务主记录、关联需求表及工序流水预览。
        </n-alert>

        <!-- 基本信息 -->
        <section
          class="space-y-3 rounded-[12px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-4"
        >
          <div class="flex flex-wrap items-start justify-between gap-2">
            <div>
              <h4 class="text-[14.5px] font-semibold text-[var(--text-primary)]">
                {{ detailData.task.projectName || detailData.task.fileNames || detailData.task.taskNo }}
              </h4>
              <div class="mt-1 flex flex-wrap items-center gap-2 text-[12px] text-[var(--text-muted)]">
                <span>支线：{{ getTaskLineLabel(detailData.task.lineType) }}</span>
                <span v-if="detailData.task.projectType">· {{ detailData.task.projectType }} 类项目</span>
                <span v-if="detailData.task.category">· {{ getCategoryLabel(detailData.task.category) }}</span>
              </div>
            </div>
            <n-tag
              size="small"
              :bordered="false"
              :type="getTaskStatusMeta(detailData.task.taskStatus).type"
            >
              {{ getTaskStatusMeta(detailData.task.taskStatus).label }}
            </n-tag>
          </div>

          <div class="grid grid-cols-1 gap-2 border-t border-[var(--border-hairline)] pt-3 text-[12.5px] sm:grid-cols-2">
            <div>
              <span class="text-[var(--text-muted)]">施工单号：</span>
              <span class="font-mono text-[var(--text-primary)]">{{ detailData.task.orderNo || '--' }}</span>
            </div>
            <div>
              <span class="text-[var(--text-muted)]">当前开发：</span>
              <span class="font-medium text-[var(--text-primary)]">{{ getLatestDevText(detailData.task) }}</span>
            </div>
            <div>
              <span class="text-[var(--text-muted)]">期望完成：</span>
              <span class="tabular-nums text-[var(--text-primary)]">
                {{ formatDateTime(detailData.task.expectFinishTime) }}
              </span>
            </div>
            <div>
              <span class="text-[var(--text-muted)]">实际完成：</span>
              <span class="tabular-nums text-[var(--text-primary)]">
                {{ formatDateTime(detailData.task.realFinishTime) }}
              </span>
            </div>
          </div>

          <div
            v-if="detailData.task.workerRemark || detailData.task.remark"
            class="rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-bg)] px-3 py-2 text-[12.5px] leading-relaxed text-[var(--text-secondary)]"
          >
            {{ detailData.task.workerRemark || detailData.task.remark }}
          </div>
        </section>

        <!-- 关联需求表 -->
        <section class="space-y-2.5">
          <div class="flex items-center justify-between">
            <h5 class="text-[13.5px] font-semibold text-[var(--text-primary)]">
              关联需求表（{{ detailData.files.length }}）
            </h5>
          </div>
          <div class="space-y-2">
            <div
              v-for="f in detailData.files"
              :key="f.fileId"
              class="flex items-center justify-between gap-3 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3.5 py-2.5"
            >
              <div class="min-w-0 space-y-0.5">
                <div class="truncate text-[13px] font-medium text-[var(--text-primary)]">
                  {{ f.fileName }}
                </div>
                <div class="flex items-center gap-2 text-[11.5px] text-[var(--text-muted)]">
                  <span v-if="f.reqCode" class="font-mono text-[var(--brand-primary)]">{{ f.reqCode }}</span>
                  <span v-if="f.currentPath" class="font-mono">{{ f.currentPath }}</span>
                </div>
              </div>
              <n-button
                size="tiny"
                secondary
                type="primary"
                @click="handleDownloadDetailFile(f.fileId, f.fileName)"
              >
                <template #icon>
                  <Download :size="12" />
                </template>
                下载
              </n-button>
            </div>
          </div>
        </section>

        <!-- 工序进度 -->
        <section class="space-y-2.5">
          <h5 class="text-[13.5px] font-semibold text-[var(--text-primary)]">
            工序清单（{{ detailData.processes.length }}）
          </h5>
          <div v-if="!detailData.processes.length" class="rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] py-6">
            <n-empty description="暂无工序明细" />
          </div>
          <div v-else class="space-y-2">
            <div
              v-for="proc in detailData.processes"
              :key="proc.processId"
              class="space-y-1.5 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-3"
            >
              <div class="flex flex-wrap items-center justify-between gap-2">
                <div class="flex items-center gap-2">
                  <span class="text-[13px] font-semibold text-[var(--text-primary)]">
                    {{ proc.seqNo }}. {{ proc.processName }}
                  </span>
                  <n-tag size="tiny" :bordered="false" :type="getProcessStatusMeta(proc.status, proc).type">
                    {{ getProcessStatusMeta(proc.status, proc).label }}
                  </n-tag>
                </div>
                <span class="text-[12px] text-[var(--text-muted)]">
                  {{ formatDevLabel(proc.devUserName, proc.devUserNickName) }}
                </span>
              </div>
              <p v-if="proc.devRemark || proc.verifyRemark" class="text-[12px] text-[var(--text-secondary)]">
                {{ proc.verifyRemark || proc.devRemark }}
              </p>
              <div class="flex flex-wrap items-center justify-between gap-2 text-[11.5px] text-[var(--text-muted)]">
                <span>完成时间：{{ formatDateTime(proc.devFinishTime) }}</span>
                <n-button
                  v-if="proc.hasAttach"
                  size="tiny"
                  quaternary
                  type="primary"
                  @click="handleDownloadVerifyAttach(proc)"
                >
                  <template #icon>
                    <Download :size="12" />
                  </template>
                  {{ proc.attachName || '下载附件' }}
                </n-button>
              </div>
            </div>
          </div>
        </section>

        <!-- 变更时间轴 -->
        <section v-if="detailData.changeLogs.length" class="space-y-2.5">
          <div class="flex items-center gap-1.5 text-[13.5px] font-semibold text-[var(--text-primary)]">
            <History :size="14" class="text-[var(--brand-primary)]" />
            <span>流转记录</span>
          </div>
          <n-timeline>
            <n-timeline-item
              v-for="log in detailData.changeLogs"
              :key="log.id"
              type="info"
              :title="log.summary"
              :time="`${log.operTime} · ${log.operBy}`"
            />
          </n-timeline>
        </section>
      </div>
    </n-drawer-content>
  </n-drawer>

  <!-- 9. Mock 派发路由预览弹窗（当 /aux/processdispatch 未注册时提示契约参数） -->
  <n-modal
    :show="dispatchPreviewOpen"
    preset="card"
    title="逐工序派发 · 路由契约预览"
    style="width: 520px; max-width: 92vw"
    @update:show="(v) => emit('update:dispatchPreviewOpen', v)"
  >
    <div v-if="dispatchPreviewQuery" class="space-y-3">
      <n-alert type="info" :bordered="false">
        目标路由 <span class="font-mono font-semibold">/aux/processdispatch</span> 尚未在当前 Vue 3 路由中迁移；以下为已完整对齐旧版的参数载荷，待 Codex 接入页面后自动直达：
      </n-alert>

      <div
        class="space-y-1.5 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-3.5 font-mono text-[12px] text-[var(--text-secondary)]"
      >
        <div>groupCode: {{ dispatchPreviewQuery.groupCode }}</div>
        <div v-if="dispatchPreviewQuery.fileName">fileName: {{ dispatchPreviewQuery.fileName }}</div>
        <div v-if="dispatchPreviewQuery.fileId">fileId: {{ dispatchPreviewQuery.fileId }}</div>
        <div v-if="dispatchPreviewQuery.assignId">assignId: {{ dispatchPreviewQuery.assignId }}</div>
        <div v-if="dispatchPreviewQuery.projectId">projectId: {{ dispatchPreviewQuery.projectId }}</div>
        <div v-if="dispatchPreviewQuery.fileIds">fileIds: {{ dispatchPreviewQuery.fileIds }}</div>
        <div v-if="dispatchPreviewQuery.temp">temp: {{ dispatchPreviewQuery.temp }}</div>
      </div>
    </div>

    <template #footer>
      <div class="flex justify-end">
        <n-button type="primary" @click="emit('update:dispatchPreviewOpen', false)">知道了</n-button>
      </div>
    </template>
  </n-modal>
</template>
