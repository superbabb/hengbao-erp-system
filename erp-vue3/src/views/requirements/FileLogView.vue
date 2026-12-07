<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { NButton, NCard, NInput, NModal, NPopconfirm, NSelect } from 'naive-ui'
import { workflow, type FileLog } from '@/api/workflow'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/dateTime'
import { getOperTypeLabel } from './manage.types'
import WorkflowTable from './WorkflowTable.vue'
import { useWorkflowActions, useWorkflowPage } from './workflowTable'

const auth = useAuthStore()
const { busy, run } = useWorkflowActions()
const name = ref('')
const projectName = ref('')
const user = ref<string | null>(null)
const users = ref<Array<{ label: string; value: string }>>([])
const stats = ref<Record<string, string | number>>()
const detail = ref<FileLog>()
const open = ref(false)
function filters() {
  return { fileName: name.value.trim(), projectName: projectName.value.trim(), operUserName: user.value || '' }
}
const { rows, page, pagination, loading, load } = useWorkflowPage((pageNum, pageSize) =>
  workflow.logs({ ...filters(), pageNum, pageSize }))
const columns = [
  { title: '操作', text: (row: FileLog) => getOperTypeLabel(row.operType) },
  { title: '需求表', text: (row: FileLog) => row.fileName },
  { title: '操作人', text: (row: FileLog) => row.operUserNickName || row.operUserName },
  { title: '时间', text: (row: FileLog) => formatDateTime(row.operTime) },
  { title: '备注', text: (row: FileLog) => row.remark },
]
onMounted(() => {
  void load()
  if (auth.hasPermission('system:file:list')) void run(async () => {
    users.value = (await workflow.fileUsers() ?? []).map((item) => ({
      label: item.nickName || item.userName, value: item.userName,
    }))
  })
})
async function inspect(row: FileLog) {
  await run(async () => { detail.value = await workflow.log(row.operId); open.value = true })
}
async function remove(id?: string) {
  if (await run(() => id ? workflow.deleteLogs([id]) : workflow.clearLogs(), id ? '已删除' : '已清空')) {
    stats.value = undefined
    await load(id ? page.value : 1)
  }
}
</script>

<template>
  <div class="space-y-4">
    <WorkflowTable :rows="rows" :columns="columns" :row-key="row => row.operId" :pagination="pagination" :loading="loading">
      <template #toolbar>
        <n-input v-model:value="name" class="!w-44" placeholder="需求名称" aria-label="需求名称" @keyup.enter="load(1)" />
        <n-input v-model:value="projectName" class="!w-44" placeholder="项目名称" aria-label="项目名称" @keyup.enter="load(1)" />
        <n-select v-if="users.length" v-model:value="user" class="!w-40" filterable clearable placeholder="操作人" aria-label="操作人" :options="users" />
        <n-button @click="load(1)">查询</n-button>
        <n-button v-if="auth.hasPermission('system:file:operlog:list')" :disabled="busy"
          @click="run(async () => { stats = await workflow.logStats(filters()) })">统计</n-button>
        <n-button v-if="auth.hasPermission('system:file:operlog:export')" :disabled="busy" @click="run(() => workflow.exportLogs(filters()))">导出</n-button>
        <n-popconfirm v-if="auth.hasPermission('system:file:operlog:remove')" @positive-click="remove()">
          <template #trigger><n-button type="error" :disabled="busy">清空日志</n-button></template>
          确认清空全部文件业务日志？
        </n-popconfirm>
        <span v-if="stats">共 {{ stats.total ?? 0 }} 条 · 上传 {{ stats.uploadCount ?? 0 }} · 下载 {{ stats.downloadCount ?? 0 }}</span>
      </template>
      <template #actions="{ row }">
        <n-button v-if="auth.hasPermission('system:file:operlog:query')" size="small" :disabled="busy" @click="inspect(row)">详情</n-button>
        <n-popconfirm v-if="auth.hasPermission('system:file:operlog:remove')" @positive-click="remove(row.operId)">
          <template #trigger><n-button size="small" type="error" :disabled="busy">删除</n-button></template>
          确认删除此条日志？
        </n-popconfirm>
      </template>
    </WorkflowTable>
    <n-modal v-model:show="open">
      <n-card class="!w-[min(600px,95vw)]" title="操作详情" closable @close="open = false">
        <template v-if="detail">
          <p v-for="column in columns" :key="column.title" class="mb-2">{{ column.title }} · {{ column.text(detail) || '—' }}</p>
        </template>
        <p v-else>暂无详情</p>
      </n-card>
    </n-modal>
  </div>
</template>
