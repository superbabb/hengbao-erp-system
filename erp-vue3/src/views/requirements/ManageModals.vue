<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import {
  AlertTriangle,
  Folder,
  FolderUp,
  Search,
  Trash2,
  Upload,
  UploadCloud,
} from 'lucide-vue-next'
import {
  NAlert,
  NButton,
  NForm,
  NFormItem,
  NInput,
  NModal,
  NProgress,
  NSelect,
  NSwitch,
  NTag,
  NTree,
  useMessage,
  type SelectOption,
  type TreeOption,
} from 'naive-ui'
import {
  formatFileSize,
  getRowDisplayName,
  normalizeDirPath,
  resolveTagLabels,
  type AuditUserOption,
  type BusinessTagOption,
  type CreateFolderPayload,
  type DirTreeNode,
  type MovePathPayload,
  type RequirementFileRow,
  type SubmitInvalidAuditPayload,
  type UpdateTagsPayload,
  type UploadBatchItemResult,
  type UploadBatchPayload,
  type UploadDraftFile,
} from './manage.types'

export interface TagModalTarget {
  targetType: 'file' | 'folder' | 'version'
  fileId: string
  versionId?: string
  targetName: string
  tags: string[]
}

export interface InvalidModalTarget {
  targetType: 'file' | 'version'
  fileId: string
  versionId?: string
  fileName: string
  projectName: string
  versionNumber: string
}

const props = defineProps<{
  currentPath: string
  currentDirId: string
  inheritedProjectName: string
  inheritedTags: string[]
  businessTags: BusinessTagOption[]
  dirTree: DirTreeNode[]
  auditUsers: AuditUserOption[]

  createFolderOpen: boolean
  uploadOpen: boolean
  uploadInitialMode: 'files' | 'folder'
  tagModalOpen: boolean
  tagTarget: TagModalTarget | null
  moveModalOpen: boolean
  moveTarget: RequirementFileRow | null
  invalidModalOpen: boolean
  invalidTarget: InvalidModalTarget | null

  onCreateFolder: (payload: CreateFolderPayload) => Promise<void>
  onUploadBatch: (payload: UploadBatchPayload) => Promise<UploadBatchItemResult[]>
  onUpdateTags: (payload: UpdateTagsPayload) => Promise<void>
  onMovePath: (payload: MovePathPayload) => Promise<void>
  onSubmitInvalidAudit: (payload: SubmitInvalidAuditPayload) => Promise<void>
}>()

const emit = defineEmits<{
  'update:createFolderOpen': [val: boolean]
  'update:uploadOpen': [val: boolean]
  'update:tagModalOpen': [val: boolean]
  'update:moveModalOpen': [val: boolean]
  'update:invalidModalOpen': [val: boolean]
  'mutated': [scope: 'list' | 'versions' | 'both']
}>()

const message = useMessage()

const tagSelectOptions = computed<SelectOption[]>(() =>
  props.businessTags.map((t) => ({ label: t.label, value: t.value })),
)

const isRootDir = computed(() => !props.currentDirId || props.currentPath === '/')

// ==================== 1. 新建目录弹窗 ====================
const creatingFolder = ref(false)
const folderForm = reactive({
  fileName: '',
  projectName: '',
  tags: [] as string[],
  remark: '',
})

watch(
  () => props.createFolderOpen,
  (open) => {
    if (!open) return
    creatingFolder.value = false
    folderForm.fileName = ''
    folderForm.remark = ''
    if (isRootDir.value) {
      folderForm.projectName = ''
      folderForm.tags = []
    } else {
      folderForm.projectName = props.inheritedProjectName || ''
      folderForm.tags = [...(props.inheritedTags || [])]
    }
  },
)

async function handleSubmitFolder() {
  const name = folderForm.fileName.trim()
  if (!name) {
    message.warning('请输入目录名称')
    return
  }
  if (name.includes('/') || name.includes('\\')) {
    message.warning('目录名称不能包含斜杠')
    return
  }
  if (isRootDir.value) {
    if (!folderForm.projectName.trim()) {
      message.warning('根目录下新建目录必须填写所属项目')
      return
    }
    if (!folderForm.tags.length) {
      message.warning('根目录下新建目录必须选择业务标签')
      return
    }
  }
  if (creatingFolder.value) return
  creatingFolder.value = true
  try {
    await props.onCreateFolder({
      fileName: name,
      parentId: props.currentDirId || 'root',
      parentPath: props.currentPath || '/',
      projectName: folderForm.projectName.trim(),
      tags: [...folderForm.tags],
      remark: folderForm.remark.trim(),
    })
    message.success('目录创建成功')
    emit('update:createFolderOpen', false)
    emit('mutated', 'list')
  } catch (err) {
    message.error(err instanceof Error ? err.message : '创建目录失败')
  } finally {
    creatingFolder.value = false
  }
}

// ==================== 2. 上传弹窗（多文件 / 文件夹） ====================
const uploadMode = ref<'files' | 'folder'>('files')
const stripTopLevel = ref(false)
const uploading = ref(false)
const uploadResults = ref<UploadBatchItemResult[] | null>(null)
const draftFiles = ref<UploadDraftFile[]>([])
const uploadForm = reactive({
  projectName: '',
  tags: [] as string[],
  remark: '',
})
const filesInputRef = ref<HTMLInputElement | null>(null)
const folderInputRef = ref<HTMLInputElement | null>(null)

watch(
  () => props.uploadOpen,
  (open) => {
    if (!open) return
    uploadMode.value = props.uploadInitialMode
    stripTopLevel.value = false
    uploading.value = false
    uploadResults.value = null
    draftFiles.value = []
    uploadForm.remark = ''
    if (isRootDir.value) {
      uploadForm.projectName = ''
      uploadForm.tags = []
    } else {
      uploadForm.projectName = props.inheritedProjectName || ''
      uploadForm.tags = [...(props.inheritedTags || [])]
    }
    if (filesInputRef.value) filesInputRef.value.value = ''
    if (folderInputRef.value) folderInputRef.value.value = ''
  },
)

function parseFileToDraft(file: File, idx: number): UploadDraftFile {
  const rel = file.webkitRelativePath || file.name
  const lastSlash = rel.lastIndexOf('/')
  const rawName = lastSlash >= 0 ? rel.slice(lastSlash + 1) : rel
  const dotIdx = rawName.lastIndexOf('.')
  const ext = dotIdx > 0 ? rawName.slice(dotIdx + 1) : ''
  const baseName = ext ? rawName.slice(0, dotIdx) : rawName
  return {
    id: `${Date.now()}-${idx}-${rawName}`,
    file,
    relativePath: rel,
    baseName,
    ext,
    size: file.size,
  }
}

function handlePickedFiles(e: Event) {
  const input = e.target as HTMLInputElement
  const list = Array.from(input.files || [])
  if (!list.length) return
  uploadResults.value = null
  const added = list.map((f, i) => parseFileToDraft(f, i))
  draftFiles.value = uploadMode.value === 'folder' ? added : [...draftFiles.value, ...added]
  input.value = ''
}

function handleDropBatch(e: DragEvent) {
  if (uploadMode.value !== 'files') return
  const list = Array.from(e.dataTransfer?.files || [])
  if (!list.length) return
  uploadResults.value = null
  draftFiles.value = [...draftFiles.value, ...list.map((f, i) => parseFileToDraft(f, i))]
}

function removeDraftFile(id: string) {
  draftFiles.value = draftFiles.value.filter((f) => f.id !== id)
}

function switchUploadMode(mode: 'files' | 'folder') {
  if (uploadMode.value === mode) return
  uploadMode.value = mode
  draftFiles.value = []
  uploadResults.value = null
}

const uploadSummaryStats = computed(() => {
  const list = uploadResults.value || []
  let ok = 0
  let skipped = 0
  let err = 0
  for (const item of list) {
    if (item.code === 200) {
      if (item.skipped) skipped++
      else ok++
    } else {
      err++
    }
  }
  return { total: list.length, ok, skipped, err }
})

async function handleSubmitUpload() {
  if (!draftFiles.value.length) {
    message.warning('请先选择要上传的文件或文件夹')
    return
  }
  for (const item of draftFiles.value) {
    if (!item.baseName.trim()) {
      message.warning('存在空文件名，请补充完整后再上传')
      return
    }
    if (item.baseName.includes('/') || item.baseName.includes('\\')) {
      message.warning('文件名不能包含斜杠')
      return
    }
  }
  if (isRootDir.value && uploadMode.value === 'folder' && !uploadForm.projectName.trim()) {
    message.warning('根目录上传文件夹请填写所属项目名称')
    return
  }
  if (uploading.value) return
  uploading.value = true
  try {
    const res = await props.onUploadBatch({
      mode: uploadMode.value,
      parentId: props.currentDirId || 'root',
      parentPath: props.currentPath || '/',
      projectName: uploadForm.projectName.trim(),
      tags: [...uploadForm.tags],
      remark: uploadForm.remark.trim(),
      stripTopLevel: stripTopLevel.value,
      files: draftFiles.value,
    })
    uploadResults.value = res
    const stats = uploadSummaryStats.value
    if (stats.err === 0) {
      message.success(`上传完成：成功 ${stats.ok} 项${stats.skipped ? `，跳过 ${stats.skipped} 项` : ''}`)
    } else if (stats.ok > 0 || stats.skipped > 0) {
      message.warning(`部分上传完成：成功 ${stats.ok} 项，失败 ${stats.err} 项`)
    } else {
      message.error(`上传失败：共 ${stats.err} 项未通过校验`)
    }
    emit('mutated', 'list')
  } catch (err) {
    message.error(err instanceof Error ? err.message : '上传请求失败')
  } finally {
    uploading.value = false
  }
}

// ==================== 3. 编辑标签弹窗 ====================
const savingTags = ref(false)
const editTagValues = ref<string[]>([])

watch(
  () => [props.tagModalOpen, props.tagTarget] as const,
  ([open, target]) => {
    if (!open || !target) return
    savingTags.value = false
    editTagValues.value = [...(target.tags || [])]
  },
)

async function handleSubmitTags() {
  if (!props.tagTarget || savingTags.value) return
  savingTags.value = true
  try {
    await props.onUpdateTags({
      targetType: props.tagTarget.targetType,
      fileId: props.tagTarget.fileId,
      versionId: props.tagTarget.versionId,
      tags: [...editTagValues.value],
    })
    message.success(editTagValues.value.length ? '标签更新成功' : '已清空标签')
    emit('update:tagModalOpen', false)
    emit('mutated', props.tagTarget.targetType === 'version' ? 'both' : 'list')
  } catch (err) {
    message.error(err instanceof Error ? err.message : '更新标签失败')
  } finally {
    savingTags.value = false
  }
}

// ==================== 4. 移动路径弹窗（基于 dirTree） ====================
const movingPath = ref(false)
const dirFilterPattern = ref('')
const selectedMovePath = ref<string>('')

const dirTreeOptions = computed<TreeOption[]>(() => {
  const nodes = props.dirTree
  const nodeMap = new Map<string, TreeOption & { rawPath: string; parentId: string }>()
  for (const n of nodes) {
    const p = normalizeDirPath(n.currentPath)
    nodeMap.set(n.fileId, {
      key: p,
      label: n.fileName,
      rawPath: p,
      parentId: n.parentId,
      prefix: () => null,
      children: [],
    })
  }
  const roots: TreeOption[] = []
  for (const item of nodeMap.values()) {
    const parent = nodeMap.get(item.parentId)
    if (parent && parent.key !== item.key) {
      ;(parent.children as TreeOption[]).push(item)
    } else {
      roots.push(item)
    }
  }
  const pruneEmpty = (list: TreeOption[]) => {
    for (const opt of list) {
      if (opt.children?.length) {
        pruneEmpty(opt.children)
      } else {
        delete opt.children
      }
    }
  }
  pruneEmpty(roots)
  return roots
})

const selectedDirInfo = computed(() =>
  props.dirTree.find((d) => normalizeDirPath(d.currentPath) === selectedMovePath.value) || null,
)

watch(
  () => [props.moveModalOpen, props.moveTarget] as const,
  ([open, target]) => {
    if (!open || !target) return
    movingPath.value = false
    dirFilterPattern.value = ''
    selectedMovePath.value = normalizeDirPath(target.currentPath)
  },
)

function handleSelectTreeKeys(keys: Array<string | number>) {
  const first = keys[0]
  if (typeof first === 'string') {
    selectedMovePath.value = first
  }
}

async function handleSubmitMove() {
  if (!props.moveTarget) return
  if (!selectedMovePath.value) {
    message.warning('请在目录树中选择目标目录')
    return
  }
  if (selectedMovePath.value === normalizeDirPath(props.moveTarget.currentPath)) {
    message.warning('目标路径与当前所在路径一致，无需移动')
    return
  }
  if (movingPath.value) return
  movingPath.value = true
  try {
    await props.onMovePath({
      fileId: props.moveTarget.fileId,
      targetPath: selectedMovePath.value,
    })
    message.success('移动路径成功')
    emit('update:moveModalOpen', false)
    emit('mutated', 'list')
  } catch (err) {
    message.error(err instanceof Error ? err.message : '移动路径失败')
  } finally {
    movingPath.value = false
  }
}

// ==================== 5. 作废申请弹窗 ====================
const submittingInvalid = ref(false)
const invalidForm = reactive({
  auditUserId: '' as string,
  applyReason: '',
})

const auditUserOptions = computed<SelectOption[]>(() =>
  props.auditUsers.map((u) => ({
    label: `${u.nickName} (${u.userName})`,
    value: u.userId,
  })),
)

watch(
  () => [props.invalidModalOpen, props.invalidTarget] as const,
  ([open]) => {
    if (!open) return
    submittingInvalid.value = false
    invalidForm.auditUserId = ''
    invalidForm.applyReason = ''
  },
)

async function handleSubmitInvalid() {
  if (!props.invalidTarget) return
  if (!invalidForm.auditUserId) {
    message.warning('请选择审核人员')
    return
  }
  const reviewer = props.auditUsers.find((u) => u.userId === invalidForm.auditUserId)
  if (!reviewer) {
    message.warning('所选审核人员无效')
    return
  }
  if (submittingInvalid.value) return
  submittingInvalid.value = true
  try {
    await props.onSubmitInvalidAudit({
      fileId: props.invalidTarget.fileId,
      versionId: props.invalidTarget.versionId,
      fileName: props.invalidTarget.fileName,
      projectName: props.invalidTarget.projectName,
      versionNumber: props.invalidTarget.versionNumber,
      auditUserId: reviewer.userId,
      auditUserName: reviewer.userName,
      auditUserNickName: reviewer.nickName,
      applyReason: invalidForm.applyReason.trim(),
    })
    message.success('作废审核申请已提交，请等待审批')
    emit('update:invalidModalOpen', false)
    emit('mutated', props.invalidTarget.targetType === 'version' ? 'both' : 'list')
  } catch (err) {
    message.error(err instanceof Error ? err.message : '提交作废申请失败')
  } finally {
    submittingInvalid.value = false
  }
}
</script>

<template>
  <!-- 1. 新建目录弹窗 -->
  <n-modal
    :show="createFolderOpen"
    preset="card"
    title="新建目录"
    style="width: 520px; max-width: 92vw"
    :mask-closable="false"
    @update:show="(v) => emit('update:createFolderOpen', v)"
  >
    <n-form label-placement="top" class="space-y-1">
      <n-form-item label="当前所在目录">
        <div
          class="flex w-full items-center gap-2 rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3 py-2 text-[13px] font-mono text-[var(--text-primary)]"
        >
          <Folder :size="14" class="shrink-0 text-[var(--brand-primary)]" />
          <span class="truncate">{{ currentPath }}</span>
        </div>
      </n-form-item>

      <n-form-item v-if="!isRootDir" label="目录继承上下文">
        <div
          class="w-full space-y-2 rounded-[10px] border border-[var(--brand-tint-border)] bg-[var(--brand-tint-bg)]/55 p-3 text-[12.5px]"
        >
          <div class="text-[var(--text-secondary)]">
            子目录自动继承父级项目归属与业务标签：
            <strong class="text-[var(--text-primary)]">{{ inheritedProjectName || '未绑定项目' }}</strong>
          </div>
          <div v-if="inheritedTags.length" class="flex flex-wrap gap-1.5">
            <n-tag
              v-for="label in resolveTagLabels(inheritedTags, businessTags)"
              :key="label"
              size="small"
              :bordered="false"
              type="primary"
            >
              {{ label }}
            </n-tag>
          </div>
        </div>
      </n-form-item>

      <template v-else>
        <n-form-item label="所属项目" required>
          <n-input
            v-model:value="folderForm.projectName"
            placeholder="例如：PRJ-2026-BK08 · 国有大行金融IC卡"
            maxlength="120"
          />
        </n-form-item>

        <n-form-item label="业务标签（sys_business_type）" required>
          <n-select
            v-model:value="folderForm.tags"
            multiple
            clearable
            :options="tagSelectOptions"
            placeholder="请选择根目录业务标签"
          />
        </n-form-item>
      </template>

      <n-form-item label="目录名称" required>
        <n-input
          v-model:value="folderForm.fileName"
          placeholder="请输入新目录名称（不含 / 或 \）"
          maxlength="100"
          show-count
          @keyup.enter="handleSubmitFolder"
        />
      </n-form-item>

      <n-form-item label="备注">
        <n-input
          v-model:value="folderForm.remark"
          type="textarea"
          :rows="2"
          maxlength="1000"
          show-count
          placeholder="填写该目录的工艺范围或归档用途（可选）"
        />
      </n-form-item>
    </n-form>

    <template #footer>
      <div class="flex items-center justify-end gap-2.5">
        <n-button :disabled="creatingFolder" @click="emit('update:createFolderOpen', false)">
          取消
        </n-button>
        <n-button type="primary" :loading="creatingFolder" @click="handleSubmitFolder">
          确认创建
        </n-button>
      </div>
    </template>
  </n-modal>

  <!-- 2. 上传弹窗（上传文件多选 / 上传文件夹） -->
  <n-modal
    :show="uploadOpen"
    preset="card"
    title="上传需求规范"
    style="width: 660px; max-width: 94vw"
    :mask-closable="false"
    @update:show="(v) => emit('update:uploadOpen', v)"
  >
    <div class="space-y-4">
      <!-- Mode Toggle & Target Directory -->
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div
          class="inline-flex items-center gap-1 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-1"
        >
          <button
            type="button"
            class="aura-btn inline-flex cursor-pointer items-center gap-1.5 rounded-[7px] px-3 py-1.5 text-[12.5px] font-medium"
            :class="
              uploadMode === 'files'
                ? 'bg-[var(--brand-primary)] text-white'
                : 'text-[var(--text-secondary)] hover:text-[var(--text-primary)]'
            "
            @click="switchUploadMode('files')"
          >
            <Upload :size="13" />
            上传文件（多选）
          </button>
          <button
            type="button"
            class="aura-btn inline-flex cursor-pointer items-center gap-1.5 rounded-[7px] px-3 py-1.5 text-[12.5px] font-medium"
            :class="
              uploadMode === 'folder'
                ? 'bg-[var(--brand-primary)] text-white'
                : 'text-[var(--text-secondary)] hover:text-[var(--text-primary)]'
            "
            @click="switchUploadMode('folder')"
          >
            <FolderUp :size="13" />
            上传文件夹
          </button>
        </div>

        <div class="flex items-center gap-2 text-[12.5px] text-[var(--text-secondary)]">
          <span>目标目录：</span>
          <span
            class="rounded-[6px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-2.5 py-0.5 font-mono text-[12px] text-[var(--text-primary)]"
          >
            {{ currentPath }}
          </span>
        </div>
      </div>

      <!-- Root vs Subdirectory Context -->
      <div
        v-if="!isRootDir"
        class="rounded-[10px] border border-[var(--brand-tint-border)] bg-[var(--brand-tint-bg)]/55 px-3.5 py-2.5 text-[12.5px]"
      >
        <div class="flex flex-wrap items-center justify-between gap-2">
          <span class="text-[var(--text-secondary)]">
            子目录继承提示：将自动沿用当前目录所属项目
            <strong class="text-[var(--text-primary)]">{{ inheritedProjectName || '默认项目' }}</strong>
          </span>
          <div v-if="inheritedTags.length" class="flex flex-wrap gap-1">
            <n-tag
              v-for="label in resolveTagLabels(inheritedTags, businessTags)"
              :key="label"
              size="tiny"
              :bordered="false"
              type="primary"
            >
              {{ label }}
            </n-tag>
          </div>
        </div>
      </div>

      <div v-else class="space-y-3">
        <n-alert
          v-if="uploadMode === 'files'"
          type="warning"
          :show-icon="true"
          :bordered="false"
        >
          根目录不允许直接存放裸文件，建议先进入目标项目目录，或切换为「上传文件夹」。
        </n-alert>
        <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <div>
            <div class="mb-1 text-[12.5px] font-medium text-[var(--text-secondary)]">
              所属项目 {{ uploadMode === 'folder' ? '*' : '' }}
            </div>
            <n-input
              v-model:value="uploadForm.projectName"
              placeholder="输入所属项目名称"
            />
          </div>
          <div>
            <div class="mb-1 text-[12.5px] font-medium text-[var(--text-secondary)]">业务标签</div>
            <n-select
              v-model:value="uploadForm.tags"
              multiple
              clearable
              :options="tagSelectOptions"
              placeholder="选择业务标签"
            />
          </div>
        </div>
      </div>

      <!-- Folder strip option -->
      <div
        v-if="uploadMode === 'folder'"
        class="flex items-center justify-between rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3.5 py-2 text-[12.5px]"
      >
        <span class="text-[var(--text-secondary)]">
          剥离所选文件夹首层目录（适合将大区目录下的多项目直接平铺导入当前层）
        </span>
        <n-switch v-model:value="stripTopLevel" size="small" />
      </div>

      <!-- Picker Dropzone -->
      <div
        class="flex cursor-pointer flex-col items-center justify-center gap-2 rounded-[12px] border border-dashed border-[var(--brand-tint-border)] bg-[var(--card-subtle-bg)] px-4 py-6 text-center transition-colors hover:bg-[var(--surface-hover)]"
        @click="uploadMode === 'files' ? filesInputRef?.click() : folderInputRef?.click()"
        @dragover.prevent
        @drop.prevent="handleDropBatch"
      >
        <UploadCloud :size="28" class="text-[var(--brand-primary)]" />
        <div class="text-[13.5px] font-medium text-[var(--text-primary)]">
          {{
            uploadMode === 'files'
              ? '点击多选或拖拽文件到此处（每批上限 50 个 / 2 GiB）'
              : '点击选择要整目录上传的文件夹'
          }}
        </div>
        <div class="text-[11.5px] text-[var(--text-muted)]">
          支持单文件上限 512 MB · 上传前可在下方核对与微调文件名
        </div>
        <input
          ref="filesInputRef"
          type="file"
          multiple
          class="hidden"
          @change="handlePickedFiles"
        />
        <input
          ref="folderInputRef"
          type="file"
          webkitdirectory
          directory
          multiple
          class="hidden"
          @change="handlePickedFiles"
        />
      </div>

      <!-- Draft File List -->
      <div
        v-if="draftFiles.length > 0"
        class="max-h-[210px] space-y-2 overflow-y-auto rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-3 aura-scroll"
      >
        <div class="flex items-center justify-between text-[12px] text-[var(--text-muted)]">
          <span>待上传清单（{{ draftFiles.length }} 项）</span>
          <button
            type="button"
            class="cursor-pointer text-[var(--status-danger-text)] hover:underline"
            @click="draftFiles = []"
          >
            清空清单
          </button>
        </div>

        <div
          v-for="item in draftFiles"
          :key="item.id"
          class="flex items-center gap-2 rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-bg)] px-2.5 py-1.5 text-[12.5px]"
        >
          <span
            v-if="uploadMode === 'folder'"
            class="max-w-[160px] shrink-0 truncate font-mono text-[11px] text-[var(--text-muted)]"
            :title="item.relativePath"
          >
            {{ item.relativePath }}
          </span>
          <n-input
            v-model:value="item.baseName"
            size="tiny"
            placeholder="文件名"
            class="flex-1"
          />
          <span v-if="item.ext" class="shrink-0 font-mono text-[11.5px] text-[var(--text-muted)]">
            .{{ item.ext }}
          </span>
          <span class="w-[68px] shrink-0 text-right text-[11.5px] text-[var(--text-muted)] tabular-nums">
            {{ formatFileSize(item.size) }}
          </span>
          <n-button
            size="tiny"
            quaternary
            type="error"
            class="no-lift"
            aria-label="移除该文件"
            @click="removeDraftFile(item.id)"
          >
            <template #icon>
              <Trash2 :size="13" />
            </template>
          </n-button>
        </div>
      </div>

      <!-- Remark -->
      <div>
        <div class="mb-1 text-[12.5px] font-medium text-[var(--text-secondary)]">备注</div>
        <n-input
          v-model:value="uploadForm.remark"
          type="textarea"
          :rows="2"
          maxlength="1000"
          placeholder="填写规范批次说明（可选）"
        />
      </div>

      <!-- Simulated Per-Item Upload Result List -->
      <div
        v-if="uploadResults && uploadResults.length > 0"
        class="space-y-2.5 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-3.5"
      >
        <div class="flex flex-wrap items-center justify-between gap-2 text-[12.5px]">
          <span class="font-semibold text-[var(--text-primary)]">逐项上传校验结果</span>
          <span class="text-[var(--text-secondary)]">
            成功 {{ uploadSummaryStats.ok }} · 跳过 {{ uploadSummaryStats.skipped }} · 失败
            {{ uploadSummaryStats.err }}
          </span>
        </div>
        <n-progress
          type="line"
          :percentage="100"
          :status="uploadSummaryStats.err > 0 ? 'warning' : 'success'"
          :show-indicator="false"
          :height="6"
        />
        <div class="max-h-[150px] space-y-1.5 overflow-y-auto aura-scroll">
          <div
            v-for="(res, idx) in uploadResults"
            :key="`${res.fileName}-${idx}`"
            class="flex items-center justify-between gap-2 rounded-[7px] border border-[var(--border-hairline)] bg-[var(--card-bg)] px-2.5 py-1.5 text-[12px]"
          >
            <div class="min-w-0 flex-1">
              <div class="truncate font-medium text-[var(--text-primary)]">{{ res.fileName }}</div>
              <div class="truncate text-[11px] text-[var(--text-muted)]">{{ res.message }}</div>
            </div>
            <n-tag
              size="tiny"
              :bordered="false"
              :type="res.code === 200 ? (res.skipped ? 'warning' : 'success') : 'error'"
            >
              {{ res.code === 200 ? (res.skipped ? '已跳过' : '成功') : '失败' }}
            </n-tag>
          </div>
        </div>
      </div>
    </div>

    <template #footer>
      <div class="flex items-center justify-end gap-2.5">
        <n-button :disabled="uploading" @click="emit('update:uploadOpen', false)">
          {{ uploadResults ? '完成并关闭' : '取消' }}
        </n-button>
        <n-button
          type="primary"
          :loading="uploading"
          :disabled="!draftFiles.length"
          @click="handleSubmitUpload"
        >
          开始上传 ({{ draftFiles.length }})
        </n-button>
      </div>
    </template>
  </n-modal>

  <!-- 3. 编辑标签弹窗（服务文件 / 目录 / 版本） -->
  <n-modal
    :show="tagModalOpen"
    preset="card"
    title="编辑业务标签"
    style="width: 480px; max-width: 92vw"
    :mask-closable="false"
    @update:show="(v) => emit('update:tagModalOpen', v)"
  >
    <div v-if="tagTarget" class="space-y-4">
      <div
        class="flex items-center justify-between gap-2 rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3 py-2"
      >
        <span class="truncate text-[13px] font-medium text-[var(--text-primary)]">
          {{ tagTarget.targetName }}
        </span>
        <n-tag size="small" :bordered="false" type="primary">
          {{
            tagTarget.targetType === 'folder'
              ? '目录标签'
              : tagTarget.targetType === 'version'
                ? '版本标签'
                : '文件标签'
          }}
        </n-tag>
      </div>

      <n-alert
        v-if="tagTarget.targetType === 'folder'"
        type="warning"
        :show-icon="true"
        :bordered="false"
      >
        注意：目录标签更新将向所有子孙目录及文件级联覆盖。
      </n-alert>

      <n-alert
        v-else-if="tagTarget.targetType === 'file'"
        type="info"
        :show-icon="true"
        :bordered="false"
      >
        文件标签将优先写入当前生效版本，缺少生效版本时回退至主记录。
      </n-alert>

      <n-form label-placement="top">
        <n-form-item label="业务类型标签（sys_business_type，支持多选与清空）">
          <n-select
            v-model:value="editTagValues"
            multiple
            clearable
            :options="tagSelectOptions"
            placeholder="请选择业务标签（留空提交将清空所有标签）"
          />
        </n-form-item>
      </n-form>
    </div>

    <template #footer>
      <div class="flex items-center justify-end gap-2.5">
        <n-button :disabled="savingTags" @click="emit('update:tagModalOpen', false)">取消</n-button>
        <n-button type="primary" :loading="savingTags" @click="handleSubmitTags">保存标签</n-button>
      </div>
    </template>
  </n-modal>

  <!-- 4. 移动路径弹窗（基于 dirTree 结构） -->
  <n-modal
    :show="moveModalOpen"
    preset="card"
    title="移动路径"
    style="width: 540px; max-width: 92vw"
    :mask-closable="false"
    @update:show="(v) => emit('update:moveModalOpen', v)"
  >
    <div v-if="moveTarget" class="space-y-3.5">
      <div
        class="space-y-1.5 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-3 text-[12.5px]"
      >
        <div class="font-medium text-[var(--text-primary)]">
          目标文件：{{ getRowDisplayName(moveTarget) }}
        </div>
        <div class="text-[var(--text-muted)]">
          当前路径：<span class="font-mono text-[var(--text-secondary)]">{{ moveTarget.currentPath }}</span>
        </div>
      </div>

      <n-input
        v-model:value="dirFilterPattern"
        clearable
        placeholder="输入关键词快速筛选目录树..."
      >
        <template #prefix>
          <Search :size="14" class="text-[var(--text-muted)]" />
        </template>
      </n-input>

      <div
        class="max-h-[260px] overflow-y-auto rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-2 aura-scroll"
      >
        <n-tree
          block-line
          expand-on-click
          default-expand-all
          selectable
          :data="dirTreeOptions"
          :pattern="dirFilterPattern"
          :show-irrelevant-nodes="false"
          :selected-keys="selectedMovePath ? [selectedMovePath] : []"
          @update:selected-keys="handleSelectTreeKeys"
        />
      </div>

      <div
        class="flex flex-wrap items-center justify-between gap-2 rounded-[8px] border border-[var(--brand-tint-border)] bg-[var(--brand-tint-bg)]/50 px-3 py-2 text-[12.5px]"
      >
        <span class="text-[var(--text-secondary)]">
          已选目标路径：
          <strong class="font-mono text-[var(--text-primary)]">{{ selectedMovePath || '未选择' }}</strong>
        </span>
        <span v-if="selectedDirInfo?.projectName" class="text-[11.5px] text-[var(--brand-primary)]">
          {{ selectedDirInfo.projectName }}
        </span>
      </div>
    </div>

    <template #footer>
      <div class="flex items-center justify-end gap-2.5">
        <n-button :disabled="movingPath" @click="emit('update:moveModalOpen', false)">取消</n-button>
        <n-button
          type="primary"
          :loading="movingPath"
          :disabled="!selectedMovePath || selectedMovePath === normalizeDirPath(moveTarget?.currentPath || '')"
          @click="handleSubmitMove"
        >
          确认移动
        </n-button>
      </div>
    </template>
  </n-modal>

  <!-- 5. 作废申请弹窗（无直接作废入口，仅提交申请） -->
  <n-modal
    :show="invalidModalOpen"
    preset="card"
    :title="invalidTarget?.targetType === 'version' ? '版本作废审核申请' : '文件作废审核申请'"
    style="width: 500px; max-width: 92vw"
    :mask-closable="false"
    @update:show="(v) => emit('update:invalidModalOpen', v)"
  >
    <div v-if="invalidTarget" class="space-y-4">
      <n-alert type="warning" :show-icon="true" :bordered="false">
        <template #icon>
          <AlertTriangle :size="16" />
        </template>
        作废操作需经审批中心审核通过后生效；提交后在审批完成前请勿重复发起申请。
      </n-alert>

      <div
        class="grid grid-cols-1 gap-2 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-3.5 text-[12.5px]"
      >
        <div class="flex items-center justify-between gap-2">
          <span class="text-[var(--text-muted)]">目标文件</span>
          <span class="font-medium text-[var(--text-primary)]">{{ invalidTarget.fileName }}</span>
        </div>
        <div class="flex items-center justify-between gap-2">
          <span class="text-[var(--text-muted)]">所属项目</span>
          <span class="text-[var(--text-secondary)]">{{ invalidTarget.projectName || '--' }}</span>
        </div>
        <div class="flex items-center justify-between gap-2">
          <span class="text-[var(--text-muted)]">申请范围</span>
          <n-tag size="tiny" :bordered="false" type="warning">
            {{ invalidTarget.versionNumber }}
          </n-tag>
        </div>
      </div>

      <n-form label-placement="top" class="space-y-1">
        <n-form-item label="审核人员" required>
          <n-select
            v-model:value="invalidForm.auditUserId"
            filterable
            :options="auditUserOptions"
            placeholder="请选择审批人"
          />
        </n-form-item>

        <n-form-item label="申请原因">
          <n-input
            v-model:value="invalidForm.applyReason"
            type="textarea"
            :rows="3"
            maxlength="1000"
            show-count
            placeholder="填写作废理由或替代版本说明（可选）"
          />
        </n-form-item>
      </n-form>
    </div>

    <template #footer>
      <div class="flex items-center justify-end gap-2.5">
        <n-button :disabled="submittingInvalid" @click="emit('update:invalidModalOpen', false)">
          取消
        </n-button>
        <n-button
          type="warning"
          :loading="submittingInvalid"
          :disabled="!invalidForm.auditUserId"
          @click="handleSubmitInvalid"
        >
          提交作废申请
        </n-button>
      </div>
    </template>
  </n-modal>
</template>
