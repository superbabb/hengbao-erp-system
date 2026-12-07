<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { NButton, NCard, NInput, NModal, NSelect, NTabs, NTabPane } from 'naive-ui'
import { workflow, type Assignment, type DispatchRow } from '@/api/workflow'
import { createProcessDispatchHandlers } from '@/api/processDispatch'
import { useAuthStore } from '@/stores/auth'
import { canSeeDataOverview } from '@/router/access'
import { formatDateTime } from '@/utils/dateTime'
import WorkflowTable from './WorkflowTable.vue'
import { useWorkflowActions, useWorkflowPage } from './workflowTable'

const auth = useAuthStore()
const { busy, message, run } = useWorkflowActions()
const canOverview = computed(() => auth.hasPermission('system:file:dispatch:list'))
const canData = computed(() => canSeeDataOverview(auth))
const name = ref('')
const { rows, pagination, loading, load } = useWorkflowPage((pageNum, pageSize) =>
  workflow.dispatchOverview({ pageNum, pageSize, fileName: name.value.trim() }))
const columns = [
  { title: '需求表', text: (row: DispatchRow) => row.fileName },
  { title: '项目', text: (row: DispatchRow) => row.projectName },
  { title: '编号', text: (row: DispatchRow) => row.reqCode },
  { title: '派发组数', text: (row: DispatchRow) => row.groupCount },
  { title: '最近派发', text: (row: DispatchRow) => formatDateTime(row.lastAssignTime) },
]
const dataColumns = [{ title: '需求表', text: (row: Assignment) => row.fileName || '—' },
  { title: '项目', text: (row: Assignment) => row.projectName || '—' },
  { title: '收取状态', text: (row: Assignment) => row.processStatus === '2' ? '已收取' : '待收取' },
  { title: '完成时间', text: (row: Assignment) => row.devFinishTime ? formatDateTime(row.devFinishTime) : '—' }]
const tab = ref(canOverview.value ? 'overview' : 'data')
const done = ref<'0' | '1'>('0')
const dataRows = ref<Assignment[]>([])
const selected = ref<DispatchRow>()
const details = ref<Assignment[]>([])
const lines = computed(() => details.value.filter((line) => line.assignLevel !== 'staff'))
const assignments = computed(() => details.value.filter((line) => actionFor(line)))
const stateLabels: Record<string, string> = { idle: '待派人', running: '进行中', done: '已完成', closed: '已关闭' }
const show = ref(false)
const editLine = ref<Assignment>()
const operation = ref<'close' | 'reassign'>('reassign')
const remark = ref('')
const newUser = ref<string | null>(null)
const users = ref<Array<{ label: string; value: string }>>([])
const staff = createProcessDispatchHandlers(() => {}).fetchDevUsers

onMounted(() => { if (canOverview.value) void load(); else if (canData.value) void loadData() })
async function loadData() {
  await run(async () => { dataRows.value = await workflow.dataLines(done.value) ?? [] })
}
async function inspect(row: DispatchRow) {
  await run(async () => {
    const includeStaff = auth.hasPermission('system:file:list') && auth.hasPermission('system:file:assign:staff')
    details.value = await workflow.dispatchLines(row.fileId, includeStaff) ?? []
    selected.value = row
    editLine.value = undefined
    show.value = true
  })
}
function actionFor(line: Assignment): 'close' | 'reassign' | undefined {
  if (!auth.hasPermission('system:file:list') || line.closeFlag === '1') return
  if (!auth.roles.includes('admin') && !auth.roles.includes(line.groupCode + '_leader')) return
  const canAssignStaff = auth.hasPermission('system:file:assign:staff')
  if (line.assignLevel === 'staff' && line.devUserId && canAssignStaff) return 'reassign'
  if (line.assignLevel === 'group' && !line.taskTotal && (canAssignStaff || auth.hasPermission('system:file:assign:team'))) return 'close'
}
async function edit(line: Assignment, action: 'close' | 'reassign') {
  editLine.value = line
  operation.value = action
  remark.value = ''
  newUser.value = null
  users.value = []
  if (action === 'reassign') await run(async () => {
    users.value = (await staff(line.groupCode)).filter((user) => String(user.userId) !== String(line.devUserId))
      .map((user) => ({ label: user.nickName || user.userName || String(user.userId), value: String(user.userId) }))
  })
}
async function save() {
  const line = editLine.value
  if (!line || actionFor(line) !== operation.value) return
  const user = newUser.value
  if (operation.value === 'reassign' && !user) return message.warning('请选择承接人')
  const result = await run(() => operation.value === 'close'
    ? workflow.closeAssignment(line.assignId, remark.value)
    : workflow.reassign(line.assignId, user!, remark.value), '操作成功')
  if (result && selected.value) await inspect(selected.value)
}
</script>

<template>
  <div class="space-y-4">
    <n-tabs v-if="canOverview && canData" v-model:value="tab" @update:value="key => key === 'data' && loadData()">
      <n-tab-pane name="overview" tab="派发总览" />
      <n-tab-pane name="data" tab="数据组收取" />
    </n-tabs>
    <WorkflowTable v-if="tab === 'overview'" :rows="rows" :columns="columns" :row-key="row => row.fileId" :pagination="pagination" :loading="loading">
      <template #toolbar>
        <n-input v-model:value="name" class="!w-52" placeholder="需求表名称" aria-label="需求表名称" @keyup.enter="load(1)" />
        <n-button @click="load(1)">查询</n-button>
      </template>
      <template #actions="{ row }"><n-button size="small" :disabled="busy" @click="inspect(row)">派发明细</n-button></template>
    </WorkflowTable>
    <WorkflowTable v-else-if="canData" :rows="dataRows" :columns="dataColumns" :row-key="row => row.assignId" :loading="busy">
      <template #toolbar>
        <n-select v-model:value="done" class="!w-36" :disabled="busy" aria-label="收取状态"
          :options="[{label:'待收取', value:'0'}, {label:'已收取', value:'1'}]" @update:value="loadData" />
      </template>
    </WorkflowTable>
    <n-modal v-model:show="show" :mask-closable="!busy">
      <n-card class="!w-[min(820px,95vw)]" :title="selected?.fileName || '派发明细'" closable @close="!busy && (show = false)">
        <div class="space-y-4">
          <WorkflowTable :rows="lines" :row-key="row => row.assignId" :columns="[
            {title:'组别', text: row => row.groupLabel || row.groupCode, nowrap: true},
            {title:'支线', text: row => row.lineLabel, nowrap: true},
            {title:'进度', text: row => stateLabels[row.doneState || ''] || row.doneState, nowrap: true},
            {title:'派发时间', text: row => formatDateTime(row.assignTime), nowrap: true, mono: true},
          ]" />
          <div v-if="assignments.length" class="space-y-2 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-3.5">
            <div class="text-[12.5px] font-semibold text-[var(--text-secondary)]">可执行操作</div>
            <div v-for="line in assignments" :key="line.assignId" class="flex flex-wrap items-center justify-between gap-2 rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-bg)] px-3 py-2 text-[13px]">
              <span class="text-[var(--text-primary)]">{{ line.groupLabel || line.groupCode }} · {{ line.devUserNickName || '组级派发' }}</span>
              <div class="flex items-center gap-2">
                <n-button v-if="actionFor(line) === 'reassign'"
                  size="small" secondary type="primary" :disabled="busy" @click="edit(line, 'reassign')">更换人员</n-button>
                <n-button v-else-if="actionFor(line) === 'close'"
                  size="small" secondary type="warning" :disabled="busy" @click="edit(line, 'close')">关闭待派发</n-button>
              </div>
            </div>
          </div>
          <div v-if="editLine" class="space-y-3 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-4">
            <p class="text-[13px] font-semibold text-[var(--text-primary)]">{{ operation === 'close' ? '确认关闭所选组级派发？' : '更换承接人' }}</p>
            <n-select v-if="operation === 'reassign'" v-model:value="newUser" :options="users" filterable placeholder="选择新承接人" aria-label="新承接人" />
            <n-input v-model:value="remark" type="textarea" aria-label="操作备注" placeholder="备注（可选）" />
            <div class="flex items-center justify-end gap-2">
              <n-button :disabled="busy" @click="editLine = undefined">取消</n-button>
              <n-button :loading="busy" type="primary" @click="save">确认</n-button>
            </div>
          </div>
        </div>
      </n-card>
    </n-modal>
  </div>
</template>
