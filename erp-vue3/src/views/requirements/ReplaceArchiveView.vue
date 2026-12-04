<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { NButton, NCard, NInput, NPopconfirm, NSelect } from 'naive-ui'
import { workflow, type NamedFile } from '@/api/workflow'
import { useWorkflowActions } from './workflowTable'

const router = useRouter()
const route = useRoute()
const { busy, message, run } = useWorkflowActions()
const keyword = ref('')
const candidates = ref<NamedFile[]>([])
const fileId = ref<string | null>(null)
const upload = ref<File>()
const fileInput = ref<HTMLInputElement>()
const info = ref<Awaited<ReturnType<typeof workflow.archiveInfo>>>()
const options = computed(() => candidates.value.map((item) => ({
  label: item.originalName || item.fileName || item.fileId, value: item.fileId,
})))
async function search() {
  await run(async () => { candidates.value = await workflow.replacements(keyword.value.trim()) ?? [] })
}
async function select(value: string | null) {
  fileId.value = value
  info.value = undefined
  upload.value = undefined
  if (fileInput.value) fileInput.value.value = ''
  if (!value) return
  await run(async () => { info.value = await workflow.archiveInfo(value) })
}
watch(() => route.query.fileId, async (value) => {
  await search()
  if (typeof value === 'string' && value) await select(value)
}, { immediate: true })
async function replace() {
  const id = fileId.value
  const file = upload.value
  if (!id || !file || !info.value) return message.warning('请选择归档件和新附件')
  if (await run(() => workflow.replace(id, file), '替换成功')) await router.push('/requirements/manage')
}
</script>

<template>
  <div class="p-5">
    <n-card class="max-w-3xl">
      <div class="space-y-4">
        <div class="flex gap-2">
          <n-input v-model:value="keyword" placeholder="名称、需求编号或项目" aria-label="搜索归档件" @keyup.enter="search" />
          <n-button :loading="busy" @click="search">搜索</n-button>
        </div>
        <n-select :value="fileId" :options="options" filterable clearable placeholder="选择已归档需求" aria-label="选择已归档需求"
          :disabled="busy" @update:value="select" />
        <div v-if="info">
          <p>{{ info.latestOriginalName || info.preSubmitLabel }}</p>
          <p>{{ info.projectName }} · {{ info.currentPath }}</p>
        </div>
        <label class="block">新附件 <input ref="fileInput" type="file" :disabled="busy"
          @change="upload = ($event.target as HTMLInputElement).files?.[0]" /></label>
        <n-popconfirm @positive-click="replace">
          <template #trigger><n-button type="primary" :loading="busy" :disabled="!fileId || !upload || !info">替换归档件</n-button></template>
          确认替换所选归档件？
        </n-popconfirm>
      </div>
    </n-card>
  </div>
</template>
