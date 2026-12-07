<script setup lang="ts">
import { computed, h, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  ArrowLeft,
  ChevronRight,
  Download,
  Eye,
  File,
  FileArchive,
  FileSpreadsheet,
  FileText,
  Folder,
  FolderKanban,
  FolderOpen,
  FolderPlus,
  FolderUp,
  History,
  MoreHorizontal,
  RefreshCw,
  RotateCcw,
  Search,
  Tag,
  Trash2,
  Upload,
  X,
} from 'lucide-vue-next'
import {
  NButton,
  NDataTable,
  NDropdown,
  NEmpty,
  NInput,
  NPopconfirm,
  NSwitch,
  NTag,
  NTooltip,
  useDialog,
  useMessage,
  type DataTableColumns,
  type DataTableRowKey,
  type DropdownOption,
} from 'naive-ui'
import ManageDrawers from './ManageDrawers.vue'
import ManageModals, { type InvalidModalTarget, type TagModalTarget } from './ManageModals.vue'
import TablePagination from '@/components/TablePagination.vue'
import { createIndexColumn, usePagination } from '@/composables/usePagination'
import { createManageHandlers } from '@/api/requirements'
import {
  AUDIT_STATUS_META,
  buildMergedTimeline,
  formatFileSize,
  getRowDisplayName,
  getRowDisplayTime,
  getRowDisplayUploader,
  isArchivedLocked,
  normalizeDirPath,
  resolveTagLabels,
  type AuditUserOption,
  type BreadcrumbItem,
  type BusinessTagOption,
  type DirTreeNode,
  type ManagePermissions,
  type MergedTimelineEntry,
  type RequirementFileRow,
  type RequirementVersionItem,
} from './manage.types'
import { useAuthStore } from '@/stores/auth'

const message = useMessage()
const dialog = useDialog()
const authStore = useAuthStore()
const router = useRouter()
const replacePath = '/aux/replacereq'
const can = (permission: string) => authStore.hasPermission(`system:file:${permission}`)
const isAdmin = computed(() => authStore.roles.includes('admin'))
const canRequestAudit = computed(() => can('audit:list') && can('audit:add'))
const permissions = computed<ManagePermissions>(() => ({
  canUpload: can('upload'),
  canNewFolder: can('new_folder'),
  canDownload: can('download'),
  canBatchDownload: can('batchDownload'),
  canRemove: can('remove'),
  canMove: can('move'),
  canTag: can('tag'),
  canInvalid: can('invalid'),
  canVersionList: can('version:list'),
  canUploadVersion: can('version'),
  canReplace: can('check:audit') && can('list') && router.resolve(replacePath).matched.some((route) => route.path === replacePath),
  canToggleInvalid: isAdmin.value,
  isAdmin: isAdmin.value,
}))
const drawerPermissions = computed(() => ({
  ...permissions.value,
  canDownload: can('version:download'),
  canRemove: can('version:remove'),
  canInvalid: can('version:invalid') && canRequestAudit.value,
  canRestoreVersion: can('version:restore'),
}))
const handlers = createManageHandlers(() => {
  if (permissions.value.canReplace) void router.push(replacePath)
})

// ==================== 目录导航与查询状态 ====================
const loading = ref(false)
const rows = ref<RequirementFileRow[]>([])
const currentPath = ref('/')
const currentDirId = ref('')
const currentFolderProject = ref('')
const currentFolderTags = ref<string[]>([])
const breadcrumbs = ref<BreadcrumbItem[]>([])

const searchInput = ref('')
const activeKeyword = ref('')
const showInvalid = ref(true) // 仅当 permissions.canToggleInvalid 为 true 时生效
const managePager = usePagination(rows)

// 字典与辅助缓存
const businessTags = ref<BusinessTagOption[]>([])
const dirTree = ref<DirTreeNode[]>([])
const auditUsers = ref<AuditUserOption[]>([])

// 多选与批量状态
const checkedRowKeys = ref<DataTableRowKey[]>([])
const selectedRows = computed(() => {
  const keySet = new Set(checkedRowKeys.value.map(String))
  return rows.value.filter((r) => keySet.has(r.fileId))
})
const hasSelectedFolder = computed(() => selectedRows.value.some((r) => r.isFolder === '1'))
const canBatchDeleteSelection = computed(
  () =>
    permissions.value.canRemove &&
    selectedRows.value.length > 0 &&
    !hasSelectedFolder.value &&
    selectedRows.value.every((r) => !isArchivedLocked(r, permissions.value.isAdmin)),
)
const canBatchDownloadSelection = computed(
  () =>
    permissions.value.canBatchDownload &&
    selectedRows.value.length > 0 &&
    !hasSelectedFolder.value,
)

const batchDeleteDisabledHint = computed(() => {
  if (!permissions.value.canRemove) return '暂无删除权限'
  if (selectedRows.value.length === 0) return '请先勾选要删除的文件'
  if (hasSelectedFolder.value) return '目录请使用行内单独删除'
  if (selectedRows.value.some((r) => isArchivedLocked(r, permissions.value.isAdmin))) {
    return '所选文件包含已归档受保护项，请走作废申请流程'
  }
  return ''
})

const batchDownloadDisabledHint = computed(() => {
  if (!permissions.value.canBatchDownload) return '暂无批量下载权限'
  if (selectedRows.value.length === 0) return '请先勾选需要下载的文件'
  if (hasSelectedFolder.value) return '批量下载仅支持文件，目录请使用行内下载'
  return ''
})

// ==================== 抽屉与弹窗状态 ====================
const versionDrawerOpen = ref(false)
const versionTargetFile = ref<RequirementFileRow | null>(null)
const versionList = ref<RequirementVersionItem[]>([])
const versionLoading = ref(false)

const timelineDrawerOpen = ref(false)
const timelineTargetFile = ref<RequirementFileRow | null>(null)
const timelineEntries = ref<MergedTimelineEntry[]>([])
const timelineLoading = ref(false)

const createFolderOpen = ref(false)
const uploadOpen = ref(false)
const uploadInitialMode = ref<'files' | 'folder'>('files')
const tagModalOpen = ref(false)
const tagTarget = ref<TagModalTarget | null>(null)
const moveModalOpen = ref(false)
const moveTarget = ref<RequirementFileRow | null>(null)
const invalidModalOpen = ref(false)
const invalidTarget = ref<InvalidModalTarget | null>(null)

const currentUsername = computed(() => authStore.user?.userName || '')

// ==================== 数据加载 ====================
async function loadList() {
  loading.value = true
  try {
    const hideInvalidParam =
      permissions.value.canToggleInvalid && showInvalid.value ? undefined : '1'
    const res = await handlers.fetchList({
      parentPath: currentPath.value,
      parentId: currentDirId.value || undefined,
      keyword: activeKeyword.value || undefined,
      hideInvalid: hideInvalidParam,
    })
    rows.value = res.rows
    checkedRowKeys.value = []

    if (currentPath.value === '/') {
      currentDirId.value = ''
      currentFolderProject.value = ''
      currentFolderTags.value = []
    } else if (res.currentFolder) {
      currentDirId.value = res.currentFolder.fileId
      currentFolderProject.value = res.currentFolder.projectName
      currentFolderTags.value = [...res.currentFolder.tags]
    }
  } catch (err) {
    rows.value = []
    message.error(err instanceof Error ? err.message : '加载需求台账失败')
  } finally {
    loading.value = false
  }
}

async function initDictionaries() {
  try {
    businessTags.value = await handlers.fetchBusinessTags()
  } catch {
    businessTags.value = []
  }
}

async function ensureDirTreeLoaded() {
  try {
    dirTree.value = await handlers.fetchDirTree()
  } catch {
    dirTree.value = []
  }
}

async function ensureAuditUsersLoaded() {
  if (auditUsers.value.length > 0) return
  try {
    auditUsers.value = await handlers.fetchAuditUsers()
  } catch {
    auditUsers.value = []
  }
}

onMounted(() => {
  void initDictionaries()
  void loadList()
})

// ==================== 目录与搜索交互 ====================
function enterDirectory(folder: RequirementFileRow) {
  if (folder.isFolder !== '1') return
  const nextPath = normalizeDirPath(folder.currentPath)
  breadcrumbs.value = [
    ...breadcrumbs.value,
    {
      fileId: folder.fileId,
      name: folder.fileName,
      path: nextPath,
      projectName: folder.projectName,
      tags: [...(folder.tags || [])],
    },
  ]
  currentPath.value = nextPath
  currentDirId.value = folder.fileId
  currentFolderProject.value = folder.projectName
  currentFolderTags.value = [...(folder.tags || [])]
  managePager.resetPage()
  void loadList()
}

function goToRoot() {
  currentPath.value = '/'
  currentDirId.value = ''
  currentFolderProject.value = ''
  currentFolderTags.value = []
  breadcrumbs.value = []
  managePager.resetPage()
  void loadList()
}

function goBackOneLevel() {
  if (currentPath.value === '/') return
  if (breadcrumbs.value.length <= 1) {
    goToRoot()
    return
  }
  const nextTrail = breadcrumbs.value.slice(0, -1)
  const target = nextTrail[nextTrail.length - 1]!
  breadcrumbs.value = nextTrail
  currentPath.value = target.path
  currentDirId.value = target.fileId
  currentFolderProject.value = target.projectName
  currentFolderTags.value = [...target.tags]
  managePager.resetPage()
  void loadList()
}

function jumpToBreadcrumb(idx: number) {
  const target = breadcrumbs.value[idx]
  if (!target || target.path === currentPath.value) return
  breadcrumbs.value = breadcrumbs.value.slice(0, idx + 1)
  currentPath.value = target.path
  currentDirId.value = target.fileId
  currentFolderProject.value = target.projectName
  currentFolderTags.value = [...target.tags]
  managePager.resetPage()
  void loadList()
}

function handleSearch() {
  activeKeyword.value = searchInput.value.trim()
  managePager.resetPage()
  void loadList()
}

function exitSearch() {
  searchInput.value = ''
  activeKeyword.value = ''
  managePager.resetPage()
  void loadList()
}

function handleResetAll() {
  searchInput.value = ''
  activeKeyword.value = ''
  goToRoot()
}

function handleToggleInvalid() {
  managePager.resetPage()
  void loadList()
}

// ==================== 顶部按钮动作 ====================
function openUpload(mode: 'files' | 'folder') {
  uploadInitialMode.value = mode
  uploadOpen.value = true
}

async function handleBatchDownload() {
  if (!canBatchDownloadSelection.value) return
  try {
    await handlers.batchDownload(selectedRows.value)
  } catch (err) {
    message.error(err instanceof Error ? err.message : '批量下载失败')
  }
}

function handleBatchDelete() {
  if (!canBatchDeleteSelection.value) return
  const targets = [...selectedRows.value]
  dialog.warning({
    title: '确认批量删除',
    content: `确定永久删除已选中的 ${targets.length} 个文件（含其所有版本）？此操作不可恢复。`,
    positiveText: '确认删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        const res = await handlers.batchDelete(targets)
        message.success(res.message)
        await loadList()
      } catch (err) {
        message.error(err instanceof Error ? err.message : '批量删除失败')
        await loadList()
      }
    },
  })
}

// ==================== 行内与抽屉动作 ====================
async function openVersionsDrawer(row: RequirementFileRow) {
  if (row.deleteFlag === '1') return
  versionTargetFile.value = row
  versionDrawerOpen.value = true
  await loadVersionList(row.fileId)
}

async function loadVersionList(fileId: string) {
  versionLoading.value = true
  try {
    versionList.value = await handlers.fetchVersions(fileId)
  } catch (err) {
    versionList.value = []
    message.error(err instanceof Error ? err.message : '获取版本列表失败')
  } finally {
    versionLoading.value = false
  }
}

async function openTimelineDrawer(row: RequirementFileRow) {
  timelineTargetFile.value = row
  timelineDrawerOpen.value = true
  timelineLoading.value = true
  try {
    const raw = await handlers.fetchTimeline(row.fileId)
    timelineEntries.value = buildMergedTimeline(raw)
  } catch (err) {
    timelineEntries.value = []
    message.error(err instanceof Error ? err.message : '获取操作记录失败')
  } finally {
    timelineLoading.value = false
  }
}

function openTagModalForRow(row: RequirementFileRow) {
  tagTarget.value = {
    targetType: row.isFolder === '1' ? 'folder' : 'file',
    fileId: row.fileId,
    targetName: getRowDisplayName(row),
    tags: [...(row.tags || [])],
  }
  tagModalOpen.value = true
}

function openTagModalForVersion(ver: RequirementVersionItem) {
  tagTarget.value = {
    targetType: 'version',
    fileId: ver.fileId,
    versionId: ver.versionId,
    targetName: `${ver.originalName || ver.fileName} (v${ver.versionNumber})`,
    tags: [...(ver.tags || [])],
  }
  tagModalOpen.value = true
}

async function openMoveModalForRow(row: RequirementFileRow) {
  moveTarget.value = row
  moveModalOpen.value = true
  await ensureDirTreeLoaded()
}

async function openInvalidModalForRow(row: RequirementFileRow) {
  if (row.hasPendingAudit === '1') {
    message.warning('该文件已有待审核的作废申请，请等待审批完成')
    return
  }
  await ensureAuditUsersLoaded()
  invalidTarget.value = {
    targetType: 'file',
    fileId: row.fileId,
    fileName: getRowDisplayName(row),
    projectName: row.projectName || '--',
    versionNumber: '所有版本',
  }
  invalidModalOpen.value = true
}

async function openInvalidModalForVersion(ver: RequirementVersionItem) {
  if (ver.hasPendingAudit === '1') {
    message.warning('该版本已有待审核的作废申请')
    return
  }
  await ensureAuditUsersLoaded()
  invalidTarget.value = {
    targetType: 'version',
    fileId: ver.fileId,
    versionId: ver.versionId,
    fileName: versionTargetFile.value ? getRowDisplayName(versionTargetFile.value) : ver.fileName,
    projectName: versionTargetFile.value?.projectName || '--',
    versionNumber: `v${ver.versionNumber}`,
  }
  invalidModalOpen.value = true
}

async function handleRestoreFile(row: RequirementFileRow) {
  try {
    await handlers.restoreFile(row)
    message.success('已取消作废')
    await loadList()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '取消作废失败')
  }
}

async function handleRestoreVersion(ver: RequirementVersionItem) {
  try {
    await handlers.restoreVersion(ver)
    message.success(`版本 v${ver.versionNumber} 已恢复`)
    await handleMutated('both')
  } catch (err) {
    message.error(err instanceof Error ? err.message : '取消作废失败')
  }
}

async function handleDeleteFile(row: RequirementFileRow) {
  try {
    await handlers.deleteFile(row)
    message.success('文件已删除')
    await loadList()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '删除文件失败')
  }
}

async function handleDeleteFolder(row: RequirementFileRow) {
  try {
    await handlers.deleteFolder(row)
    message.success('目录及其子内容已删除')
    await loadList()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '删除目录失败')
  }
}

async function handleDeleteVersion(ver: RequirementVersionItem) {
  try {
    const res = await handlers.deleteVersion(ver)
    message.success('版本已删除')
    if (res.fileDeleted) {
      versionDrawerOpen.value = false
      versionTargetFile.value = null
      message.info('该文件已无任何版本，主记录已同步删除')
      await loadList()
    } else {
      await handleMutated('both')
    }
  } catch (err) {
    message.error(err instanceof Error ? err.message : '删除版本失败')
  }
}

async function handleDownloadFile(row: RequirementFileRow) {
  try {
    await handlers.downloadFile(row)
  } catch (err) {
    message.error(err instanceof Error ? err.message : '下载失败')
  }
}

async function handleDownloadVersion(ver: RequirementVersionItem) {
  if (!versionTargetFile.value) return
  try {
    await handlers.downloadVersion(ver, versionTargetFile.value)
  } catch (err) {
    message.error(err instanceof Error ? err.message : '下载版本失败')
  }
}

function syncOpenDrawerFileRef() {
  if (versionTargetFile.value) {
    const fresh = rows.value.find((r) => r.fileId === versionTargetFile.value?.fileId)
    if (fresh) versionTargetFile.value = fresh
  }
  if (timelineTargetFile.value) {
    const fresh = rows.value.find((r) => r.fileId === timelineTargetFile.value?.fileId)
    if (fresh) timelineTargetFile.value = fresh
  }
}

async function handleMutated(scope: 'list' | 'versions' | 'both') {
  if (scope === 'list' || scope === 'both') {
    await loadList()
    syncOpenDrawerFileRef()
  }
  if ((scope === 'versions' || scope === 'both') && versionTargetFile.value) {
    await loadVersionList(versionTargetFile.value.fileId)
  }
}

// ==================== 表格渲染辅助 ====================
function getFileVisualMeta(row: RequirementFileRow) {
  if (row.isFolder === '1') {
    return {
      icon: Folder,
      boxClass: 'bg-[var(--status-warning-bg)] text-[var(--status-warning-text)]',
    }
  }
  const ext = (row.fileType || '').toLowerCase()
  if (ext === 'pdf') {
    return { icon: FileText, boxClass: 'bg-[var(--status-danger-bg)] text-[var(--status-danger-text)]' }
  }
  if (ext === 'doc' || ext === 'docx') {
    return { icon: FileText, boxClass: 'bg-[var(--status-info-bg)] text-[var(--status-info-text)]' }
  }
  if (ext === 'xls' || ext === 'xlsx') {
    return { icon: FileSpreadsheet, boxClass: 'bg-[var(--status-success-bg)] text-[var(--status-success-text)]' }
  }
  if (ext === 'zip' || ext === 'rar' || ext === '7z') {
    return { icon: FileArchive, boxClass: 'bg-[var(--status-warning-bg)] text-[var(--status-warning-text)]' }
  }
  return {
    icon: File,
    boxClass: 'bg-[var(--brand-tint-bg)] text-[var(--brand-primary)]',
  }
}

function buildFileMoreOptions(row: RequirementFileRow): DropdownOption[] {
  const archivedLock = isArchivedLocked(row, permissions.value.isAdmin)
  const isInvalid = row.deleteFlag === '1'
  const opts: DropdownOption[] = []

  if (permissions.value.canTag) {
    opts.push({
      label: '编辑标签',
      key: 'tag',
      disabled: isInvalid,
    })
  }
  if (permissions.value.canMove) {
    opts.push({
      label: '移动路径',
      key: 'move',
      disabled: isInvalid,
    })
  }
  if (permissions.value.canInvalid && (isInvalid || canRequestAudit.value)) {
    if (!isInvalid) {
      opts.push({
        label: row.hasPendingAudit === '1' ? '作废申请中' : '作废申请',
        key: 'invalid',
        disabled: row.hasPendingAudit === '1',
      })
    } else {
      opts.push({
        label: '取消作废',
        key: 'restore',
      })
    }
  }
  if (permissions.value.canRemove) {
    opts.push({ type: 'divider', key: 'div-del' })
    opts.push({
      label: archivedLock ? '删除（已归档锁定）' : '删除文件',
      key: 'delete',
      disabled: archivedLock,
    })
  }

  return opts
}

function handleFileMoreSelect(key: string, row: RequirementFileRow) {
  if (key === 'tag') {
    openTagModalForRow(row)
  } else if (key === 'move') {
    void openMoveModalForRow(row)
  } else if (key === 'invalid') {
    void openInvalidModalForRow(row)
  } else if (key === 'restore') {
    dialog.info({
      title: '确认取消作废',
      content: `确定恢复「${getRowDisplayName(row)}」为有效状态吗？`,
      positiveText: '确认恢复',
      negativeText: '取消',
      onPositiveClick: () => handleRestoreFile(row),
    })
  } else if (key === 'delete') {
    dialog.warning({
      title: '确认删除文件',
      content: `确定永久删除「${getRowDisplayName(row)}」及其所有版本？此操作不可恢复。`,
      positiveText: '确定删除',
      negativeText: '取消',
      onPositiveClick: () => handleDeleteFile(row),
    })
  }
}

const columns = computed<DataTableColumns<RequirementFileRow>>(() => [
  {
    type: 'selection',
    width: 44,
  },
  createIndexColumn<RequirementFileRow>(managePager.rowIndexOffset),
  {
    title: '名称与规范编号',
    key: 'fileName',
    minWidth: 330,
    render: (row) => {
      const visual = getFileVisualMeta(row)
      const displayName = getRowDisplayName(row)
      const showOrigHint =
        row.isFolder !== '1' &&
        row.currentVersionOriginalName &&
        row.currentVersionOriginalName !== row.fileName

      return h('div', { class: 'flex items-start gap-3 py-0.5' }, [
        h(
          'div',
          {
            class: `mt-0.5 flex h-9 w-9 shrink-0 items-center justify-center rounded-[9px] ${visual.boxClass}`,
          },
          [h(visual.icon, { size: 17 })],
        ),
        h('div', { class: 'min-w-0 flex-1 space-y-1' }, [
          h('div', { class: 'flex flex-wrap items-center gap-1.5' }, [
            row.isFolder === '1'
              ? h(
                  'button',
                  {
                    type: 'button',
                    class:
                      'cursor-pointer text-left text-[13.5px] font-semibold text-[var(--text-primary)] hover:text-[var(--brand-primary)] transition-colors',
                    onClick: (e: MouseEvent) => {
                      e.stopPropagation()
                      enterDirectory(row)
                    },
                  },
                  displayName,
                )
              : h(
                  'span',
                  {
                    class: `text-[13.5px] font-medium text-[var(--text-primary)] ${
                      row.deleteFlag === '1' ? 'line-through opacity-70' : ''
                    }`,
                  },
                  displayName,
                ),
            row.isFolder !== '1' && row.currentVersionNumber
              ? h(
                  NTag,
                  { size: 'tiny', bordered: false },
                  { default: () => `v${row.currentVersionNumber}` },
                )
              : null,
          ]),
          h('div', { class: 'flex flex-wrap items-center gap-x-2 gap-y-1 text-[11.5px] text-[var(--text-muted)]' }, [
            row.reqCode
              ? h(
                  'span',
                  {
                    class:
                      'rounded-[5px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-1.5 py-0.2 font-mono text-[11px] font-medium text-[var(--text-secondary)]',
                  },
                  row.reqCode,
                )
              : null,
            showOrigHint
              ? h('span', { class: 'truncate max-w-[260px]' }, `主记录：${row.fileName}`)
              : null,
            activeKeyword.value
              ? h(
                  'span',
                  { class: 'font-mono text-[11px] text-[var(--text-secondary)]' },
                  `路径：${row.currentPath}`,
                )
              : null,
            row.isFolder === '1' && row.remark
              ? h('span', { class: 'truncate max-w-[280px]' }, row.remark)
              : null,
          ]),
        ]),
      ])
    },
  },
  {
    title: '所属项目',
    key: 'projectName',
    width: 175,
    ellipsis: { tooltip: true },
    render: (row) =>
      h(
        'span',
        { class: 'text-[12.5px] text-[var(--text-secondary)]' },
        row.projectName || '--',
      ),
  },
  {
    title: '业务标签',
    key: 'tags',
    width: 175,
    render: (row) => {
      const labels = resolveTagLabels(row.tags, businessTags.value)
      if (!labels.length) {
        return h('span', { class: 'text-[12px] text-[var(--text-muted)]' }, '--')
      }
      const visible = labels.slice(0, 2)
      const restCount = labels.length - visible.length
      const content = h('div', { class: 'flex flex-wrap items-center gap-1' }, [
        ...visible.map((lbl) =>
          h(NTag, { size: 'tiny', bordered: false }, { default: () => lbl }),
        ),
        restCount > 0
          ? h(
              NTag,
              { size: 'tiny', bordered: false },
              { default: () => `+${restCount}` },
            )
          : null,
      ])
      return h(
        NTooltip,
        null,
        {
          trigger: () => content,
          default: () => labels.join('、'),
        },
      )
    },
  },
  {
    title: '状态与风控标记',
    key: 'auditStatus',
    width: 185,
    render: (row) => {
      const pills: ReturnType<typeof h>[] = []
      if (row.isFolder === '1') {
        pills.push(
          h(NTag, { size: 'small', round: true }, { default: () => '目录' }),
        )
      } else if (row.auditStatus && AUDIT_STATUS_META[row.auditStatus]) {
        const meta = AUDIT_STATUS_META[row.auditStatus]
        pills.push(
          h(
            NTag,
            { size: 'small', round: true, type: meta.type },
            { default: () => meta.label },
          ),
        )
      } else {
        pills.push(h(NTag, { size: 'small', round: true }, { default: () => '--' }))
      }

      if (row.deleteFlag === '1') {
        pills.push(
          h(
            NTag,
            { size: 'tiny', round: true, type: 'error' },
            { default: () => '已作废' },
          ),
        )
      } else if (row.currentVersionDeleteFlag === '1') {
        pills.push(
          h(
            NTag,
            { size: 'tiny', round: true, type: 'warning' },
            { default: () => '生效版作废' },
          ),
        )
      }

      if (row.hasPendingAudit === '1') {
        pills.push(
          h(
            NTag,
            { size: 'tiny', round: true, type: 'warning' },
            { default: () => '作废申请中' },
          ),
        )
      }

      if (row.hasPendingVersion === '1') {
        pills.push(
          h(
            NTag,
            { size: 'tiny', round: true, type: 'primary' },
            { default: () => '新版本待审' },
          ),
        )
      }

      return h('div', { class: 'flex flex-wrap items-center gap-1' }, pills)
    },
  },
  {
    title: '大小',
    key: 'fileSize',
    width: 92,
    render: (row) =>
      h(
        'span',
        { class: 'text-[12.5px] text-[var(--text-secondary)] tabular-nums' },
        row.isFolder === '1' ? '--' : formatFileSize(row.fileSize),
      ),
  },
  {
    title: '上传人 / 时间',
    key: 'uploader',
    width: 158,
    render: (row) =>
      h('div', { class: 'space-y-0.5 text-[12px]' }, [
        h('div', { class: 'font-medium text-[var(--text-primary)]' }, getRowDisplayUploader(row)),
        h('div', { class: 'text-[11px] text-[var(--text-muted)] tabular-nums' }, getRowDisplayTime(row)),
      ]),
  },
  {
    title: '操作',
    key: 'actions',
    width: 264,
    fixed: 'right',
    render: (row) => {
      if (row.isFolder === '1') {
        return h(
          'div',
          {
            class: 'no-row-nav flex items-center gap-1.5',
            onClick: (e: MouseEvent) => e.stopPropagation(),
          },
          [
            permissions.value.canDownload
              ? h(
                  NButton,
                  {
                    size: 'tiny',
                    secondary: true,
                    class: 'aura-tbl-btn aura-tbl-btn--neutral',
                    onClick: () => void handleDownloadFile(row),
                  },
                  {
                    icon: () => h(Download, { size: 12 }),
                    default: () => '下载',
                  },
                )
              : null,
            permissions.value.canTag
              ? h(
                  NButton,
                  {
                    size: 'tiny',
                    secondary: true,
                    class: 'aura-tbl-btn aura-tbl-btn--neutral',
                    disabled: row.deleteFlag === '1',
                    onClick: () => openTagModalForRow(row),
                  },
                  {
                    icon: () => h(Tag, { size: 12 }),
                    default: () => '标签',
                  },
                )
              : null,
            permissions.value.canRemove
              ? h(
                  NPopconfirm,
                  {
                    positiveText: '确认删除',
                    negativeText: '取消',
                    onPositiveClick: () => void handleDeleteFolder(row),
                  },
                  {
                    trigger: () =>
                      h(
                        NButton,
                        {
                          size: 'tiny',
                          secondary: true,
                          type: 'error',
                          class: 'aura-tbl-btn aura-tbl-btn--danger',
                        },
                        {
                          icon: () => h(Trash2, { size: 12 }),
                          default: () => '删除',
                        },
                      ),
                    default: () => `确定删除目录「${row.fileName}」及其下全部子文件？`,
                  },
                )
              : null,
          ],
        )
      }

      const moreOptions = buildFileMoreOptions(row)
      return h(
        'div',
        {
          class: 'no-row-nav flex items-center gap-1.5',
          onClick: (e: MouseEvent) => e.stopPropagation(),
        },
        [
          permissions.value.canDownload
            ? h(
                NButton,
                {
                  size: 'tiny',
                  secondary: true,
                  class: 'aura-tbl-btn aura-tbl-btn--neutral',
                  disabled: row.deleteFlag === '1' || row.currentVersionDeleteFlag === '1',
                  onClick: () => void handleDownloadFile(row),
                },
                {
                  icon: () => h(Download, { size: 12 }),
                  default: () => '下载',
                },
              )
            : null,
          permissions.value.canVersionList
            ? h(
                NButton,
                {
                  size: 'tiny',
                  secondary: true,
                  class: 'aura-tbl-btn aura-tbl-btn--neutral',
                  disabled: row.deleteFlag === '1',
                  onClick: () => void openVersionsDrawer(row),
                },
                { default: () => '版本' },
              )
            : null,
          h(
            NButton,
            {
              size: 'tiny',
              secondary: true,
              class: 'aura-tbl-btn aura-tbl-btn--neutral',
              onClick: () => void openTimelineDrawer(row),
            },
            {
              icon: () => h(History, { size: 12 }),
              default: () => '记录',
            },
          ),
          moreOptions.length > 0
            ? h(
                NDropdown,
                {
                  trigger: 'click',
                  options: moreOptions,
                  onSelect: (key: string | number) => handleFileMoreSelect(String(key), row),
                },
                {
                  default: () =>
                    h(
                      NButton,
                      {
                        size: 'tiny',
                        secondary: true,
                        class: 'aura-tbl-btn aura-tbl-btn--neutral aura-tbl-btn--icon',
                        'aria-label': '更多操作',
                      },
                      { icon: () => h(MoreHorizontal, { size: 14 }) },
                    ),
                },
              )
            : null,
        ],
      )
    },
  },
])

function rowProps(row: RequirementFileRow) {
  return {
    class: [
      row.isFolder === '1' ? 'cursor-pointer' : '',
      row.deleteFlag === '1' ? 'manage-row-invalid' : '',
    ]
      .filter(Boolean)
      .join(' '),
    onClick: (e: MouseEvent) => {
      if (row.isFolder !== '1') return
      const target = e.target as HTMLElement | null
      if (target?.closest('.n-data-table-td--selection, button, a, .no-row-nav')) return
      enterDirectory(row)
    },
  }
}
</script>

<template>
  <div class="space-y-4">
    <!-- Top Floating Toolbar & Directory Navigation -->
    <section class="aura-card space-y-3.5 p-4">
      <!-- Row 1: Breadcrumb + Folder Context + Invalid Switch + Replace Entry -->
      <div class="flex flex-wrap items-center justify-between gap-3 border-b border-[var(--border-hairline)] pb-3">
        <div class="flex min-w-0 flex-wrap items-center gap-2">
          <n-button
            size="small"
            secondary
            :disabled="currentPath === '/'"
            @click="goBackOneLevel"
          >
            <template #icon>
              <ArrowLeft :size="14" />
            </template>
            返回上级
          </n-button>

          <!-- Breadcrumb Trail -->
          <nav
            aria-label="目录面包屑"
            class="flex flex-wrap items-center gap-1 rounded-[9px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-2 py-1 text-[12.5px]"
          >
            <button
              type="button"
              class="aura-btn inline-flex cursor-pointer items-center gap-1 rounded-[6px] px-2 py-0.5 font-medium"
              :class="
                currentPath === '/'
                  ? 'bg-[var(--brand-tint-bg)] text-[var(--brand-primary)]'
                  : 'text-[var(--text-secondary)] hover:bg-[var(--surface-hover)] hover:text-[var(--text-primary)]'
              "
              @click="goToRoot"
            >
              <FolderOpen :size="13" />
              <span>根目录 /</span>
            </button>

            <template v-for="(crumb, idx) in breadcrumbs" :key="crumb.path">
              <ChevronRight :size="13" class="shrink-0 text-[var(--text-muted)]" />
              <button
                type="button"
                class="aura-btn inline-flex cursor-pointer items-center gap-1 rounded-[6px] px-2 py-0.5 font-medium"
                :class="
                  idx === breadcrumbs.length - 1
                    ? 'bg-[var(--brand-tint-bg)] text-[var(--brand-primary)]'
                    : 'text-[var(--text-secondary)] hover:bg-[var(--surface-hover)] hover:text-[var(--text-primary)]'
                "
                @click="jumpToBreadcrumb(idx)"
              >
                <Folder :size="12" />
                <span>{{ crumb.name }}</span>
              </button>
            </template>
          </nav>

          <!-- Directory Project & Tags Context -->
          <div v-if="currentDirId" class="flex flex-wrap items-center gap-1.5">
            <span
              v-if="currentFolderProject"
              class="inline-flex items-center gap-1 rounded-full border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-2.5 py-0.5 text-[11.5px] text-[var(--text-secondary)]"
            >
              <FolderKanban :size="12" class="text-[var(--brand-primary)]" />
              <span>{{ currentFolderProject }}</span>
            </span>
            <n-tag
              v-for="lbl in resolveTagLabels(currentFolderTags, businessTags)"
              :key="lbl"
              size="tiny"
              :bordered="false"
            >
              {{ lbl }}
            </n-tag>
          </div>
          <span v-else class="text-[12px] text-[var(--text-muted)]">
            按项目目录归档 · 点击目录行可进入下级浏览
          </span>
        </div>

        <!-- Right Controls: Show/Hide Invalid Toggle & Replace Entry -->
        <div class="flex shrink-0 flex-wrap items-center gap-3">
          <div
            v-if="permissions.canToggleInvalid"
            class="flex items-center gap-2 rounded-full border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3 py-1 text-[12px]"
          >
            <Eye :size="13" class="text-[var(--text-muted)]" />
            <span class="text-[var(--text-secondary)]">
              {{ showInvalid ? '显示已作废' : '隐藏已作废' }}
            </span>
            <n-switch
              v-model:value="showInvalid"
              size="small"
              @update:value="handleToggleInvalid"
            />
          </div>

          <n-button
            v-if="permissions.canReplace"
            size="small"
            secondary
            @click="handlers.openReplacePage()"
          >
            <template #icon>
              <RefreshCw :size="13" />
            </template>
            替换归档件
          </n-button>
        </div>
      </div>

      <!-- Row 2: Search Input & Action Buttons -->
      <div class="flex flex-col justify-between gap-3 lg:flex-row lg:items-center">
        <div class="flex flex-wrap items-center gap-2">
          <n-input
            v-model:value="searchInput"
            clearable
            placeholder="搜索文件名、原名或需求编号..."
            class="w-full sm:w-[290px]"
            @keyup.enter="handleSearch"
            @clear="exitSearch"
          >
            <template #prefix>
              <Search :size="14" class="text-[var(--text-muted)]" />
            </template>
          </n-input>

          <n-button size="small" secondary @click="handleSearch">
            搜索
          </n-button>

          <n-button size="small" quaternary @click="handleResetAll">
            <template #icon>
              <RotateCcw :size="13" />
            </template>
            重置
          </n-button>
        </div>

        <!-- Action Cluster -->
        <div class="flex flex-wrap items-center gap-2">
          <n-button
            v-if="permissions.canUpload"
            size="small"
            secondary
            type="primary"
            @click="openUpload('files')"
          >
            <template #icon>
              <Upload :size="14" />
            </template>
            上传文件
          </n-button>

          <n-button
            v-if="permissions.canUpload"
            size="small"
            secondary
            @click="openUpload('folder')"
          >
            <template #icon>
              <FolderUp :size="14" />
            </template>
            上传文件夹
          </n-button>

          <n-button
            v-if="permissions.canNewFolder"
            size="small"
            type="primary"
            @click="createFolderOpen = true"
          >
            <template #icon>
              <FolderPlus :size="14" />
            </template>
            新建目录
          </n-button>

          <n-tooltip
            v-if="permissions.canBatchDownload"
            :disabled="!batchDownloadDisabledHint"
          >
            <template #trigger>
              <span>
                <n-button
                  size="small"
                  secondary
                  :disabled="!canBatchDownloadSelection"
                  @click="handleBatchDownload"
                >
                  <template #icon>
                    <Download :size="14" />
                  </template>
                  批量下载{{ selectedRows.length ? ` (${selectedRows.length})` : '' }}
                </n-button>
              </span>
            </template>
            {{ batchDownloadDisabledHint }}
          </n-tooltip>

          <n-tooltip v-if="permissions.canRemove" :disabled="!batchDeleteDisabledHint">
            <template #trigger>
              <span>
                <n-button
                  size="small"
                  secondary
                  type="error"
                  :disabled="!canBatchDeleteSelection"
                  @click="handleBatchDelete"
                >
                  <template #icon>
                    <Trash2 :size="14" />
                  </template>
                  批量删除{{ selectedRows.length ? ` (${selectedRows.length})` : '' }}
                </n-button>
              </span>
            </template>
            {{ batchDeleteDisabledHint }}
          </n-tooltip>
        </div>
      </div>

      <!-- Active Search Scope Banner -->
      <div
        v-if="activeKeyword"
        class="flex flex-wrap items-center justify-between gap-2.5 rounded-[10px] border border-[var(--brand-tint-border)] bg-[var(--brand-tint-bg)] px-3.5 py-2 text-[12.5px]"
      >
        <div class="flex flex-wrap items-center gap-2 text-[var(--text-primary)]">
          <Search :size="14" class="shrink-0 text-[var(--brand-primary)]" />
          <span>
            当前目录
            <strong class="font-mono text-[var(--brand-primary)]">{{ currentPath }}</strong>
            递归搜索：
          </span>
          <n-tag size="small" :bordered="false" type="primary">{{ activeKeyword }}</n-tag>
          <span class="text-[var(--text-muted)]">
            仅展示当前层级命中的文件及包含匹配项的目录（共 {{ rows.length }} 项）
          </span>
        </div>

        <n-button size="tiny" secondary type="primary" @click="exitSearch">
          <template #icon>
            <X :size="12" />
          </template>
          退出搜索
        </n-button>
      </div>

      <!-- Selection Guidance Bar -->
      <div
        v-if="selectedRows.length > 0"
        class="flex flex-wrap items-center justify-between gap-2 rounded-[9px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3.5 py-2 text-[12.5px]"
      >
        <div class="flex flex-wrap items-center gap-2">
          <span class="font-medium text-[var(--text-primary)]">
            已勾选 {{ selectedRows.length }} 项
          </span>
          <n-tag v-if="hasSelectedFolder" size="small" :bordered="false" type="warning">
            勾选包含目录：批量删除已禁用，目录请使用行内单独删除
          </n-tag>
        </div>
        <button
          type="button"
          class="cursor-pointer text-[12px] text-[var(--brand-primary)] hover:underline"
          @click="checkedRowKeys = []"
        >
          清空勾选
        </button>
      </div>
    </section>

    <!-- Main Ledger Table Floating Card -->
    <section class="aura-card overflow-hidden">
      <div
        class="flex flex-wrap items-center justify-between gap-3 border-b border-[var(--border-hairline)] px-5 py-3.5"
      >
        <div class="flex flex-wrap items-center gap-2 text-[13px]">
          <span class="font-semibold text-[var(--text-primary)]">需求规范台账</span>
          <span
            class="rounded-[6px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-2 py-0.5 font-mono text-[11.5px] text-[var(--text-secondary)]"
          >
            {{ currentPath }}
          </span>
          <span
            class="rounded-full bg-[var(--brand-tint-bg)] px-2.5 py-0.5 text-[11.5px] font-medium text-[var(--brand-primary)] tabular-nums"
          >
            共 {{ rows.length }} 项
          </span>
        </div>

        <div class="hidden items-center gap-2 text-[11.5px] text-[var(--text-muted)] sm:flex">
          <span>状态说明：</span>
          <span class="inline-flex items-center gap-1">
            <span class="h-1.5 w-1.5 rounded-full bg-[var(--status-warning-text)]" />待审 / 作废申请
          </span>
          <span class="inline-flex items-center gap-1">
            <span class="h-1.5 w-1.5 rounded-full bg-[var(--status-success-text)]" />已完成
          </span>
          <span class="inline-flex items-center gap-1">
            <span class="h-1.5 w-1.5 rounded-full bg-[var(--status-danger-text)]" />已作废 / 驳回
          </span>
        </div>
      </div>

      <n-data-table
        v-model:checked-row-keys="checkedRowKeys"
        striped
        :loading="loading"
        :columns="columns"
        :data="managePager.pagedItems.value"
        :bordered="false"
        :row-key="(row: RequirementFileRow) => row.fileId"
        :row-props="rowProps"
        :scroll-x="1380"
      >
        <template #empty>
          <div class="py-10">
            <n-empty :description="activeKeyword ? `目录 ${currentPath} 下未匹配到“${activeKeyword}”` : '当前目录暂无需求文件'">
              <template #extra>
                <div class="flex items-center justify-center gap-2">
                  <n-button v-if="activeKeyword" size="small" secondary type="primary" @click="exitSearch">
                    退出搜索
                  </n-button>
                  <n-button v-if="currentPath !== '/'" size="small" secondary @click="goBackOneLevel">
                    返回上级目录
                  </n-button>
                </div>
              </template>
            </n-empty>
          </div>
        </template>
      </n-data-table>

      <TablePagination
        v-model:page="managePager.page.value"
        v-model:page-size="managePager.pageSize.value"
        :total="managePager.total.value"
      />
    </section>

    <!-- Version & Timeline Drawers -->
    <ManageDrawers
      v-model:version-open="versionDrawerOpen"
      v-model:timeline-open="timelineDrawerOpen"
      :file="versionTargetFile"
      :versions="versionList"
      :version-loading="versionLoading"
      :permissions="drawerPermissions"
      :business-tags="businessTags"
      :current-username="currentUsername"
      :timeline-file="timelineTargetFile"
      :timeline-entries="timelineEntries"
      :timeline-loading="timelineLoading"
      :on-upload-version="handlers.uploadNewVersion"
      @download-version="handleDownloadVersion"
      @edit-version-tags="openTagModalForVersion"
      @invalid-version="openInvalidModalForVersion"
      @restore-version="handleRestoreVersion"
      @delete-version="handleDeleteVersion"
      @version-uploaded="handleMutated('both')"
    />

    <!-- Action Modals -->
    <ManageModals
      v-model:create-folder-open="createFolderOpen"
      v-model:upload-open="uploadOpen"
      v-model:tag-modal-open="tagModalOpen"
      v-model:move-modal-open="moveModalOpen"
      v-model:invalid-modal-open="invalidModalOpen"
      :current-path="currentPath"
      :current-dir-id="currentDirId"
      :inherited-project-name="currentFolderProject"
      :inherited-tags="currentFolderTags"
      :business-tags="businessTags"
      :dir-tree="dirTree"
      :audit-users="auditUsers"
      :upload-initial-mode="uploadInitialMode"
      :tag-target="tagTarget"
      :move-target="moveTarget"
      :invalid-target="invalidTarget"
      :on-create-folder="handlers.createFolder"
      :on-upload-batch="handlers.uploadBatch"
      :on-update-tags="handlers.updateTags"
      :on-move-path="handlers.movePath"
      :on-submit-invalid-audit="handlers.submitInvalidAudit"
      @mutated="handleMutated"
    />
  </div>
</template>

<style scoped>
:deep(.n-data-table-tr.manage-row-invalid > .n-data-table-td) {
  background-color: color-mix(in srgb, var(--status-danger-text) 6%, var(--card-bg));
}

:deep(.n-data-table-tr.manage-row-invalid:hover > .n-data-table-td) {
  background-color: color-mix(in srgb, var(--status-danger-text) 10%, var(--card-bg));
}
</style>
