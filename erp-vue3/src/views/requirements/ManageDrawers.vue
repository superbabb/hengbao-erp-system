<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import {
  Clock,
  Download,
  FileText,
  History,
  Lock,
  Plus,
  Tag,
  Trash2,
  Unlock,
  UploadCloud,
  X,
} from 'lucide-vue-next'
import {
  NAlert,
  NButton,
  NDrawer,
  NDrawerContent,
  NEmpty,
  NForm,
  NFormItem,
  NInput,
  NModal,
  NPopconfirm,
  NSelect,
  NSkeleton,
  NTag,
  NTimeline,
  NTimelineItem,
  NTooltip,
  useMessage,
  type SelectOption,
} from 'naive-ui'
import {
  AUDIT_STATUS_META,
  formatDateTime,
  formatFileSize,
  getRowDisplayName,
  isArchivedLocked,
  resolveTagLabels,
  type BusinessTagOption,
  type ManagePermissions,
  type MergedTimelineEntry,
  type RequirementFileRow,
  type RequirementVersionItem,
  type UploadVersionPayload,
  type UploadVersionResult,
} from './manage.types'

const props = defineProps<{
  versionOpen: boolean
  file: RequirementFileRow | null
  versions: RequirementVersionItem[]
  versionLoading: boolean
  permissions: ManagePermissions & { canRestoreVersion: boolean }
  businessTags: BusinessTagOption[]
  currentUsername?: string
  timelineOpen: boolean
  timelineFile: RequirementFileRow | null
  timelineEntries: MergedTimelineEntry[]
  timelineLoading: boolean
  onUploadVersion: (payload: UploadVersionPayload) => Promise<UploadVersionResult>
}>()

const emit = defineEmits<{
  'update:versionOpen': [val: boolean]
  'update:timelineOpen': [val: boolean]
  'download-version': [version: RequirementVersionItem]
  'edit-version-tags': [version: RequirementVersionItem]
  'invalid-version': [version: RequirementVersionItem]
  'restore-version': [version: RequirementVersionItem]
  'delete-version': [version: RequirementVersionItem]
  'version-uploaded': []
}>()

const message = useMessage()

const uploadModalOpen = ref(false)
const uploadingVersion = ref(false)
const pickedFile = ref<File | null>(null)
const versionDesc = ref('')
const versionTags = ref<string[]>([])
const fileInputRef = ref<HTMLInputElement | null>(null)

const tagSelectOptions = computed<SelectOption[]>(() =>
  props.businessTags.map((t) => ({ label: t.label, value: t.value })),
)

const fileDisplayName = computed(() => (props.file ? getRowDisplayName(props.file) : ''))

const lockedByArchive = computed(() =>
  isArchivedLocked(props.file, props.permissions.isAdmin),
)

const canSubmitNewVersion = computed(() => {
  if (!props.permissions.canUploadVersion || !props.file) return false
  if (props.file.deleteFlag === '1') return false
  if (props.file.hasPendingVersion === '1') return false
  if (!lockedByArchive.value) return true
  return Boolean(props.currentUsername && props.file.createBy === props.currentUsername)
})

const uploadVersionDisabledReason = computed(() => {
  if (!props.file) return ''
  if (props.file.deleteFlag === '1') return '已作废文件不可上传新版本'
  if (props.file.hasPendingVersion === '1') return '当前已有待审核的新版本，请等待审核完成后再提交'
  if (lockedByArchive.value && !canSubmitNewVersion.value) {
    return '已归档需求仅原上传人或管理员可提交新版本'
  }
  return ''
})

watch(
  () => props.versionOpen,
  (open) => {
    if (!open) {
      uploadModalOpen.value = false
      resetUploadDraft()
    }
  },
)

function resetUploadDraft() {
  pickedFile.value = null
  versionDesc.value = ''
  versionTags.value = []
  if (fileInputRef.value) {
    fileInputRef.value.value = ''
  }
}

function openUploadVersionModal() {
  if (!canSubmitNewVersion.value) return
  const currentVer = props.versions.find((v) => v.isCurrent === '1')
  versionTags.value = currentVer?.tags ? [...currentVer.tags] : [...(props.file?.tags || [])]
  pickedFile.value = null
  versionDesc.value = ''
  uploadModalOpen.value = true
}

function handleFileInputChange(e: Event) {
  const input = e.target as HTMLInputElement
  const f = input.files?.[0] || null
  pickedFile.value = f
}

function handleDropFile(e: DragEvent) {
  const f = e.dataTransfer?.files?.[0] || null
  if (f) {
    pickedFile.value = f
  }
}

async function submitNewVersion() {
  if (!props.file) return
  if (!pickedFile.value) {
    message.warning('请先选择要上传的新版本文件')
    return
  }
  if (uploadingVersion.value) return
  uploadingVersion.value = true
  try {
    const res = await props.onUploadVersion({
      fileId: props.file.fileId,
      file: pickedFile.value,
      versionDesc: versionDesc.value,
      tags: [...versionTags.value],
    })
    if (res.requireAudit) {
      message.info(res.message || `已提交新版本 V${res.versionNumber}，进入审核队列`)
    } else {
      message.success(res.message || `新版本 V${res.versionNumber} 已生效`)
    }
    uploadModalOpen.value = false
    resetUploadDraft()
    emit('version-uploaded')
  } catch (err) {
    message.error(err instanceof Error ? err.message : '上传新版本失败')
  } finally {
    uploadingVersion.value = false
  }
}

function timelineItemType(tone: MergedTimelineEntry['tone']) {
  if (tone === 'success') return 'success'
  if (tone === 'error') return 'error'
  if (tone === 'warning') return 'warning'
  return 'info'
}
</script>

<template>
  <!-- 1. 版本管理抽屉 -->
  <n-drawer
    :show="versionOpen"
    :width="640"
    style="max-width: 94vw"
    placement="right"
    @update:show="(v) => emit('update:versionOpen', v)"
  >
    <n-drawer-content closable>
      <template #header>
        <div class="flex flex-wrap items-center justify-between gap-3 pr-5">
          <div class="min-w-0 space-y-1">
            <div class="flex flex-wrap items-center gap-2">
              <span class="truncate text-[15.5px] font-semibold text-[var(--text-primary)]">
                {{ fileDisplayName || '版本管理' }}
              </span>
              <n-tag v-if="file?.reqCode" size="small" :bordered="false" type="primary">
                <span class="font-mono">{{ file.reqCode }}</span>
              </n-tag>
            </div>
            <div class="flex flex-wrap items-center gap-2 text-[12px] text-[var(--text-muted)]">
              <span>共 {{ versions.length }} 个版本记录</span>
              <span v-if="file?.projectName">· {{ file.projectName }}</span>
            </div>
          </div>

          <n-tooltip v-if="permissions.canUploadVersion" :disabled="!uploadVersionDisabledReason">
            <template #trigger>
              <span>
                <n-button
                  size="small"
                  type="primary"
                  :disabled="!canSubmitNewVersion"
                  @click="openUploadVersionModal"
                >
                  <template #icon>
                    <Plus :size="14" />
                  </template>
                  上传新版本
                </n-button>
              </span>
            </template>
            {{ uploadVersionDisabledReason }}
          </n-tooltip>
        </div>
      </template>

      <div class="space-y-3.5">
        <n-alert type="info" :show-icon="true" :bordered="false">
          为确保下载路径与归档记录一致，当前版本由审核归档流程自动切换，暂不开放手动「设为当前版本」。
        </n-alert>

        <!-- Loading -->
        <div v-if="versionLoading" class="space-y-3">
          <div
            v-for="n in 3"
            :key="n"
            class="rounded-[12px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-4"
          >
            <n-skeleton text style="width: 46%" />
            <n-skeleton text :repeat="2" style="margin-top: 8px" />
          </div>
        </div>

        <!-- Empty -->
        <div
          v-else-if="versions.length === 0"
          class="rounded-[12px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] py-10"
        >
          <n-empty description="暂无版本记录" />
        </div>

        <!-- Version Cards -->
        <div v-else class="space-y-3">
          <article
            v-for="ver in versions"
            :key="ver.versionId"
            class="rounded-[12px] border p-4 transition-colors"
            :class="[
              ver.isCurrent === '1'
                ? 'border-[var(--brand-tint-border)] bg-[var(--brand-tint-bg)]/45'
                : 'border-[var(--border-hairline)] bg-[var(--card-subtle-bg)]',
              ver.deleteFlag === '1' ? 'opacity-70' : '',
            ]"
          >
            <div class="flex flex-wrap items-start justify-between gap-2.5">
              <div class="flex flex-wrap items-center gap-1.5">
                <span
                  class="inline-flex items-center rounded-[6px] bg-[var(--card-bg)] px-2 py-0.5 font-mono text-[12px] font-semibold text-[var(--brand-primary)] border border-[var(--border-hairline)]"
                >
                  v{{ ver.versionNumber }}
                </span>

                <n-tag v-if="ver.isCurrent === '1'" size="small" type="success" :bordered="false">
                  生效版本
                </n-tag>

                <n-tag
                  v-if="ver.auditStatus && AUDIT_STATUS_META[ver.auditStatus]"
                  size="small"
                  :type="AUDIT_STATUS_META[ver.auditStatus].type"
                  :bordered="false"
                >
                  {{ AUDIT_STATUS_META[ver.auditStatus].label }}
                </n-tag>

                <n-tag v-if="ver.deleteFlag === '1'" size="small" type="error" :bordered="false">
                  已作废
                </n-tag>

                <n-tag v-if="ver.hasPendingAudit === '1'" size="small" type="warning" :bordered="false">
                  作废待审
                </n-tag>
              </div>

              <!-- Version Row Actions -->
              <div class="flex flex-wrap items-center gap-1">
                <n-button
                  v-if="permissions.canDownload"
                  size="tiny"
                  secondary
                  type="primary"
                  :disabled="ver.deleteFlag === '1'"
                  @click="emit('download-version', ver)"
                >
                  <template #icon>
                    <Download :size="12" />
                  </template>
                  下载
                </n-button>

                <n-button
                  v-if="permissions.canTag"
                  size="tiny"
                  quaternary
                  :disabled="ver.deleteFlag === '1'"
                  @click="emit('edit-version-tags', ver)"
                >
                  <template #icon>
                    <Tag :size="12" />
                  </template>
                  标签
                </n-button>

                <n-button
                  v-if="permissions.canInvalid && ver.deleteFlag !== '1'"
                  size="tiny"
                  quaternary
                  type="warning"
                  :disabled="ver.hasPendingAudit === '1' || lockedByArchive"
                  @click="emit('invalid-version', ver)"
                >
                  <template #icon>
                    <Lock :size="12" />
                  </template>
                  作废申请
                </n-button>

                <n-popconfirm
                  v-else-if="permissions.canRestoreVersion && ver.deleteFlag === '1'"
                  positive-text="确认取消作废"
                  negative-text="保留"
                  @positive-click="emit('restore-version', ver)"
                >
                  <template #trigger>
                    <n-button size="tiny" quaternary type="success" :disabled="lockedByArchive">
                      <template #icon>
                        <Unlock :size="12" />
                      </template>
                      取消作废
                    </n-button>
                  </template>
                  确定恢复版本 v{{ ver.versionNumber }} 为有效状态吗？
                </n-popconfirm>

                <n-popconfirm
                  v-if="permissions.canRemove"
                  positive-text="确定删除"
                  negative-text="取消"
                  @positive-click="emit('delete-version', ver)"
                >
                  <template #trigger>
                    <n-button size="tiny" quaternary type="error" :disabled="lockedByArchive">
                      <template #icon>
                        <Trash2 :size="12" />
                      </template>
                      删除
                    </n-button>
                  </template>
                  确定永久删除版本 v{{ ver.versionNumber }}？（若为唯一版本，主文件条目将一并删除）
                </n-popconfirm>
              </div>
            </div>

            <div class="mt-2.5 space-y-1.5">
              <div class="flex items-start gap-2">
                <FileText :size="15" class="mt-0.5 shrink-0 text-[var(--brand-primary)]" />
                <div class="min-w-0 flex-1">
                  <div
                    class="break-all text-[13.5px] font-medium text-[var(--text-primary)]"
                    :class="ver.deleteFlag === '1' ? 'line-through opacity-75' : ''"
                  >
                    {{ ver.originalName || ver.fileName }}
                  </div>
                  <div
                    v-if="ver.versionName || (ver.originalName && ver.fileName && ver.originalName !== ver.fileName)"
                    class="mt-0.5 text-[11.5px] text-[var(--text-muted)]"
                  >
                    <span v-if="ver.versionName">{{ ver.versionName }}</span>
                    <span v-if="ver.versionName && ver.fileName"> · </span>
                    <span v-if="ver.fileName" class="font-mono">{{ ver.fileName }}</span>
                  </div>
                </div>
              </div>

              <p
                v-if="ver.versionDesc"
                class="rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-bg)] px-3 py-2 text-[12.5px] leading-relaxed text-[var(--text-secondary)]"
              >
                {{ ver.versionDesc }}
              </p>

              <!-- Tags -->
              <div v-if="ver.tags?.length" class="flex flex-wrap items-center gap-1.5 pt-0.5">
                <n-tag
                  v-for="label in resolveTagLabels(ver.tags, businessTags)"
                  :key="label"
                  size="tiny"
                  :bordered="false"
                >
                  {{ label }}
                </n-tag>
              </div>

              <!-- Meta Footer -->
              <div
                class="flex flex-wrap items-center gap-x-4 gap-y-1 border-t border-[var(--border-hairline)] pt-2 text-[11.5px] text-[var(--text-muted)]"
              >
                <span>上传人：{{ ver.createByNickName || ver.createBy || '--' }}</span>
                <span class="tabular-nums">大小：{{ formatFileSize(ver.fileSize) }}</span>
                <span class="tabular-nums">下载：{{ ver.downloadCount ?? 0 }} 次</span>
                <span class="tabular-nums">时间：{{ formatDateTime(ver.createTime) }}</span>
              </div>
            </div>
          </article>
        </div>
      </div>
    </n-drawer-content>
  </n-drawer>

  <!-- 1.1 上传新版本弹窗 -->
  <n-modal
    v-model:show="uploadModalOpen"
    preset="card"
    title="上传新版本"
    style="width: 520px; max-width: 92vw"
    :mask-closable="false"
  >
    <n-form label-placement="top" class="space-y-1">
      <n-form-item label="目标规范文件">
        <div
          class="w-full rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3 py-2 text-[13px] font-medium text-[var(--text-primary)]"
        >
          {{ fileDisplayName }}
        </div>
      </n-form-item>

      <n-form-item label="选择新版本文件" required>
        <div class="w-full space-y-2">
          <div
            class="flex cursor-pointer flex-col items-center justify-center gap-2 rounded-[10px] border border-dashed border-[var(--brand-tint-border)] bg-[var(--card-subtle-bg)] px-4 py-6 text-center transition-colors hover:bg-[var(--surface-hover)]"
            @click="fileInputRef?.click()"
            @dragover.prevent
            @drop.prevent="handleDropFile"
          >
            <UploadCloud :size="26" class="text-[var(--brand-primary)]" />
            <div class="text-[13px] font-medium text-[var(--text-primary)]">
              点击选择或拖拽文件到此处
            </div>
            <div class="text-[11.5px] text-[var(--text-muted)]">
              普通用户提交后将进入待审核（10），审核通过前沿用原生效版本
            </div>
            <input
              ref="fileInputRef"
              type="file"
              class="hidden"
              @change="handleFileInputChange"
            />
          </div>

          <div
            v-if="pickedFile"
            class="flex items-center justify-between gap-2 rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-bg)] px-3 py-2 text-[12.5px]"
          >
            <div class="flex min-w-0 items-center gap-2">
              <FileText :size="14" class="shrink-0 text-[var(--brand-primary)]" />
              <span class="truncate font-medium text-[var(--text-primary)]">{{ pickedFile.name }}</span>
              <span class="shrink-0 text-[var(--text-muted)] tabular-nums">
                ({{ formatFileSize(pickedFile.size) }})
              </span>
            </div>
            <n-button
              size="tiny"
              quaternary
              circle
              class="no-lift"
              aria-label="移除已选文件"
              @click="pickedFile = null"
            >
              <template #icon>
                <X :size="13" />
              </template>
            </n-button>
          </div>
        </div>
      </n-form-item>

      <n-form-item label="版本说明">
        <n-input
          v-model:value="versionDesc"
          type="textarea"
          :rows="3"
          maxlength="500"
          show-count
          placeholder="填写本次修订要点、接口边界或工艺参数变更说明（可选）"
        />
      </n-form-item>

      <n-form-item label="业务标签（默认继承当前生效版本，可清空）">
        <n-select
          v-model:value="versionTags"
          multiple
          clearable
          :options="tagSelectOptions"
          placeholder="选择业务标签，清空则提交空标签"
        />
      </n-form-item>
    </n-form>

    <template #footer>
      <div class="flex items-center justify-end gap-2.5">
        <n-button :disabled="uploadingVersion" @click="uploadModalOpen = false">取消</n-button>
        <n-button
          type="primary"
          :loading="uploadingVersion"
          :disabled="!pickedFile"
          @click="submitNewVersion"
        >
          确认上传新版本
        </n-button>
      </div>
    </template>
  </n-modal>

  <!-- 2. 操作记录抽屉（公开视图时间轴） -->
  <n-drawer
    :show="timelineOpen"
    :width="520"
    style="max-width: 92vw"
    placement="right"
    @update:show="(v) => emit('update:timelineOpen', v)"
  >
    <n-drawer-content closable>
      <template #header>
        <div class="min-w-0 space-y-1 pr-5">
          <div class="flex flex-wrap items-center gap-2">
            <History :size="16" class="shrink-0 text-[var(--brand-primary)]" />
            <span class="truncate text-[15.5px] font-semibold text-[var(--text-primary)]">
              操作记录时间轴
            </span>
            <n-tag size="small" :bordered="false" type="primary">公开视图</n-tag>
          </div>
          <div class="truncate text-[12px] text-[var(--text-muted)]">
            {{ timelineFile ? getRowDisplayName(timelineFile) : '' }}
            <span v-if="timelineFile?.reqCode" class="ml-1.5 font-mono">({{ timelineFile.reqCode }})</span>
          </div>
        </div>
      </template>

      <div class="space-y-4">
        <div
          class="flex items-center gap-2 rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3 py-2 text-[12px] text-[var(--text-secondary)]"
        >
          <Clock :size="14" class="shrink-0 text-[var(--brand-primary)]" />
          <span>按时间倒序合并展示审核节点（checks）与上传/归档/版本操作流水（logs）</span>
        </div>

        <div v-if="timelineLoading" class="space-y-3">
          <div
            v-for="n in 4"
            :key="n"
            class="rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-3.5"
          >
            <n-skeleton text style="width: 42%" />
            <n-skeleton text style="width: 78%; margin-top: 8px" />
          </div>
        </div>

        <div
          v-else-if="timelineEntries.length === 0"
          class="rounded-[12px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] py-12"
        >
          <n-empty description="暂无公开操作记录" />
        </div>

        <n-timeline v-else>
          <n-timeline-item
            v-for="entry in timelineEntries"
            :key="entry.id"
            :type="timelineItemType(entry.tone)"
            :time="entry.time"
          >
            <template #header>
              <div class="flex flex-wrap items-center gap-2">
                <span class="text-[13.5px] font-semibold text-[var(--text-primary)]">
                  {{ entry.title }}
                </span>
                <n-tag
                  size="tiny"
                  :bordered="false"
                  :type="entry.kind === 'check' ? 'primary' : 'default'"
                >
                  {{ entry.kind === 'check' ? '审核节点' : '操作流水' }}
                </n-tag>
              </div>
            </template>
            <div class="mt-1 space-y-1 text-[12.5px]">
              <p v-if="entry.detail" class="leading-relaxed text-[var(--text-secondary)]">
                {{ entry.detail }}
              </p>
              <div v-if="entry.operator" class="text-[11.5px] text-[var(--text-muted)]">
                操作人：{{ entry.operator }}
              </div>
            </div>
          </n-timeline-item>
        </n-timeline>
      </div>
    </n-drawer-content>
  </n-drawer>
</template>
