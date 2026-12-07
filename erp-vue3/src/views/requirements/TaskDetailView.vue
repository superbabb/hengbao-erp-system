<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { NButton, NCard, NDatePicker, NInput, NPopconfirm, NSelect, NSpin } from 'naive-ui'
import { workflow } from '@/api/workflow'
import { createMyTaskHandlers } from '@/api/mytask'
import { downloadFileResponse } from '@/api/requirements'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/dateTime'
import { CATEGORY_OPTIONS, getTaskStatusMeta, type TaskDetailData, type TaskDetailFileItem } from './mytask.types'
import { PROJECT_TYPES } from './dispatch.types'
import WorkflowTable from './WorkflowTable.vue'
import SvnResourceDrawer from './SvnResourceDrawer.vue'
import { useWorkflowActions } from './workflowTable'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const { run, busy, message } = useWorkflowActions()
const taskApi = createMyTaskHandlers({ openTaskDetail() {}, openDispatchPage() {} })
const detail = ref<TaskDetailData | null>(null)
const history = ref<Awaited<ReturnType<typeof workflow.processHistory>>>([])
const draft = reactive({ projectName: '', projectType: '', category: '', orderNo: '', expectFinishTime: null as string | null, remark: '', workerRemark: '' })
const editing = ref(false)
const loading = ref(false)
const keyword = ref('')
const candidates = ref<TaskDetailFileItem[]>([])
const added = ref<string[]>([])
const removed = ref<string[]>([])
const taskId = computed(() => typeof route.query.taskId === 'string' ? route.query.taskId : '')
const task = computed(() => detail.value?.task)
const isSystem = computed(() => task.value?.lineType === 'system')
const isIndustrial = computed(() => ['industrial_dev', 'industrial_test'].includes(task.value?.lineType || ''))
const canEdit = computed(() => Boolean(task.value && task.value.taskStatus !== '40' && auth.hasPermission('system:file:assign:staff')))
const canModifyFiles = computed(() => isSystem.value && !detail.value?.files.some((row) => row.auditStatus === '60'))
const candidateOptions = computed(() => candidates.value
  .filter((item) => !detail.value?.files.some((row) => row.fileId === item.fileId))
  .map((item) => ({ value: item.fileId, label: item.fileName })))
const redispatchFile = computed(() => detail.value?.files.length === 1 ? detail.value.files[0]?.fileId : undefined)
const canViewSvn = computed(() => auth.hasPermission('system:file:svn:view'))
const svnOpen = ref(false)
const svnRemark = ref('')
const svnRemarkName = ref('')

function openSvn(remark?: string | null, name?: string | null) {
  svnRemark.value = remark || ''
  svnRemarkName.value = name || ''
  svnOpen.value = true
}

function edit() {
  if (!task.value || !canEdit.value) return
  const value = task.value
  Object.assign(draft, {
    projectName: value.projectName || '', projectType: value.projectType || '', category: value.category || '',
    orderNo: value.orderNo || '', expectFinishTime: value.expectFinishTime ? formatDateTime(value.expectFinishTime) : null,
    remark: value.remark || '', workerRemark: value.workerRemark || '',
  })
  added.value = []
  removed.value = []
  candidates.value = []
  editing.value = true
}
async function load() {
  const id = taskId.value
  if (!/^\d+$/.test(id)) { detail.value = null; loading.value = false; return }
  loading.value = true
  try {
    const [result, old] = await Promise.all([taskApi.fetchTaskDetail(id), workflow.processHistory(id)])
    if (id !== taskId.value) return
    detail.value = result
    history.value = old ?? []
    if (route.query.edit === '1') edit()
  } catch (error) {
    if (id === taskId.value) message.error(error instanceof Error ? error.message.split(/\r?\n/)[0] || '加载任务失败' : '加载任务失败')
  } finally {
    if (id === taskId.value) loading.value = false
  }
}
watch(taskId, () => {
  editing.value = false
  detail.value = null
  history.value = []
  void load()
}, { immediate: true })
async function search() {
  await run(async () => { candidates.value = await workflow.attachable(taskId.value, keyword.value.trim()) ?? [] })
}
async function save() {
  if (!canEdit.value || !editing.value) return
  if (isSystem.value && (!draft.projectName.trim() || !draft.projectType || !draft.category)) return message.warning('请填写项目名称、类型和分类')
  if (canModifyFiles.value && removed.value.length && removed.value.length >= (detail.value?.files.length ?? 0)) {
    return message.warning('请保留至少一张关联需求表')
  }
  const payload = {
    taskId: taskId.value,
    ...(isSystem.value ? { projectName: draft.projectName.trim(), projectType: draft.projectType, category: draft.category, orderNo: draft.orderNo } : {}),
    remark: draft.remark, workerRemark: draft.workerRemark, expectFinishTime: draft.expectFinishTime || undefined,
    addFileIds: canModifyFiles.value ? added.value : [], removeFileIds: canModifyFiles.value ? removed.value : [],
  }
  if (await run(() => workflow.updateTask(payload), '已保存')) {
    editing.value = false
    if (route.query.edit) await router.replace({ query: { taskId: taskId.value } })
    await load()
  }
}
async function redispatch() {
  const fileId = redispatchFile.value
  const lineType = task.value?.lineType
  if (!fileId || !lineType || !isIndustrial.value || task.value?.taskStatus === '40' || !auth.hasPermission('system:dev:task:assign')) return
  if (await run(() => workflow.redispatch(fileId, lineType), '已撤销，可重新派发')) {
    await router.push({ path: '/mytask', query: { tab: 'pendingAssign' } })
  }
}
</script>

<template>
  <div class="space-y-4">
    <n-spin :show="loading">
      <n-card :title="task?.taskNo || '任务详情'">
        <template #header-extra><n-button @click="router.push('/mytask')">返回我的任务</n-button></template>
        <template v-if="task && detail">
          <p class="mb-3">{{ task.projectName || task.fileNames || '' }} · {{ getTaskStatusMeta(task.taskStatus).label }} · 期望完成 {{ formatDateTime(task.expectFinishTime) }}</p>
          <div class="flex flex-wrap gap-2">
            <n-button v-if="canEdit && !editing" size="small" :disabled="busy" @click="edit">编辑任务</n-button>
            <n-button v-if="auth.hasPermission('system:file:task:list')" size="small" :disabled="busy"
              @click="run(() => workflow.taskAttachment(taskId))">下载任务附件</n-button>
            <template v-if="auth.hasPermission('system:file:list')">
              <n-button size="small" :disabled="busy" @click="run(() => workflow.allAttachments(taskId))">打包全部附件</n-button>
              <template v-if="isSystem">
                <n-button size="small" :disabled="busy" @click="run(() => workflow.softwareTask(taskId, 'instruction'))">任务指示书</n-button>
                <n-button size="small" :disabled="busy" @click="run(() => workflow.softwareTask(taskId, 'requirements'))">任务需求列表</n-button>
              </template>
            </template>
            <n-popconfirm v-if="isIndustrial && task.taskStatus !== '40' && redispatchFile && auth.hasPermission('system:dev:task:assign')"
              @positive-click="redispatch">
              <template #trigger><n-button size="small" type="error" :disabled="busy">删除并重派</n-button></template>
              确认撤销此任务及其工序，返回待分派？
            </n-popconfirm>
          </div>
          <div v-if="editing" class="mt-4 space-y-3">
            <template v-if="isSystem">
              <n-input v-model:value="draft.projectName" placeholder="项目名称" aria-label="项目名称" />
              <n-select v-model:value="draft.projectType" :options="PROJECT_TYPES" placeholder="项目类型" aria-label="项目类型" />
              <n-select v-model:value="draft.category" :options="CATEGORY_OPTIONS" placeholder="项目分类" aria-label="项目分类" />
              <n-input v-model:value="draft.orderNo" placeholder="施工单号" aria-label="施工单号" />
            </template>
            <n-date-picker v-model:formatted-value="draft.expectFinishTime" type="datetime"
              value-format="yyyy-MM-dd HH:mm:ss" format="yyyy-MM-dd HH:mm:ss" aria-label="期望完成时间" />
            <n-input v-model:value="draft.remark" type="textarea" placeholder="备注" aria-label="备注" />
            <n-input v-model:value="draft.workerRemark" type="textarea" placeholder="制作说明" aria-label="制作说明" />
            <template v-if="canModifyFiles">
              <div class="flex gap-2">
                <n-input v-model:value="keyword" placeholder="搜索可追加需求表" aria-label="搜索可追加需求表" @keyup.enter="search" />
                <n-button :disabled="busy" @click="search">搜索</n-button>
              </div>
              <n-select v-model:value="added" multiple filterable :options="candidateOptions" placeholder="追加需求表" aria-label="追加需求表" />
              <n-select v-model:value="removed" multiple :options="detail.files.map(row => ({ label: row.fileName, value: row.fileId }))"
                placeholder="从任务移除需求表" aria-label="移除需求表" />
            </template>
            <n-button type="primary" :loading="busy" @click="save">保存</n-button>
            <n-button :disabled="busy" @click="editing = false">取消</n-button>
          </div>
        </template>
        <p v-else-if="!loading">未找到任务</p>
      </n-card>
    </n-spin>
    <template v-if="detail">
      <WorkflowTable :rows="detail.files" :row-key="row => row.fileId" :columns="[
        {title:'关联需求表', text: row => row.fileName}, {title:'需求编号', text: row => row.reqCode},
      ]">
        <template v-if="auth.hasPermission('system:file:download')" #actions="{ row }">
          <n-button size="small" :disabled="busy" @click="run(() => downloadFileResponse('/download/' + encodeURIComponent(row.fileId), row.fileName))">下载</n-button>
        </template>
      </WorkflowTable>
      <WorkflowTable :rows="detail.processes" :row-key="row => row.processId" :columns="[
        {title:'当前工序', text: row => row.processName || row.processCode},
        {title:'处理人', text: row => row.devUserNickName || row.devUserName},
        {title:'完成时间', text: row => formatDateTime(row.devFinishTime)},
      ]">
        <template v-if="auth.hasPermission('system:file:list') || canViewSvn" #actions="{ row }">
          <n-button v-if="canViewSvn" size="small" secondary type="primary" :disabled="busy"
            @click="openSvn(row.devRemark || row.verifyRemark, row.processName || row.processCode)">看资源</n-button>
          <n-button v-if="auth.hasPermission('system:file:list') && (row.hasAttach || row.attachName)" size="small" :disabled="busy"
            @click="run(() => downloadFileResponse('/req/report/attach/' + encodeURIComponent(row.processId), row.attachName || '工序附件'))">下载附件</n-button>
        </template>
      </WorkflowTable>
      <WorkflowTable v-if="history?.length" :rows="history" :row-key="row => row.histId" :columns="[
        {title:'历史工序', text: row => row.processName || row.processCode},
        {title:'完成时间', text: row => formatDateTime(row.devFinishTime)},
        {title:'归档时间', text: row => formatDateTime(row.archivedTime)},
        {title:'备注', text: row => row.devRemark},
      ]">
        <template v-if="auth.hasPermission('system:file:list') || canViewSvn" #actions="{ row }">
          <n-button v-if="canViewSvn" size="small" secondary type="primary" :disabled="busy"
            @click="openSvn(row.devRemark, row.processName || row.processCode)">看资源</n-button>
          <n-button v-if="auth.hasPermission('system:file:list') && row.attachName" size="small" :disabled="busy"
            @click="run(() => downloadFileResponse('/req/report/attach/' + encodeURIComponent(row.processId), row.attachName || '历史工序附件'))">下载附件</n-button>
        </template>
      </WorkflowTable>
      <WorkflowTable v-if="detail.changeLogs.length" :rows="detail.changeLogs" :row-key="row => row.id" :columns="[
        {title:'任务变更', text: row => row.summary},
        {title:'操作人', text: row => row.operBy},
        {title:'操作时间', text: row => row.operTime},
      ]" />
    </template>
    <SvnResourceDrawer v-model:show="svnOpen" :remark="svnRemark" :remark-name="svnRemarkName" />
  </div>
</template>
