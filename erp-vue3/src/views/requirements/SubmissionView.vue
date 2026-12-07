<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { NButton, NCard, NInput, NModal, NSelect } from 'naive-ui'
import { workflow, type SeriesCheck } from '@/api/workflow'
import { createManageHandlers, downloadFileResponse } from '@/api/requirements'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/dateTime'
import { getRowDisplayName, type RequirementFileRow } from './manage.types'
import WorkflowTable from './WorkflowTable.vue'
import { useWorkflowActions, useWorkflowPage, type WorkflowBadgeTone } from './workflowTable'

const auth = useAuthStore()
const route = useRoute()
const { busy, message, run } = useWorkflowActions()
const statuses = [
  { label: '全部', value: '' }, { label: '待审核', value: '10' }, { label: '已驳回', value: '20' },
  { label: '审核通过', value: '30' }, { label: '已归档', value: '40' }, { label: '开发中', value: '50' }, { label: '已完成', value: '60' },
  { label: '审核中', value: 'auditing' }, { label: '审核通过至开发中', value: 'archived' },
]
const status = ref('')
const name = ref('')
const project = ref('')
const { rows, pagination, loading, load } = useWorkflowPage((pageNum, pageSize) =>
  auth.hasPermission('system:file:req:mysubmit')
    ? workflow.submissions({ pageNum, pageSize, auditStatus: status.value || undefined, fileName: name.value.trim(), projectName: project.value.trim() })
    : Promise.resolve({ rows: [], total: 0 }))
function statusTone(row: RequirementFileRow): WorkflowBadgeTone | undefined {
  const code = row.latestVersionAuditStatus || row.auditStatus
  if (code === '10') return 'sky'
  if (code === '20') return 'rose'
  if (code === '30' || code === '40' || code === '60') return 'emerald'
  if (code === '50') return 'violet'
  return undefined
}

const columns = [
  { title: '需求表', text: getRowDisplayName, minWidth: '240px' },
  { title: '项目', text: (row: RequirementFileRow) => row.projectName || '—', minWidth: '150px' },
  {
    title: '状态',
    text: (row: RequirementFileRow) => statuses.find((option) => option.value === (row.latestVersionAuditStatus || row.auditStatus))?.label || '—',
    badgeTone: statusTone,
    width: '140px',
    nowrap: true,
  },
  { title: '提交时间', text: (row: RequirementFileRow) => formatDateTime(row.createTime), width: '185px', nowrap: true, mono: true },
]
const open = ref(false)
const target = ref<RequirementFileRow>()
const upload = ref<File>()
const fileName = ref('')
const remark = ref('')
const checked = ref<SeriesCheck>()
const checkedName = ref('')
const duplicate = computed(() => checkedName.value === fileName.value.trim() && checked.value?.duplicated)
const timeline = ref<Awaited<ReturnType<ReturnType<typeof createManageHandlers>['fetchTimeline']>>>()
const timelineTitle = ref('')
const timelineOpen = ref(false)
const files = createManageHandlers(() => {})

watch(() => route.query.status, (value) => {
  status.value = statuses.find((item) => item.value === value)?.value || ''
  void load(1)
}, { immediate: true })

function isEditable(row: RequirementFileRow) {
  return auth.hasPermission('system:file:req:edit') && ['10', '20'].includes(row.latestVersionAuditStatus || row.auditStatus)
}

function edit(row?: RequirementFileRow) {
  target.value = row
  upload.value = undefined
  fileName.value = ''
  remark.value = row?.remark || ''
  checked.value = undefined
  checkedName.value = ''
  open.value = true
}

function selectFile(event: Event) {
  upload.value = (event.target as HTMLInputElement).files?.[0]
  if (!target.value) {
    fileName.value = upload.value?.name || ''
    if (fileName.value) void precheck()
  }
}

async function precheck() {
  const candidate = fileName.value.trim()
  if (!candidate) return
  await run(async () => {
    const result = await workflow.checkSeries(candidate)
    checked.value = result
    checkedName.value = candidate
  })
}

async function save() {
  const row = target.value
  const file = upload.value
  const candidate = fileName.value.trim()
  if (row ? !isEditable(row) : !auth.hasPermission('system:file:req:submit')) return
  if (!row && (!file || !candidate)) return message.warning('请选择需求附件并填写名称')
  if (duplicate.value) return message.warning('同系列版本已存在')
  const saved = await run(async () => {
    if (row) await workflow.submitChange(row.fileId, remark.value, file)
    else if (file) await workflow.submit(file, candidate, remark.value)
  }, '提交成功')
  if (saved) {
    open.value = false
    await load(1)
  }
}

async function trace(row: RequirementFileRow) {
  await run(async () => {
    timeline.value = await files.fetchTimeline(row.fileId)
    timelineTitle.value = getRowDisplayName(row)
    timelineOpen.value = true
  })
}
</script>

<template>
  <div class="space-y-4">
    <WorkflowTable :rows="rows" :columns="columns" :row-key="row => row.fileId" :pagination="pagination" :loading="loading">
      <template #toolbar>
        <n-button v-if="auth.hasPermission('system:file:req:submit')" type="primary" @click="edit()">提交需求</n-button>
        <template v-if="auth.hasPermission('system:file:req:mysubmit')">
          <n-select v-model:value="status" class="!w-36" :options="statuses" aria-label="审核状态" @update:value="load(1)" />
          <n-input v-model:value="name" class="!w-48" placeholder="需求表名称" aria-label="需求表名称" @keyup.enter="load(1)" />
          <n-input v-model:value="project" class="!w-48" placeholder="项目名称" aria-label="项目名称" @keyup.enter="load(1)" />
          <n-button @click="load(1)">查询</n-button>
        </template>
      </template>
      <template #actions="{ row }">
        <n-button v-if="isEditable(row)" size="small" class="aura-tbl-btn aura-tbl-btn--warning" @click="edit(row)">修改</n-button>
        <n-button v-if="auth.hasPermission('system:file:list')" size="small" class="aura-tbl-btn aura-tbl-btn--neutral" :disabled="busy" @click="trace(row)">审核记录</n-button>
        <n-button v-if="auth.hasPermission('system:file:download') && row.auditStatus >= '40'" size="small" class="aura-tbl-btn aura-tbl-btn--primary" :disabled="busy"
          @click="run(() => downloadFileResponse('/download/' + encodeURIComponent(row.fileId), getRowDisplayName(row)))">下载</n-button>
      </template>
    </WorkflowTable>

    <n-modal v-model:show="open" :mask-closable="!busy">
      <n-card class="!w-[min(640px,95vw)]" :title="target ? '修改需求' : '提交需求'" closable @close="!busy && (open = false)">
        <div class="space-y-3">
          <label class="block">需求附件 <input type="file" :disabled="busy" @change="selectFile" /></label>
          <div v-if="!target" class="flex gap-2">
            <n-input v-model:value="fileName" aria-label="需求表名称" placeholder="需求表名称（含扩展名）" :disabled="busy" />
            <n-button :loading="busy" @click="precheck">检查同系列</n-button>
          </div>
          <div v-if="checkedName && checkedName === fileName.trim()">
            <p v-if="duplicate" class="text-[var(--error-color)]">同系列版本已存在</p>
            <p v-for="row in checked?.series || []" :key="row.fileId">{{ row.originalName || row.fileName }} · {{ row.auditStatusLabel }}</p>
          </div>
          <n-input v-model:value="remark" type="textarea" placeholder="备注" aria-label="备注" :disabled="busy" />
        </div>
        <template #footer><n-button type="primary" :loading="busy" :disabled="duplicate" @click="save">提交</n-button></template>
      </n-card>
    </n-modal>
    <n-modal v-model:show="timelineOpen">
      <n-card class="!w-[min(640px,95vw)]" :title="timelineTitle" closable @close="timelineOpen = false">
        <div v-for="(item, index) in timeline?.checks || []" :key="index" class="mb-2">
          {{ formatDateTime(item.checkTime) }} · {{ item.checkResult === '1' ? '审核通过' : '驳回' }} · {{ item.checkRemark }}
        </div>
        <span v-if="!timeline?.checks?.length">暂无审核记录</span>
      </n-card>
    </n-modal>
  </div>
</template>
