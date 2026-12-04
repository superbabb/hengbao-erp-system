<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { NButton, NCard, NInput, NModal, NSelect } from 'naive-ui'
import { workflow, type FileAudit } from '@/api/workflow'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/dateTime'
import WorkflowTable from './WorkflowTable.vue'
import { useWorkflowActions, useWorkflowPage } from './workflowTable'

const auth = useAuthStore()
const { busy, run, message } = useWorkflowActions()
const auditStatus = ref('0')
const fileName = ref('')
const options = [
  { label: '全部', value: '' }, { label: '待审核', value: '0' },
  { label: '已同意', value: '1' }, { label: '已驳回', value: '2' },
]
const { rows, pagination, loading, load } = useWorkflowPage((pageNum, pageSize) =>
  workflow.audits({ pageNum, pageSize, auditStatus: auditStatus.value || undefined, fileName: fileName.value.trim() }))
onMounted(() => load())
const columns = [
  { title: '需求表', text: (row: FileAudit) => row.fileName },
  { title: '申请人', text: (row: FileAudit) => row.applyUserNickName },
  { title: '申请原因', text: (row: FileAudit) => row.applyReason },
  { title: '审核状态', text: (row: FileAudit) => options.find((option) => option.value === row.auditStatus)?.label },
  { title: '申请时间', text: (row: FileAudit) => formatDateTime(row.createTime) },
]
const detail = ref<FileAudit[]>()
const review = ref<FileAudit>()
const decision = ref<'1' | '2'>('1')
const remark = ref('')
const show = ref(false)

async function inspect(row: FileAudit, byFile: boolean) {
  await run(async () => {
    const value = byFile ? await workflow.fileAudits(row.fileId) : await workflow.audit(row.auditId)
    detail.value = value ? [value] : []
    review.value = undefined
    show.value = true
  })
}

function prompt(row: FileAudit, value: '1' | '2') {
  review.value = row
  detail.value = undefined
  decision.value = value
  remark.value = ''
  show.value = true
}

async function save() {
  if (!review.value || !auth.hasPermission('system:file:audit:audit')) return
  if (decision.value === '2' && !remark.value.trim()) return message.warning('请填写驳回原因')
  const { auditId } = review.value
  if (await run(() => workflow.reviewAudit(auditId, decision.value, remark.value.trim()), '审核成功')) {
    show.value = false
    await load()
  }
}
</script>

<template>
  <WorkflowTable :rows="rows" :columns="columns" :row-key="row => row.auditId" :pagination="pagination" :loading="loading">
    <template #toolbar>
      <n-select v-model:value="auditStatus" class="!w-36" :options="options" aria-label="作废审核状态" @update:value="load(1)" />
      <n-input v-model:value="fileName" class="!w-48" placeholder="需求名称" aria-label="需求名称" @keyup.enter="load(1)" />
      <n-button @click="load(1)">查询</n-button>
    </template>
    <template #actions="{ row }">
      <template v-if="auth.hasPermission('system:file:audit:query')">
        <n-button size="small" :disabled="busy" @click="inspect(row, false)">详情</n-button>
        <n-button size="small" :disabled="busy" @click="inspect(row, true)">文件审核记录</n-button>
      </template>
      <template v-if="row.auditStatus === '0' && auth.hasPermission('system:file:audit:audit')">
        <n-button size="small" @click="prompt(row, '1')">同意</n-button>
        <n-button size="small" @click="prompt(row, '2')">驳回</n-button>
      </template>
    </template>
  </WorkflowTable>
  <n-modal v-model:show="show" :mask-closable="!busy">
    <n-card class="!w-[min(640px,95vw)]" :title="review ? (decision === '1' ? '同意作废申请' : '驳回作废申请') : '文件审核记录'"
      closable @close="!busy && (show = false)">
      <template v-if="review">
        <p class="mb-3">{{ review.fileName }} · {{ review.applyReason }}</p>
        <n-input v-model:value="remark" type="textarea" placeholder="审核意见" aria-label="审核意见" />
        <n-button class="mt-3" type="primary" :loading="busy" @click="save">确认</n-button>
      </template>
      <template v-else>
        <div v-for="item in detail" :key="item.auditId" class="mb-3">
          <p>{{ item.fileName }} · {{ formatDateTime(item.createTime) }}</p>
          <p>{{ item.applyReason }} · {{ item.auditRemark || '—' }}</p>
        </div>
        <p v-if="!detail?.length">暂无记录</p>
      </template>
    </n-card>
  </n-modal>
</template>
