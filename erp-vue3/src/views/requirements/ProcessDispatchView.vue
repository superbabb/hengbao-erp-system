<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowLeft,
  Ban,
  Building2,
  CalendarClock,
  CheckCircle2,
  Download,
  FileSpreadsheet,
  GitBranch,
  Info,
  Layers,
  Lock,
  Plus,
  RefreshCw,
  Send,
  Trash2,
  UserCheck,
} from 'lucide-vue-next'
import {
  NAlert,
  NButton,
  NCheckbox,
  NCheckboxGroup,
  NDatePicker,
  NInput,
  NPopover,
  NRadio,
  NRadioGroup,
  NSelect,
  NSkeleton,
  NSpin,
  NTag,
  NTooltip,
  useMessage,
  type SelectOption,
} from 'naive-ui'
import ProcessDispatchDetails from './ProcessDispatchDetails.vue'
import { createProcessDispatchHandlers } from '@/api/processDispatch'
import { useAuthStore } from '@/stores/auth'
import {
  CATEGORY_OPTIONS,
  GROUP_LINES,
  HIDDEN_OPER_TYPES,
  PROJECT_TYPES,
  displayProcessName,
  getGroupLabel,
  hasRealFileId,
  parseDispatchQuery,
  resolveProcessStateMeta,
  type DevUserOption,
  type DispatchLineGroup,
  type DispatchOperLogItem,
  type DispatchOtherFileItem,
  type DispatchProcessStep,
  type DispatchProjectCandidate,
  type LineTypeCode,
  type NaiveTagType,
  type ParsedDispatchQuery,
  type ProcessDispatchContext,
  type ProcessDispatchHandlers,
  type RequirementPrefillSource,
} from './dispatch.types'

const props = withDefaults(
  defineProps<{
    handlers?: ProcessDispatchHandlers
    dispatchContext?: Partial<ProcessDispatchContext>
  }>(),
  {},
)

const route = useRoute()
const router = useRouter()
const message = useMessage()
const authStore = useAuthStore()
const canDispatch = computed(() => authStore.hasPermission('system:file:assign:staff'))

const defaultHandlers = createProcessDispatchHandlers((query) => {
  const tab = query.from === 'rework' || (query.isTempDispatch && !query.assignId)
    ? 'rework'
    : 'pendingAssign'
  void router.push({ path: '/requirements/mytask', query: { tab } })
})

const handlers: ProcessDispatchHandlers = props.handlers ?? defaultHandlers

const dispatchContext = computed<ProcessDispatchContext>(() => ({
  canDownloadReq: props.dispatchContext?.canDownloadReq !== false && authStore.hasPermission('system:file:download'),
  canEndLine: props.dispatchContext?.canEndLine !== false &&
    (canDispatch.value || authStore.hasPermission('system:file:assign:team')),
}))

// ==================== 路由入参与页面主状态 ====================
const state = reactive({
  groupCode: 'system',
  fileId: null as string | null,
  assignId: null as string | null,
  taskId: null as string | null,
  fileName: '',
  reqCode: '',
  isTempDispatch: false,
  noReq: true,
  from: '',
  noFileDispatched: [] as string[],
})

const loading = ref(false)
const submitting = ref(false)
const ending = ref(false)
const downloadingReq = ref(false)
const logsLoading = ref(false)
const terminateOpen = ref(false)

const lines = ref<DispatchLineGroup[]>([])
const activeLine = ref<LineTypeCode | null>(null)
const current = ref<DispatchProcessStep | null>(null)

const devUsers = ref<DevUserOption[]>([])
const logs = ref<DispatchOperLogItem[]>([])
const nextNoPreview = ref('')

// 项目联想检索与自动锁定
const projectDropdownOpen = ref(false)
const projectSearching = ref(false)
const projectCandidates = ref<DispatchProjectCandidate[]>([])
const selectedProject = ref<{
  projectId: string
  projectName: string
  taskCount: number
} | null>(null)
const hasProjectAttrs = ref(false)

// 一起派发清单（待分派候选 / 临时派单同项目已归档候选）
const pendingList = ref<DispatchOtherFileItem[]>([])
const tempProjectFiles = ref<DispatchOtherFileItem[]>([])
const checkedFileIds = ref<string[]>([])
const presetFileIds = ref<string[]>([])

// 开发需求列表预填来源
const reqPrefillSource = ref<RequirementPrefillSource>('none')

const form = reactive({
  devUserId: null as string | null,
  expectFinishTime: null as string | null,
  remark: '',
  projectType: '',
  category: '',
  orderNo: '',
  projectName: '',
  projectId: null as string | null,
  requirementList: [''],
})

let applySeq = 0
let projectSearchTimer: ReturnType<typeof setTimeout> | null = null

onBeforeUnmount(() => {
  if (projectSearchTimer) {
    clearTimeout(projectSearchTimer)
    projectSearchTimer = null
  }
})

// ==================== 计算属性 ====================
const isSystemLine = computed(() => state.groupCode === 'system')

const showRequirementEditor = computed(
  () => isSystemLine.value && (state.isTempDispatch || !state.fileId),
)

const projectFieldsLocked = computed(() => isSystemLine.value && hasProjectAttrs.value)

const otherFiles = computed<DispatchOtherFileItem[]>(() => {
  if (!isSystemLine.value || !state.fileId) return []
  const source = state.isTempDispatch ? tempProjectFiles.value : pendingList.value
  if (!source.length) return []
  const lineCode = lines.value[0]?.lineType || 'system'
  return source.filter((f) => {
    if (f.fileId === state.fileId) return false
    if (f.inProgress === '1') return false
    const dispatchedSet = String(f.dispatchedLines || '')
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean)
    if (dispatchedSet.includes(lineCode)) return false
    return !f.projectId || f.projectId === form.projectId
  })
})

const groupLabel = computed(() => getGroupLabel(state.groupCode))

const lineSummary = computed(() => lines.value.map((l) => l.label).join(' / ') || '--')

const activeLineObj = computed(
  () => lines.value.find((l) => l.lineType === activeLine.value) || null,
)

const activeProcesses = computed(() => activeLineObj.value?.processes || [])

const previousRoundClosed = computed(() =>
  activeProcesses.value.some((p) => p.previousRoundClosed),
)

const switchableLines = computed(() => (lines.value.length > 1 ? lines.value : []))

const showLineProgress = computed(() => state.groupCode === 'industrial')

const doneCount = computed(() => activeProcesses.value.filter((p) => p.finished).length)

const totalCount = computed(() => activeProcesses.value.length)

const progressPct = computed(() =>
  totalCount.value ? Math.round((doneCount.value * 100) / totalCount.value) : 0,
)

const devUserSelectOptions = computed<SelectOption[]>(() =>
  devUsers.value.map((u) => ({
    label: u.nickName && u.nickName !== u.userName ? `${u.nickName}（${u.userName}）` : u.userName,
    value: u.userId,
  })),
)

const linkedFileChips = computed(() => {
  if (!state.fileId) return []
  const chips: Array<{ fileId: string; fileName: string; reqCode?: string | null; isPrimary: boolean }> = [
    {
      fileId: state.fileId,
      fileName: state.fileName || state.fileId,
      reqCode: state.reqCode,
      isPrimary: true,
    },
  ]
  const lookupPool = [...otherFiles.value, ...pendingList.value, ...tempProjectFiles.value]
  for (const id of checkedFileIds.value) {
    if (!id || id === state.fileId) continue
    const match = lookupPool.find((f) => f.fileId === id)
    chips.push({
      fileId: id,
      fileName: match?.fileName || id,
      reqCode: match?.reqCode,
      isPrimary: false,
    })
  }
  return chips
})

const modeBadge = computed<{ label: string; type: NaiveTagType }>(() => {
  if (!state.fileId) {
    return state.taskId
      ? { label: '无需求表 · 补派工序', type: 'warning' }
      : { label: '无需求表建任务', type: 'warning' }
  }
  if (state.groupCode === 'industrial') {
    return { label: '工业化组 · 逐工序派发', type: 'info' }
  }
  if (state.groupCode === 'data') {
    return { label: '数据组 · 自助工序', type: 'default' }
  }
  if (state.isTempDispatch) {
    return { label: '系统组 · 临时派单', type: 'warning' }
  }
  if (checkedFileIds.value.length > 0 || presetFileIds.value.length > 0) {
    return { label: '系统组 · 多需求合并', type: 'primary' }
  }
  return { label: '系统组 · 单需求派发', type: 'primary' }
})

const footHint = computed(() => {
  if (!current.value) {
    if (!state.fileId && state.noFileDispatched.length) {
      return '已派发'
    }
    return '没有可派发的工序'
  }
  return `将派发「${displayProcessName(current.value)}」`
})

const canEndLine = computed(() => {
  if (dispatchContext.value.canEndLine === false) return false
  if (!state.assignId || state.groupCode !== 'industrial') return false
  const ps = activeProcesses.value
  if (!ps.length) return false
  if (ps.some((p) => p.status === '0' || p.status === '1')) return false
  const hasRecord = ps.some((p) => p.dispatched || p.status != null)
  const hasPending = ps.some((p) => !p.dispatched && p.status == null)
  return hasRecord && hasPending
})

const lockText = computed(() => {
  if (loading.value) return '正在读取工序定义…'
  if (!totalCount.value) return '这条线没有工序定义'
  const waiting = activeProcesses.value.find((p) => p.status === '0' || p.dispatched)
  if (waiting) {
    return `「${displayProcessName(waiting)}」已派发，等它完结后下一道才能派`
  }
  return '本组暂无可派发的工序'
})

const currentParsedQuery = computed<ParsedDispatchQuery>(() => ({
  groupCode: state.groupCode,
  fileId: state.fileId,
  assignId: state.assignId,
  taskId: state.taskId,
  fileName: state.fileName,
  reqCode: state.reqCode,
  projectId: form.projectId,
  projectName: form.projectName,
  isTempDispatch: state.isTempDispatch,
  presetFileIds: [...presetFileIds.value],
  noReq: state.noReq,
  from: state.from,
}))

// ==================== 核心初始化与状态同步 ====================
function resetWorkbenchForm() {
  form.devUserId = null
  form.expectFinishTime = null
  form.remark = ''
  checkedFileIds.value = []
}

function lineHasTask(line: DispatchLineGroup | null | undefined): boolean {
  return (line?.processes || []).some((p) => p.dispatched || p.finished || p.status != null)
}

function isLineLocked(line: DispatchLineGroup | null | undefined): boolean {
  if (!line || lineHasTask(line)) return false
  return lines.value.some((x) => x.lineType !== line.lineType && lineHasTask(x))
}

function pickDefault() {
  const list = lines.value
  let target = list.find((l) => l.processes.some((p) => p.dispatched && !p.finished))
  if (!target) {
    target = list.find((l) => lineHasTask(l))
  }
  if (!target) {
    target = list.find((l) => !isLineLocked(l) && l.processes.some((p) => p.dispatchable))
  }
  if (!target) {
    target = list.find((l) => !isLineLocked(l))
  }
  if (!target) {
    target = list[0] || null
  }
  activeLine.value = target ? target.lineType : null
  current.value = activeProcesses.value.find((p) => p.dispatchable) || null
  resetWorkbenchForm()
}

async function loadProcessDefsForLine(line: DispatchLineGroup) {
  try {
    const defs = await handlers.fetchProcessDefs(line.lineType, state.fileId, state.taskId)
    const mapped = defs.map((d) => ({
      ...d,
      lineType: line.lineType,
      lineLabel: line.label,
      notApplicable: d.notApplicable || /^【不适用】/.test(d.devRemark || ''),
      status: d.status == null ? null : (String(d.status) as DispatchProcessStep['status']),
      devUserName: d.devUserName || '',
      devUserNickName: d.devUserNickName || '',
      devFinishTime: d.devFinishTime || '',
      devRemark: d.devRemark || '',
    }))

    // 无需求表且本次新建：本地标记防重复点
    if (!state.fileId && !state.taskId && state.noFileDispatched.length) {
      for (const p of mapped) {
        if (state.noFileDispatched.includes(p.processCode)) {
          p.dispatched = true
          p.dispatchable = false
        }
      }
    }
    line.processes = mapped
  } catch {
    line.processes = []
  }
}

async function loadDevUsers() {
  try {
    const rows = await handlers.fetchDevUsers(state.groupCode)
    devUsers.value = rows.filter((u) => u && u.userId)
  } catch {
    devUsers.value = []
  }
}

async function loadLogs() {
  if (!state.fileId) {
    logs.value = []
    return
  }
  logsLoading.value = true
  try {
    const rows = await handlers.fetchOperLogs(state.fileId)
    logs.value = rows.filter((l) => !HIDDEN_OPER_TYPES.includes(l.operType))
  } catch {
    logs.value = []
  } finally {
    logsLoading.value = false
  }
}

async function loadPendingList() {
  if (!isSystemLine.value) {
    pendingList.value = []
    return
  }
  try {
    pendingList.value = await handlers.fetchPendingFiles(state.groupCode)
  } catch {
    pendingList.value = []
  }
}

async function loadTempProjectFiles() {
  if (!isSystemLine.value || !state.isTempDispatch || !form.projectId) {
    tempProjectFiles.value = []
    return
  }
  try {
    tempProjectFiles.value = await handlers.fetchArchivedProjectFiles(form.projectId, state.fileId)
  } catch {
    tempProjectFiles.value = []
  }
}

async function loadRequirementPrefill() {
  if (!showRequirementEditor.value || !state.fileId) return
  const lineType = lines.value[0]?.lineType || state.groupCode
  try {
    const res = await handlers.fetchRequirementItems(state.fileId, lineType)
    reqPrefillSource.value = res.source || 'none'
    const untouched = form.requirementList.length === 1 && !form.requirementList[0]
    if (res.items.length && untouched) {
      form.requirementList = res.items.map((s) => (s == null ? '' : String(s)))
    }
  } catch {
    reqPrefillSource.value = 'none'
  }
}

async function refreshNextNo() {
  const lineType = activeLine.value || lines.value[0]?.lineType || null
  if (!lineType) {
    nextNoPreview.value = ''
    return
  }
  try {
    nextNoPreview.value = await handlers.fetchNextTaskNo(form.category || null, lineType)
  } catch {
    nextNoPreview.value = ''
  }
}

async function fillProjectAttrs(projectId: string, projectName: string) {
  if (!projectId || !projectName) return
  try {
    const rows = await handlers.searchProjects(projectName)
    if (form.projectId !== projectId) return
    const hit = rows.find((p) => p.projectId === projectId)
    if (!hit) return
    form.projectType = hit.projectType || ''
    form.category = hit.category || ''
    form.orderNo = hit.orderNo || ''
    selectedProject.value = {
      projectId,
      projectName,
      taskCount: hit.taskCount ?? 0,
    }
    hasProjectAttrs.value = Boolean(hit.projectType && hit.category)
    void refreshNextNo()
  } catch {
    // 忽略带出失败，保持手动填写可用
  }
}

async function applyQuery(parsed: ParsedDispatchQuery) {
  const seq = ++applySeq

  // 可选：允许 Codex 通过 loadDispatchContext 补全入参
  let resolved = parsed
  if (handlers.loadDispatchContext) {
    try {
      const extra = await handlers.loadDispatchContext(parsed)
      if (seq !== applySeq) return
      if (extra) {
        resolved = { ...parsed, ...extra }
      }
    } catch {
      // 忽略上下文补全异常，沿用 URL 解析结果
    }
  }

  state.groupCode = resolved.groupCode
  state.fileId = resolved.fileId
  state.assignId = resolved.assignId
  state.taskId = resolved.taskId
  state.fileName = resolved.fileName
  state.reqCode = resolved.reqCode
  state.isTempDispatch = resolved.isTempDispatch
  state.noReq = resolved.noReq
  state.from = resolved.from
  state.noFileDispatched = []

  resetWorkbenchForm()
  checkedFileIds.value = [...resolved.presetFileIds]
  presetFileIds.value = [...resolved.presetFileIds]

  hasProjectAttrs.value = false
  form.projectType = ''
  form.category = ''
  form.orderNo = ''
  selectedProject.value = null
  projectCandidates.value = []
  projectDropdownOpen.value = false
  pendingList.value = []
  tempProjectFiles.value = []
  reqPrefillSource.value = 'none'
  form.requirementList = ['']

  if (resolved.projectId && resolved.projectName) {
    selectedProject.value = {
      projectId: resolved.projectId,
      projectName: resolved.projectName,
      taskCount: 0,
    }
    form.projectName = resolved.projectName
    form.projectId = resolved.projectId
    void fillProjectAttrs(resolved.projectId, resolved.projectName)
  } else {
    form.projectName = ''
    form.projectId = null
  }

  const defs = GROUP_LINES[state.groupCode] || []
  lines.value = defs.map((l) => ({ lineType: l.lineType, label: l.label, processes: [] }))
  activeLine.value = lines.value[0]?.lineType || null
  current.value = null

  loading.value = true
  void loadDevUsers()
  void loadLogs()
  void loadPendingList()
  void loadTempProjectFiles()
  void loadRequirementPrefill()
  void refreshNextNo()

  try {
    await Promise.all(lines.value.map((line) => loadProcessDefsForLine(line)))
    if (seq !== applySeq) return
    pickDefault()
    checkedFileIds.value = [...presetFileIds.value]
  } finally {
    if (seq === applySeq) {
      loading.value = false
    }
  }
}

function syncFromRoute() {
  const parsed = parseDispatchQuery(route.query)
  const noReq = route.query.noReq === '1' || route.query.noReq === 'true'
  if (!canDispatch.value || (!parsed.fileId && !parsed.taskId && !noReq)) {
    if (!canDispatch.value) message.warning('暂无工序派发权限')
    void router.replace({ path: '/requirements/mytask', query: { tab: 'pendingAssign' } })
    return
  }
  void applyQuery(parsed)
}

watch(
  () => route.query,
  () => {
    syncFromRoute()
  },
  { immediate: true },
)

// ==================== 项目名称模糊检索 ====================
async function runProjectSearch(keyword: string) {
  projectSearching.value = true
  try {
    const rows = await handlers.searchProjects(keyword)
    projectCandidates.value = rows
  } catch {
    projectCandidates.value = []
  } finally {
    projectSearching.value = false
  }
}

function openProjectDropdown() {
  projectDropdownOpen.value = true
  void runProjectSearch(form.projectName)
}

function onProjectNameInput(val: string) {
  form.projectName = val
  const sp = selectedProject.value
  if (sp && val !== sp.projectName) {
    selectedProject.value = null
    hasProjectAttrs.value = false
    form.projectId = null
    form.projectType = ''
    form.category = ''
    form.orderNo = ''
    void refreshNextNo()
  }
  projectDropdownOpen.value = true
  if (projectSearchTimer) clearTimeout(projectSearchTimer)
  projectSearchTimer = setTimeout(() => {
    void runProjectSearch(val)
  }, 160)
}

function onProjectPick(item: DispatchProjectCandidate) {
  form.projectName = item.projectName
  form.projectId = item.projectId
  selectedProject.value = {
    projectId: item.projectId,
    projectName: item.projectName,
    taskCount: item.taskCount ?? 0,
  }
  form.projectType = item.projectType || ''
  form.category = item.category || ''
  form.orderNo = item.orderNo || ''
  hasProjectAttrs.value = Boolean(item.projectType && item.category)
  projectDropdownOpen.value = false
  void refreshNextNo()
  void loadTempProjectFiles()
}

// ==================== 支线切换与步骤选择 ====================
function switchLine(line: DispatchLineGroup) {
  if (line.lineType === activeLine.value || isLineLocked(line)) return
  activeLine.value = line.lineType
  current.value = activeProcesses.value.find((p) => p.dispatchable) || null
  resetWorkbenchForm()
  void refreshNextNo()
}

function pickStep(step: DispatchProcessStep) {
  if (!step.dispatchable) return
  current.value = step
  resetWorkbenchForm()
}

// ==================== 开发需求列表编辑 ====================
function addRequirement() {
  form.requirementList.push('')
}

function removeRequirement(idx: number) {
  if (form.requirementList.length <= 1) return
  form.requirementList.splice(idx, 1)
}

// ==================== 提交、结束本线与下载 ====================
function effectiveFileIds(): string[] | null {
  if (!isSystemLine.value || !state.fileId) return null
  const visible = new Set<string>([state.fileId])
  for (const f of otherFiles.value) {
    visible.add(f.fileId)
  }
  const ids = [state.fileId]
  for (const id of checkedFileIds.value) {
    if (id && visible.has(id) && !ids.includes(id)) {
      ids.push(id)
    }
  }
  return ids.length > 1 ? ids : null
}

async function reloadWorkbench() {
  loading.value = true
  try {
    await Promise.all(lines.value.map((line) => loadProcessDefsForLine(line)))
    const prevCode = current.value?.processCode
    const stillOpen = prevCode
      ? activeProcesses.value.find((q) => q.processCode === prevCode && q.dispatchable)
      : null
    current.value = stillOpen || activeProcesses.value.find((q) => q.dispatchable) || null
    resetWorkbenchForm()
    void loadPendingList()
    void loadLogs()
    void refreshNextNo()
  } finally {
    loading.value = false
  }
}

async function submitCurrent() {
  const p = current.value
  if (!canDispatch.value || !p || submitting.value || p.dispatched || !p.dispatchable) return

  if (isSystemLine.value) {
    if (!form.projectType) {
      message.warning('请选择项目类型（A/B/C/D 类）')
      return
    }
    if (!form.category) {
      message.warning('请选择分类（通讯/社保/金融/箱盒贴/其它）')
      return
    }
    if (state.fileId && !form.projectName.trim()) {
      message.warning('请填写项目名称')
      return
    }
  }

  let requirements: string[] | null = null
  if (showRequirementEditor.value) {
    const reqs = form.requirementList.map((s) => s.trim()).filter(Boolean)
    if (!reqs.length) {
      message.warning('请至少填写一条开发需求')
      return
    }
    requirements = reqs
  }

  if (!form.devUserId) {
    message.warning('请选择承接人')
    return
  }

  submitting.value = true
  try {
    const res = await handlers.submitDispatch({
      fileId: state.fileId,
      assignId: state.assignId,
      taskId: state.taskId,
      lineType: p.lineType,
      projectType: isSystemLine.value ? form.projectType || null : null,
      category: isSystemLine.value ? form.category || null : null,
      orderNo: isSystemLine.value ? form.orderNo.trim() || null : null,
      projectName: isSystemLine.value ? form.projectName.trim() || null : null,
      fileIds: effectiveFileIds(),
      requirements,
      remark: form.remark,
      items: [
        {
          processCode: p.processCode,
          devUserId: form.devUserId,
          expectFinishTime: form.expectFinishTime || null,
        },
      ],
    })

    if (!state.fileId && !state.taskId) {
      message.success(res.taskNo ? `已新建任务 ${res.taskNo}` : res.msg || '已新建任务')
    } else {
      message.success(`已派发「${displayProcessName(p)}」`)
    }

    p.dispatched = true
    if (!state.fileId) {
      state.noFileDispatched.push(p.processCode)
    }
    await reloadWorkbench()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '派发失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}

async function handleConfirmTerminate(remark: string | null) {
  const line = activeLineObj.value
  if (!line || !state.assignId || ending.value || !canEndLine.value) return
  ending.value = true
  try {
    const msg = await handlers.terminateLine({
      assignId: state.assignId,
      lineType: line.lineType,
      remark,
    })
    terminateOpen.value = false
    message.success(msg || '已结束本线')
    await reloadWorkbench()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '结束本线失败')
  } finally {
    ending.value = false
  }
}

async function handleDownloadRequirement() {
  if (!dispatchContext.value.canDownloadReq || !hasRealFileId(state.fileId) || downloadingReq.value) return
  downloadingReq.value = true
  try {
    await handlers.downloadRequirementFile(state.fileId!, state.fileName || undefined)
  } catch (err) {
    message.error(err instanceof Error ? err.message : '需求表下载失败')
  } finally {
    downloadingReq.value = false
  }
}

function handleStartAnotherNoFileTask() {
  state.noFileDispatched = []
  void reloadWorkbench()
}

function handleGoBack() {
  handlers.goBack(currentParsedQuery.value)
}

function stepDotClass(step: DispatchProcessStep): string {
  const tone = resolveProcessStateMeta(
    step,
    Boolean(current.value && current.value.processCode === step.processCode),
  ).dotTone
  switch (tone) {
    case 'done':
      return 'bg-[var(--status-success-text)]'
    case 'skip':
      return 'border-2 border-[var(--text-muted)] bg-transparent'
    case 'void':
      return 'bg-[var(--status-danger-text)]'
    case 'active':
      return 'bg-[var(--brand-primary)] ring-4 ring-[var(--brand-tint-bg)]'
    case 'running':
      return 'bg-[var(--status-warning-text)]'
    case 'pending':
      return 'border-2 border-[var(--brand-primary)] bg-[var(--card-bg)]'
    default:
      return 'bg-[var(--text-muted)]/45'
  }
}
</script>

<template>
  <div class="space-y-4 pb-8">
    <!-- ==================== 1. 顶部上下文信息卡 ==================== -->
    <section class="aura-card space-y-4 p-4 sm:p-5">

      <!-- 标题、返回与快捷下载区 -->
      <div class="flex flex-wrap items-center justify-between gap-3 border-b border-[var(--border-hairline)] pb-3.5">
        <div class="flex min-w-0 flex-wrap items-center gap-2.5">
          <n-button size="small" secondary @click="handleGoBack">
            <template #icon>
              <ArrowLeft :size="14" />
            </template>
            返回
          </n-button>

          <h2 class="text-[16px] font-semibold tracking-tight text-[var(--text-primary)]">
            逐工序派发
          </h2>

          <n-tag size="small" round :bordered="false" :type="modeBadge.type">
            {{ modeBadge.label }}
          </n-tag>

          <span
            v-if="state.fileName"
            class="max-w-[420px] truncate text-[13px] text-[var(--text-secondary)]"
            :title="state.fileName"
          >
            {{ state.fileName }}
          </span>
        </div>

        <div class="flex shrink-0 flex-wrap items-center gap-2">
          <n-tooltip v-if="dispatchContext.canDownloadReq !== false" :disabled="hasRealFileId(state.fileId)">
            <template #trigger>
              <n-button
                size="small"
                secondary
                type="primary"
                :loading="downloadingReq"
                :disabled="!hasRealFileId(state.fileId)"
                @click="handleDownloadRequirement"
              >
                <template #icon>
                  <Download :size="14" />
                </template>
                下载需求表
              </n-button>
            </template>
            无需求表模式不关联需求文档
          </n-tooltip>

          <n-button size="small" quaternary :loading="loading" @click="reloadWorkbench">
            <template #icon>
              <RefreshCw :size="14" />
            </template>
            刷新
          </n-button>
        </div>
      </div>

      <!-- 4 栏项目上下文摘要条 -->
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <div class="rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3.5 py-2.5">
          <div class="mb-1 flex items-center gap-1.5 text-[11.5px] text-[var(--text-muted)]">
            <FileSpreadsheet :size="13" />
            <span>需求</span>
          </div>
          <div class="truncate text-[13.5px] font-semibold text-[var(--text-primary)]" :title="state.fileName || '（无需求表）'">
            {{ state.fileName || '（无需求表）' }}
          </div>
        </div>

        <div class="rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3.5 py-2.5">
          <div class="mb-1 flex items-center gap-1.5 text-[11.5px] text-[var(--text-muted)]">
            <Layers :size="13" />
            <span>需求编号</span>
          </div>
          <div class="font-mono text-[13.5px] font-semibold text-[var(--brand-primary)]">
            {{ state.reqCode || '--' }}
          </div>
        </div>

        <div class="rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3.5 py-2.5">
          <div class="mb-1 flex items-center gap-1.5 text-[11.5px] text-[var(--text-muted)]">
            <Building2 :size="13" />
            <span>生产组</span>
          </div>
          <div class="text-[13.5px] font-semibold text-[var(--text-primary)]">
            {{ groupLabel }}
          </div>
        </div>

        <div class="rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3.5 py-2.5">
          <div class="mb-1 flex items-center gap-1.5 text-[11.5px] text-[var(--text-muted)]">
            <GitBranch :size="13" />
            <span>支线</span>
          </div>
          <div class="text-[13.5px] font-semibold text-[var(--text-primary)]">
            {{ lineSummary }}
          </div>
        </div>
      </div>

      <!-- 多需求合并派发关联需求表清单 -->
      <div
        v-if="isSystemLine && state.fileId && linkedFileChips.length > 1"
        class="flex flex-wrap items-center gap-2 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3.5 py-2.5 text-[12px]"
      >
        <span class="font-medium text-[var(--text-secondary)]">
          本次合并派发（{{ linkedFileChips.length }} 张需求表）：
        </span>
        <div
          v-for="chip in linkedFileChips"
          :key="chip.fileId"
          class="inline-flex items-center gap-1.5 rounded-[7px] border border-[var(--border-hairline)] bg-[var(--card-bg)] px-2.5 py-1"
        >
          <n-tag v-if="chip.isPrimary" size="tiny" :bordered="false" type="primary">主表</n-tag>
          <span class="max-w-[260px] truncate font-medium text-[var(--text-primary)]">
            {{ chip.fileName }}
          </span>
          <span v-if="chip.reqCode" class="font-mono text-[11px] text-[var(--text-muted)]">
            {{ chip.reqCode }}
          </span>
        </div>
      </div>

      <!-- 无需求表 / 新一轮提示 -->
      <n-alert v-if="!state.fileId" type="info" :bordered="false">
        <template #icon>
          <Info :size="16" />
        </template>
        {{
          state.taskId
            ? '当前为无需求表补派模式：本次派发将向指定既有任务追加工序。'
            : '当前为无需求表建任务模式：请在下方「派发信息」中填写项目类型、分类、项目名称（可选）及开发需求列表；提交后将直接生成新任务。'
        }}
      </n-alert>

      <n-alert v-if="previousRoundClosed" type="warning" :bordered="false">
        <template #icon>
          <Info :size="16" />
        </template>
        上一轮任务已结单，当前展示新一轮的开工视图；旧轮过程与历史记录原样保留。
      </n-alert>
    </section>

    <!-- ==================== 2. 主体工作台：左步骤条 + 右工作区 ==================== -->
    <div class="grid grid-cols-1 items-start gap-4 lg:grid-cols-[276px_minmax(0,1fr)]">
      <!-- 左侧：工序步骤条 -->
      <aside class="aura-card space-y-4 p-4">
        <!-- 工业化双支线开关（二选一锁定） -->
        <div
          v-if="switchableLines.length"
          class="grid grid-cols-2 gap-1 rounded-[9px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-1"
        >
          <button
            v-for="l in switchableLines"
            :key="l.lineType"
            type="button"
            class="aura-btn inline-flex cursor-pointer items-center justify-center gap-1 rounded-[7px] px-2 py-1.5 text-[12px] font-medium disabled:cursor-not-allowed disabled:opacity-45"
            :class="
              l.lineType === activeLine
                ? 'bg-[var(--card-bg)] font-semibold text-[var(--brand-primary)] shadow-xs'
                : 'text-[var(--text-secondary)] hover:text-[var(--text-primary)]'
            "
            :disabled="isLineLocked(l)"
            :title="isLineLocked(l) ? '另一条支线已派发，工业化线仅可二选一' : l.label"
            @click="switchLine(l)"
          >
            <Lock v-if="isLineLocked(l)" :size="11" />
            <span class="truncate">{{ l.label }}</span>
          </button>
        </div>

        <!-- 工序进度条（仅工业化线展示） -->
        <div v-if="showLineProgress" class="space-y-2">
          <div class="flex items-baseline justify-between">
            <h3 class="text-[13.5px] font-semibold text-[var(--text-primary)]">工序进度</h3>
            <span class="font-mono text-[12px] font-medium text-[var(--text-secondary)] tabular-nums">
              {{ doneCount }} / {{ totalCount }}
            </span>
          </div>
          <div class="h-1.5 overflow-hidden rounded-full bg-[var(--brand-tint-bg)]">
            <div
              class="h-full rounded-full bg-[var(--brand-primary)] transition-[width] duration-300"
              :style="{ width: `${progressPct}%` }"
            />
          </div>
        </div>

        <!-- 步骤清单 -->
        <div v-if="loading" class="space-y-2.5 py-2">
          <n-skeleton text :repeat="4" />
        </div>
        <div v-else class="space-y-1.5">
          <div
            v-if="!switchableLines.length && activeLineObj"
            class="px-1 text-[11.5px] font-medium text-[var(--text-muted)]"
          >
            {{ activeLineObj.label }}
          </div>

          <ol class="space-y-1">
            <li
              v-for="(p, idx) in activeProcesses"
              :key="p.processCode"
              class="flex items-start gap-2.5 rounded-[9px] border px-2.5 py-2 transition-colors"
              :class="[
                current && current.processCode === p.processCode
                  ? 'border-[var(--brand-tint-border)] bg-[var(--brand-tint-bg)]'
                  : 'border-transparent hover:bg-[var(--surface-hover)]/70',
                p.dispatchable ? 'cursor-pointer' : 'cursor-not-allowed opacity-60',
              ]"
              @click="pickStep(p)"
            >
              <span
                class="mt-[5px] h-2.5 w-2.5 shrink-0 rounded-full transition-all"
                :class="stepDotClass(p)"
              />
              <div class="min-w-0 flex-1 space-y-0.5">
                <div class="flex flex-wrap items-center gap-1.5">
                  <span class="text-[13px] font-medium text-[var(--text-primary)]">
                    {{ idx + 1 }}. {{ displayProcessName(p) }}
                  </span>
                  <n-tag
                    v-if="p.needAttach === '1'"
                    size="tiny"
                    :bordered="false"
                    type="warning"
                  >
                    需附件
                  </n-tag>
                </div>
                <div
                  class="text-[11.5px]"
                  :class="
                    p.notApplicable
                      ? 'italic text-[var(--text-muted)]'
                      : 'text-[var(--text-muted)]'
                  "
                >
                  {{ resolveProcessStateMeta(p).label }}
                </div>
              </div>
            </li>
          </ol>
        </div>

        <!-- 操作提示 -->
        <div class="border-t border-[var(--border-hairline)] pt-3 text-[12px] text-[var(--text-secondary)]">
          <div class="mb-1.5 font-semibold text-[var(--text-primary)]">操作提示</div>
          <ul class="list-disc space-y-1 pl-4 leading-relaxed text-[var(--text-muted)]">
            <li>工序必须<strong class="text-[var(--text-secondary)]">按顺序串行</strong>推进</li>
            <li>仅<strong class="text-[var(--text-secondary)]">当前可派</strong>的工序能选人</li>
            <li>前置未完成时按钮锁定</li>
            <li>返工请走「临时派单」</li>
          </ul>
        </div>
      </aside>

      <!-- 右侧：派发信息 + 工作台 + 明细与日志 -->
      <div class="min-w-0 space-y-4">
        <!-- 系统线派发参数卡 -->
        <section v-if="isSystemLine" class="aura-card space-y-4 p-5">
          <div class="flex flex-wrap items-center justify-between gap-2 border-b border-[var(--border-hairline)] pb-3">
            <div class="flex items-center gap-2">
              <Building2 :size="16" class="text-[var(--brand-primary)]" />
              <h3 class="text-[14px] font-semibold text-[var(--text-primary)]">派发信息</h3>
              <n-tag size="tiny" :bordered="false" type="default">编号为预览值</n-tag>
            </div>
            <n-tag v-if="projectFieldsLocked" size="tiny" :bordered="false" type="info">
              已随选中项目自动带出并锁定
            </n-tag>
          </div>

          <div class="grid grid-cols-1 gap-4 md:grid-cols-2">
            <!-- 项目类型 -->
            <div class="space-y-1.5">
              <label class="block text-[12.5px] font-medium text-[var(--text-secondary)]">
                项目类型 <span class="text-[var(--status-danger-text)]">*</span>
              </label>
              <n-radio-group
                v-model:value="form.projectType"
                :disabled="projectFieldsLocked"
                @update:value="refreshNextNo"
              >
                <div class="flex flex-wrap gap-3">
                  <n-radio v-for="d in PROJECT_TYPES" :key="d.value" :value="d.value">
                    {{ d.label }}
                  </n-radio>
                </div>
              </n-radio-group>
            </div>

            <!-- 分类 -->
            <div class="space-y-1.5">
              <label class="block text-[12.5px] font-medium text-[var(--text-secondary)]">
                分类 <span class="text-[var(--status-danger-text)]">*</span>
              </label>
              <n-radio-group
                v-model:value="form.category"
                :disabled="projectFieldsLocked"
                @update:value="refreshNextNo"
              >
                <div class="flex flex-wrap gap-3">
                  <n-radio v-for="d in CATEGORY_OPTIONS" :key="d.value" :value="d.value">
                    {{ d.label }}
                  </n-radio>
                </div>
              </n-radio-group>
            </div>

            <!-- 项目名称（模糊检索 + 旁证区隔） -->
            <div class="space-y-1.5">
              <label class="block text-[12.5px] font-medium text-[var(--text-secondary)]">
                项目名称
                <span v-if="state.fileId" class="text-[var(--status-danger-text)]">*</span>
                <span v-else class="text-[11.5px] font-normal text-[var(--text-muted)]">（可选）</span>
              </label>

              <n-popover
                :show="projectDropdownOpen"
                trigger="manual"
                placement="bottom-start"
                width="trigger"
                :show-arrow="false"
                @clickoutside="projectDropdownOpen = false"
              >
                <template #trigger>
                  <n-input
                    :value="form.projectName"
                    clearable
                    placeholder="输入以检索已有项目（须从下拉选中），未选中则按名称新建"
                    @focus="openProjectDropdown"
                    @update:value="onProjectNameInput"
                  />
                </template>

                <div class="max-h-[240px] overflow-y-auto py-1">
                  <div v-if="projectSearching" class="flex items-center justify-center py-4">
                    <n-spin size="small" />
                  </div>
                  <div
                    v-else-if="!projectCandidates.length"
                    class="px-3 py-3 text-[12px] text-[var(--text-muted)]"
                  >
                    未匹配到同名项目，直接提交将按此名称新建项目
                  </div>
                  <button
                    v-for="item in projectCandidates"
                    :key="item.projectId"
                    type="button"
                    class="flex w-full cursor-pointer items-center justify-between gap-3 rounded-[7px] px-3 py-2 text-left transition-colors hover:bg-[var(--surface-hover)]"
                    :class="
                      selectedProject?.projectId === item.projectId
                        ? 'bg-[var(--brand-tint-bg)]'
                        : ''
                    "
                    @click="onProjectPick(item)"
                  >
                    <span class="min-w-0 truncate text-[13px] font-medium text-[var(--text-primary)]">
                      {{ item.projectName }}
                    </span>
                    <span class="shrink-0 text-[11.5px] text-[var(--text-muted)] tabular-nums">
                      已挂 {{ item.fileCount }} 张 · {{ item.taskCount || 0 }} 个任务
                    </span>
                  </button>
                </div>
              </n-popover>

              <p
                v-if="selectedProject && selectedProject.taskCount >= 0"
                class="text-[12px] text-[var(--status-warning-text)]"
              >
                项目「{{ selectedProject.projectName }}」已有 {{ selectedProject.taskCount }} 个任务，本次将新建第
                {{ selectedProject.taskCount + 1 }} 个
              </p>
              <p v-else-if="!state.fileId" class="text-[11.5px] text-[var(--text-muted)]">
                无需求表模式下项目名可选；填写则归入该项目，留空将直接建单
              </p>
            </div>

            <!-- 施工单号 -->
            <div class="space-y-1.5">
              <label class="block text-[12.5px] font-medium text-[var(--text-secondary)]">
                施工单号
              </label>
              <n-input
                v-model:value="form.orderNo"
                :disabled="projectFieldsLocked"
                maxlength="64"
                placeholder="可选"
              />
            </div>

            <!-- 同时派发的其他需求表 -->
            <div v-if="otherFiles.length" class="space-y-2 md:col-span-2">
              <label class="block text-[12.5px] font-medium text-[var(--text-secondary)]">
                同时派发的其他需求表（将归入同一项目）
              </label>
              <n-checkbox-group v-model:value="checkedFileIds">
                <div class="grid grid-cols-1 gap-2 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-3 md:grid-cols-2">
                  <n-checkbox v-for="f in otherFiles" :key="f.fileId" :value="f.fileId">
                    <div class="flex flex-wrap items-center gap-1.5 text-[12.5px]">
                      <span class="font-medium text-[var(--text-primary)]">{{ f.fileName }}</span>
                      <span v-if="f.reqCode" class="font-mono text-[11.5px] text-[var(--text-muted)]">
                        {{ f.reqCode }}
                      </span>
                    </div>
                  </n-checkbox>
                </div>
              </n-checkbox-group>
            </div>

            <!-- 开发需求列表编辑器（无需求表建任务 / 临时派单） -->
            <div v-if="showRequirementEditor" class="space-y-2 md:col-span-2">
              <label class="block text-[12.5px] font-medium text-[var(--text-secondary)]">
                开发需求列表 <span class="text-[var(--status-danger-text)]">*</span>
              </label>

              <n-alert v-if="reqPrefillSource === 'project'" type="warning" :bordered="false">
                本表未录入需求，以下沿用同项目其他表的内容
              </n-alert>

              <div class="space-y-2 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-3">
                <div
                  v-for="(_, idx) in form.requirementList"
                  :key="idx"
                  class="flex items-start gap-2"
                >
                  <span
                    class="mt-1.5 inline-flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-[var(--brand-tint-bg)] font-mono text-[11px] font-semibold text-[var(--brand-primary)]"
                  >
                    {{ idx + 1 }}
                  </span>
                  <n-input
                    v-model:value="form.requirementList[idx]"
                    type="textarea"
                    :autosize="{ minRows: 1, maxRows: 4 }"
                    placeholder="请输入需求描述"
                    class="flex-1"
                  />
                  <n-button
                    size="small"
                    quaternary
                    type="error"
                    class="no-lift mt-0.5"
                    :disabled="form.requirementList.length <= 1"
                    aria-label="删除需求条目"
                    @click="removeRequirement(idx)"
                  >
                    <template #icon>
                      <Trash2 :size="14" />
                    </template>
                  </n-button>
                </div>

                <n-button size="small" secondary type="primary" @click="addRequirement">
                  <template #icon>
                    <Plus :size="14" />
                  </template>
                  增加一条
                </n-button>
              </div>
            </div>

            <!-- 任务编号预览 -->
            <div class="space-y-1.5 md:col-span-2">
              <label class="block text-[12.5px] font-medium text-[var(--text-secondary)]">
                任务编号
              </label>
              <div class="flex flex-wrap items-center gap-2.5">
                <span
                  class="inline-flex items-center rounded-[8px] border border-[var(--brand-tint-border)] bg-[var(--brand-tint-bg)] px-3 py-1 font-mono text-[13px] font-semibold text-[var(--brand-primary)]"
                >
                  {{ nextNoPreview || '--' }}
                </span>
                <span class="text-[12px] text-[var(--text-muted)]">
                  纯预演不占号，实际编号于提交派发时生成
                </span>
              </div>
            </div>
          </div>
        </section>

        <!-- 当前工序工作台卡 -->
        <section class="aura-card space-y-4 p-5">
          <div class="flex flex-wrap items-center justify-between gap-2 border-b border-[var(--border-hairline)] pb-3">
            <div class="flex flex-wrap items-center gap-2">
              <UserCheck :size="16" class="text-[var(--brand-primary)]" />
              <h3 class="text-[14px] font-semibold text-[var(--text-primary)]">当前工序工作台</h3>
              <n-tag v-if="current" size="small" :bordered="false" type="primary">
                {{ current.lineLabel }} · {{ displayProcessName(current) }}
              </n-tag>
              <n-tag v-else size="small" :bordered="false" type="default">—</n-tag>
            </div>

            <div
              v-if="!isSystemLine && nextNoPreview"
              class="flex items-center gap-1.5 text-[12px] text-[var(--text-muted)]"
            >
              <span>预演编号</span>
              <span
                class="rounded-[6px] bg-[var(--brand-tint-bg)] px-2 py-0.5 font-mono font-semibold text-[var(--brand-primary)]"
              >
                {{ nextNoPreview }}
              </span>
            </div>
          </div>

          <!-- 锁定提示 -->
          <div v-if="!current" class="space-y-3">
            <n-alert type="warning" :bordered="false">
              <template #icon>
                <Ban :size="16" />
              </template>
              {{ lockText }}
            </n-alert>

            <div
              v-if="!state.fileId && !state.taskId && state.noFileDispatched.length"
              class="flex items-center justify-end"
            >
              <n-button size="small" secondary type="primary" @click="handleStartAnotherNoFileTask">
                <template #icon>
                  <Plus :size="14" />
                </template>
                继续新建下一条无表任务
              </n-button>
            </div>
          </div>

          <!-- 派发表单 -->
          <div v-else class="grid grid-cols-1 gap-4 md:grid-cols-2">
            <div class="space-y-1.5">
              <label class="block text-[12.5px] font-medium text-[var(--text-secondary)]">
                承接人 <span class="text-[var(--status-danger-text)]">*</span>
              </label>
              <n-select
                v-model:value="form.devUserId"
                filterable
                clearable
                :options="devUserSelectOptions"
                placeholder="输入姓名或工号选择承接人"
              />
            </div>

            <div class="space-y-1.5">
              <label class="flex items-center gap-1.5 text-[12.5px] font-medium text-[var(--text-secondary)]">
                <CalendarClock :size="13" class="text-[var(--text-muted)]" />
                <span>期望完成时间</span>
              </label>
              <n-date-picker
                v-model:formatted-value="form.expectFinishTime"
                type="datetime"
                value-format="yyyy-MM-dd HH:mm:ss"
                clearable
                placeholder="可选"
                class="w-full"
              />
            </div>

            <div class="space-y-1.5 md:col-span-2">
              <label class="block text-[12.5px] font-medium text-[var(--text-secondary)]">
                备注
              </label>
              <n-input
                v-model:value="form.remark"
                type="textarea"
                :rows="3"
                maxlength="1000"
                show-count
                placeholder="可选。"
              />
            </div>
          </div>

          <!-- 底部操作栏 -->
          <div
            class="flex flex-wrap items-center justify-between gap-3 border-t border-[var(--border-hairline)] pt-3.5"
          >
            <div class="flex items-center gap-1.5 text-[12.5px] text-[var(--text-muted)]">
              <CheckCircle2 v-if="current" :size="14" class="text-[var(--brand-primary)]" />
              <span>{{ footHint }}</span>
            </div>

            <div class="flex flex-wrap items-center gap-2.5">
              <n-button size="small" @click="handleGoBack">返回</n-button>
              <n-button
                v-if="canEndLine"
                size="small"
                secondary
                type="error"
                :loading="ending"
                @click="terminateOpen = true"
              >
                结束本线
              </n-button>
              <n-button
                v-if="current"
                size="small"
                type="primary"
                :loading="submitting"
                :disabled="!canDispatch || current.dispatched || !current.dispatchable"
                @click="submitCurrent"
              >
                <template #icon>
                  <Send :size="13" />
                </template>
                派发本工序
              </n-button>
            </div>
          </div>
        </section>

        <!-- 工序明细表 + 操作日志 + 结束本线弹窗 -->
        <ProcessDispatchDetails
          v-model:terminate-open="terminateOpen"
          :loading="loading"
          :active-processes="activeProcesses"
          :logs="logs"
          :logs-loading="logsLoading"
          :ending="ending"
          :active-line-label="activeLineObj?.label || ''"
          @confirm-terminate="handleConfirmTerminate"
        />
      </div>
    </div>
  </div>
</template>
