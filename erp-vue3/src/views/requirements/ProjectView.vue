<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { NButton, NCard, NInput, NModal } from 'naive-ui'
import { workflow, type ProjectRow, type NamedFile } from '@/api/workflow'
import { downloadFileResponse } from '@/api/requirements'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/dateTime'
import WorkflowTable from './WorkflowTable.vue'
import { useWorkflowActions, useWorkflowPage } from './workflowTable'

const auth = useAuthStore()
const name = ref('')
const { busy, run } = useWorkflowActions()
const { rows, pagination, loading, load } = useWorkflowPage((pageNum, pageSize) =>
  workflow.projects({ pageNum, pageSize, projectName: name.value.trim() }))
onMounted(() => load())
const statusText: Record<string, string> = { '10': '待审核', '20': '已驳回', '30': '审核通过', '40': '已归档', '50': '开发中', '60': '已完成' }
const columns = [
  { title: '项目名称', text: (row: ProjectRow) => row.projectName },
  { title: '状态', text: (row: ProjectRow) => statusText[row.projectStatus || ''] },
  { title: '需求表', text: (row: ProjectRow) => row.fileCount },
  { title: '任务', text: (row: ProjectRow) => row.taskCount },
  { title: '最近派发', text: (row: ProjectRow) => formatDateTime(row.lastAssignTime) },
]
const selected = ref<ProjectRow>()
const progress = ref<ProjectRow>()
const files = ref<NamedFile[]>([])
const open = ref(false)
async function inspect(row: ProjectRow) {
  await run(async () => {
    const [items, status] = await Promise.all([workflow.projectFiles(row.projectId), workflow.projectStatus(row.projectId)])
    selected.value = row
    files.value = items ?? []
    progress.value = status
    open.value = true
  })
}
</script>

<template>
  <div class="space-y-4">
    <WorkflowTable :rows="rows" :columns="columns" :row-key="row => row.projectId" :pagination="pagination" :loading="loading">
      <template #toolbar>
        <n-input v-model:value="name" class="!w-56" placeholder="项目名称" aria-label="项目名称" @keyup.enter="load(1)" />
        <n-button @click="load(1)">查询</n-button>
      </template>
      <template v-if="auth.hasPermission('system:file:assign:staff')" #actions="{ row }">
        <n-button size="small" :disabled="busy" @click="inspect(row)">需求与进度</n-button>
      </template>
    </WorkflowTable>
    <n-modal v-model:show="open">
      <n-card class="!w-[min(760px,95vw)]" :title="selected?.projectName || '项目详情'" closable @close="open = false">
        <p v-if="progress" class="mb-3">已完成 {{ progress.doneCount ?? 0 }} / {{ progress.fileCount ?? 0 }}</p>
        <WorkflowTable :rows="files" :row-key="row => row.fileId" :columns="[
          {title:'需求表', text: row => row.fileName},
          {title:'编号', text: row => row.reqCode},
          {title:'状态', text: row => statusText[row.auditStatus || '']},
        ]">
          <template v-if="auth.hasPermission('system:file:download')" #actions="{ row }">
            <n-button size="small" :disabled="busy || (row.auditStatus || '') < '40'"
              @click="run(() => downloadFileResponse('/download/' + encodeURIComponent(row.fileId), row.fileName || '需求表'))">下载</n-button>
          </template>
        </WorkflowTable>
      </n-card>
    </n-modal>
  </div>
</template>
