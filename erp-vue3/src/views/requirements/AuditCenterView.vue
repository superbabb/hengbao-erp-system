<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { NAlert, NButton, NCard, NCheckboxGroup, NCheckbox, NInput, NModal, NSelect, NTabs, NTabPane } from 'naive-ui'
import { workflow, type ArchivePayload, type NamedFile } from '@/api/workflow'
import { createManageHandlers, downloadFileResponse } from '@/api/requirements'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/dateTime'
import { getRowDisplayName, type BusinessTagOption, type DirTreeNode, type RequirementFileRow } from './manage.types'
import WorkflowTable from './WorkflowTable.vue'
import FileAuditPanel from './FileAuditPanel.vue'
import { useWorkflowActions, useWorkflowPage } from './workflowTable'

type Mode = 'approve' | 'reject' | 'archive' | 'assign'
const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const { busy, message, run } = useWorkflowActions()
const files = createManageHandlers(() => {})
const canList = computed(() => auth.hasPermission('system:file:audit:center'))
const canReview = computed(() => auth.hasPermission('system:file:check:audit'))
const canListInvalid = computed(() => auth.hasPermission('system:file:audit:list'))
const tab = ref('pending')
const tabs = [{ name: 'pending', label: '待审核' }, { name: 'checked', label: '已审核' },
  { name: 'toAssign', label: '待派到组' }, { name: 'assigned', label: '已派到组' }]
const fileName = ref('')
const projectName = ref('')
const { rows, pagination, loading, load } = useWorkflowPage((pageNum, pageSize) =>
  canList.value ? workflow.auditCenter({ pageNum, pageSize, auditTab: tab.value, fileName: fileName.value.trim(), projectName: projectName.value.trim() })
    : Promise.resolve({ rows: [], total: 0 }))
watch(() => route.query.tab, (value) => {
  tab.value = ((value === 'invalid' || !canList.value) && canListInvalid.value) ? 'invalid'
    : tabs.find((item) => item.name === value)?.name || 'pending'
}, { immediate: true })
watch(tab, (value) => { if (value !== 'invalid') void load(1) }, { immediate: true })

const columns = computed(() => [
  { title: '需求表', text: getRowDisplayName, minWidth: '220px' },
  { title: '项目', text: (row: RequirementFileRow) => row.projectName, minWidth: '140px' },
  { title: '编号', text: (row: RequirementFileRow) => row.reqCode, nowrap: true, mono: true },
  { title: '提交人', text: (row: RequirementFileRow) => row.createByNickName || row.createBy, nowrap: true },
  ...(tab.value === 'assigned' ? [{
    title: '派发时间', text: (row: RequirementFileRow) => formatDateTime(row.assignTime), nowrap: true, mono: true,
  }] : []),
])
const mode = ref<Mode>('approve')
const target = ref<RequirementFileRow>()
const show = ref(false)
const title = computed(() => ({ approve: '审核通过', reject: '审核驳回', archive: '归档需求', assign: '派到组' })[mode.value])
const dest = ref<string | null>(null)
const project = ref('')
const remark = ref('')
const tags = ref<string[]>([])
const merge = ref<string | null>(null)
const tagOptions = ref<BusinessTagOption[]>([])
const dirs = ref<DirTreeNode[]>([])
const candidates = ref<NamedFile[]>([])
const groups = ref<string[]>([])
const requirementText = ref('')
const folderOptions = computed(() => dirs.value.filter((row) => row.currentPath && row.currentPath !== '/')
  .map((row) => ({ label: row.currentPath, value: row.fileId })))
const mergeOptions = computed(() => candidates.value.filter((row) => row.fileId !== target.value?.fileId)
  .map((row) => ({ label: row.currentVersionOriginalName || row.originalName || row.fileName || row.fileId, value: row.fileId })))

async function selectFolder(value: string | null) {
  dest.value = value
  merge.value = null
  candidates.value = []
  if (value) await run(async () => { candidates.value = await workflow.mergeTargets(value) ?? [] })
}

async function begin(row: RequirementFileRow, action: Mode) {
  target.value = row
  mode.value = action
  remark.value = ''
  project.value = row.projectName || ''
  tags.value = [...(row.tags ?? [])]
  dest.value = null
  merge.value = null
  candidates.value = []
  groups.value = []
  requirementText.value = ''
  show.value = true
  if (action === 'archive' || action === 'approve') {
    await run(async () => {
      const [folders, labels, match] = await Promise.all([
        auth.hasPermission('system:file:list') ? files.fetchDirTree() : Promise.resolve([]),
        files.fetchBusinessTags(), workflow.matchArchive(row.fileId),
      ])
      dirs.value = folders
      tagOptions.value = labels
      if (!match?.matched) return
      const matchedDir = folders.find((folder) => folder.fileId === match.targetDirId ||
        folder.currentPath?.replace(/\/+$/, '') === match.targetPath?.replace(/\/+$/, ''))
      if (matchedDir) {
        dest.value = matchedDir.fileId
        candidates.value = await workflow.mergeTargets(matchedDir.fileId) ?? []
        if (match.canMerge !== false && candidates.value.some((candidate) => candidate.fileId === match.fileId)) {
          merge.value = match.fileId ?? null
        }
      }
      project.value = match.projectName || project.value
      if (match.tags?.length) tags.value = match.tags
    })
  }
}

async function save() {
  const row = target.value
  if (!row || !canReview.value) return
  const note = remark.value.trim()
  const action = mode.value
  const payload: ArchivePayload = { fileId: row.fileId, remark: note }
  if (action === 'reject' && !note) return message.warning('请填写驳回原因')
  if (action === 'approve' || action === 'archive') {
    if (merge.value) payload.mergeIntoFileId = merge.value
    else {
      const path = dirs.value.find((item) => item.fileId === dest.value)?.currentPath
      if (!path || !project.value.trim() || !tags.value.length) return message.warning('请选择归档目录、项目和业务标签')
      Object.assign(payload, { targetPath: path, projectName: project.value.trim(), tags: tags.value })
    }
  }
  const requirements = requirementText.value.split(/\r?\n/).map((line) => line.trim()).filter(Boolean)
  if (action === 'assign' && !groups.value.length) return message.warning('请至少选择一个组')
  if (action === 'assign' && groups.value.includes('system') && !requirements.length) return message.warning('请填写开发需求')
  if (await run(async () => {
    if (action === 'assign') await workflow.assignGroup({ fileId: row.fileId, groupCodes: groups.value, remark: note,
      requirementList: groups.value.includes('system') ? requirements : [] })
    else if (action === 'archive') await workflow.archive(payload)
    else await workflow.check({ ...payload, checkResult: action === 'reject' ? '2' : '1' })
  }, '操作成功')) {
    show.value = false
    await load()
  }
}
</script>

<template>
  <div class="space-y-4">
    <n-alert v-if="!canList && canListInvalid" type="info">当前账号仅可查看作废审核。</n-alert>
    <n-tabs v-model:value="tab" type="line">
      <template v-if="canList"><n-tab-pane v-for="item in tabs" :key="item.name" :name="item.name" :tab="item.label" /></template>
      <n-tab-pane v-if="canListInvalid" name="invalid" tab="作废审核" />
    </n-tabs>
    <FileAuditPanel v-if="tab === 'invalid' && canListInvalid" />
    <WorkflowTable v-else-if="canList" :rows="rows" :columns="columns" :row-key="row => row.fileId" :pagination="pagination" :loading="loading">
      <template #toolbar>
        <n-input v-model:value="fileName" class="!w-48" placeholder="需求表名称" aria-label="需求表名称" @keyup.enter="load(1)" />
        <n-input v-model:value="projectName" class="!w-48" placeholder="项目名称" aria-label="项目名称" @keyup.enter="load(1)" />
        <n-button @click="load(1)">查询</n-button>
      </template>
      <template #actions="{ row }">
        <template v-if="canReview && tab === 'pending'">
          <n-button size="small" :disabled="busy" @click="begin(row, 'approve')">通过</n-button>
          <n-button size="small" :disabled="busy" @click="begin(row, 'reject')">驳回</n-button>
        </template>
        <n-button v-if="canReview && tab === 'checked' && (row.latestVersionAuditStatus || row.auditStatus) === '30'"
          size="small" :disabled="busy" @click="begin(row, 'archive')">归档</n-button>
        <n-button v-if="canReview && (tab === 'toAssign' || tab === 'assigned')" size="small" :disabled="busy" @click="begin(row, 'assign')">派到组</n-button>
        <n-button v-if="canReview && (tab === 'toAssign' || tab === 'assigned')" size="small" secondary type="primary" :disabled="busy"
          @click="router.push({ path: '/aux/assignpublish', query: { fileId: row.fileId, fileName: getRowDisplayName(row) } })">单派单页</n-button>
        <n-button v-if="auth.hasPermission('system:file:download')" size="small" :disabled="busy"
          @click="run(() => downloadFileResponse('/download/' + encodeURIComponent(row.fileId), getRowDisplayName(row)))">下载</n-button>
      </template>
    </WorkflowTable>
    <n-modal v-model:show="show" :mask-closable="!busy">
      <n-card class="!w-[min(680px,95vw)]" :title="title" closable @close="!busy && (show = false)">
        <div class="space-y-3">
          <p v-if="target">{{ getRowDisplayName(target) }}</p>
          <template v-if="mode === 'approve' || mode === 'archive'">
            <n-select :value="dest" clearable filterable placeholder="选择归档目录" aria-label="归档目录" :options="folderOptions" :disabled="busy" @update:value="selectFolder" />
            <n-select v-if="dest" v-model:value="merge" clearable filterable placeholder="并入已有需求（可选）" aria-label="并入已有需求" :options="mergeOptions" />
            <template v-if="!merge">
              <n-input v-model:value="project" placeholder="项目名称" aria-label="项目名称" />
              <n-select v-model:value="tags" multiple :options="tagOptions" placeholder="业务标签" aria-label="业务标签" />
            </template>
          </template>
          <template v-if="mode === 'assign'">
            <n-checkbox-group v-model:value="groups" class="flex gap-3">
              <n-checkbox value="data">数据组</n-checkbox>
              <n-checkbox value="system">系统组</n-checkbox>
              <n-checkbox value="industrial">工业化组</n-checkbox>
            </n-checkbox-group>
            <n-input v-if="groups.includes('system')" v-model:value="requirementText" type="textarea" placeholder="开发需求，每行一条" aria-label="开发需求" />
          </template>
          <n-input v-model:value="remark" type="textarea" placeholder="备注" aria-label="备注" />
        </div>
        <template #footer><n-button type="primary" :loading="busy" @click="save">确认</n-button></template>
      </n-card>
    </n-modal>
  </div>
</template>
