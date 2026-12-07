<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, CheckSquare, Plus, RefreshCw, RotateCcw, Search, Send, Trash2 } from 'lucide-vue-next'
import {
  NAlert,
  NButton,
  NCheckbox,
  NCheckboxGroup,
  NDivider,
  NEmpty,
  NInput,
  NSpin,
  NTable,
  NTag,
  useMessage,
} from 'naive-ui'
import { workflow, type ComboMemberItem, type ComboSummary } from '@/api/workflow'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const message = useMessage()

const fileId = computed(() => (typeof route.query.fileId === 'string' ? route.query.fileId.trim() : ''))
const comboId = computed(() => (typeof route.query.comboId === 'string' ? route.query.comboId.trim() : ''))

const canReadCombo = computed(
  () => auth.hasPermission('system:file:combo:list') || auth.hasPermission('system:file:assign:staff'),
)
const canAudit = computed(() => auth.hasPermission('system:file:check:audit'))
const canEditCombo = computed(() => auth.hasPermission('system:file:combo:edit'))

const loading = ref(false)
const submitting = ref(false)
const loadError = ref('')
const comboTitle = ref('')
const comboMembers = ref<ComboMemberItem[]>([])
const liveCombos = ref<ComboSummary[]>([])

const isComboMode = computed(() => Boolean(comboId.value))
const fileName = computed(() => {
  if (typeof route.query.fileName === 'string' && route.query.fileName.trim()) {
    return route.query.fileName.trim()
  }
  if (comboTitle.value) return comboTitle.value
  return isComboMode.value ? '组合派发' : '单需求表派发到组'
})

const groupCodes = ref<string[]>(['data', 'system', 'industrial'])
const requirementList = ref<string[]>([''])
const remark = ref('')
const comboKeyword = ref('')
const selectedComboIds = ref<string[]>([])

const assignToSystem = computed(() => groupCodes.value.includes('system'))

const filteredCombos = computed(() => {
  const kw = comboKeyword.value.trim().toLowerCase()
  if (!kw) return liveCombos.value
  return liveCombos.value.filter((item) =>
    [item.comboLabel, item.comboKey, item.industrialCode].some((val) =>
      String(val || '').toLowerCase().includes(kw),
    ),
  )
})

const selectableCombos = computed(() => filteredCombos.value.filter((item) => item.status === '0'))
const showComboPicker = computed(
  () => !isComboMode.value && groupCodes.value.includes('industrial') && liveCombos.value.length > 0,
)

const needsComboWrite = computed(() => isComboMode.value || (showComboPicker.value && selectedComboIds.value.length > 0))
const canSubmitCurrent = computed(() => {
  if (isComboMode.value) return canEditCombo.value
  if (needsComboWrite.value) return canAudit.value && canEditCombo.value
  return canAudit.value
})

const submitBlockReason = computed(() => {
  if (loadError.value) return '组合信息加载失败，暂不可提交'
  if (!fileId.value && !comboId.value) return '缺少目标需求或组合标识'
  if (isComboMode.value && !canEditCombo.value) return '当前账号缺少组合派发权限（system:file:combo:edit）'
  if (!isComboMode.value && !canAudit.value) return '当前账号缺少审核派发权限（system:file:check:audit）'
  if (needsComboWrite.value && !canEditCombo.value) return '勾选工业化组合派发需要 system:file:combo:edit 权限'
  return ''
})

watch(showComboPicker, (visible) => {
  if (!visible) selectedComboIds.value = []
})

function firstLine(err: unknown, fallback: string): string {
  return err instanceof Error ? err.message.split(/\r?\n/)[0] || fallback : fallback
}

async function loadReadData() {
  loadError.value = ''
  comboMembers.value = []
  liveCombos.value = []
  comboTitle.value = ''

  if (!canReadCombo.value) return
  if (!comboId.value && !fileId.value) return

  loading.value = true
  try {
    if (comboId.value) {
      const detail = await workflow.comboDetail(comboId.value)
      comboMembers.value = detail?.items ?? []
      comboTitle.value = detail?.comboLabel || ''
    } else if (fileId.value) {
      liveCombos.value = (await workflow.combosByFile(fileId.value)) ?? []
    }
  } catch (err) {
    loadError.value = firstLine(err, '组合信息加载失败')
  } finally {
    loading.value = false
  }
}

watch(
  () => [fileId.value, comboId.value] as const,
  () => {
    void loadReadData()
  },
  { immediate: true },
)

function addRequirement() {
  requirementList.value.push('')
}

function removeRequirement(index: number) {
  if (requirementList.value.length <= 1) return
  requirementList.value.splice(index, 1)
}

function toggleCombo(id: string, checked: boolean) {
  if (checked) {
    if (!selectedComboIds.value.includes(id)) {
      selectedComboIds.value = [...selectedComboIds.value, id]
    }
  } else {
    selectedComboIds.value = selectedComboIds.value.filter((item) => item !== id)
  }
}

function selectAllFiltered() {
  selectedComboIds.value = selectableCombos.value.map((item) => item.comboId)
}

function clearComboSelection() {
  selectedComboIds.value = []
}

function statusMeta(status?: string) {
  if (status === '0') return { label: '未派发', type: 'success' as const }
  if (status === '1') return { label: '已派发', type: 'info' as const }
  return { label: '已完成', type: 'default' as const }
}

async function submit() {
  if (submitBlockReason.value) return message.warning(submitBlockReason.value)
  if (!groupCodes.value.length) return message.warning('请至少选择一个派发去向')
  const validReqs = requirementList.value.map((s) => s.trim()).filter(Boolean)
  if (assignToSystem.value && !isComboMode.value && !validReqs.length) {
    return message.warning('请填写至少一条开发需求')
  }
  if (showComboPicker.value && !selectedComboIds.value.length) {
    return message.warning('请勾选要随本次下发的工业化组合')
  }

  submitting.value = true
  try {
    const note = remark.value.trim()
    if (isComboMode.value) {
      await workflow.assignComboWithGroups(comboId.value, groupCodes.value, note)
      message.success('组合派发成功')
      goBack()
      return
    }

    if (showComboPicker.value) {
      const otherGroups = groupCodes.value.filter((code) => code !== 'industrial')
      if (otherGroups.length) {
        await workflow.assignGroup({
          fileId: fileId.value,
          groupCodes: otherGroups,
          remark: note,
          requirementList: otherGroups.includes('system') ? validReqs : [],
        })
      }
      const res = await workflow.assignComboBatch(selectedComboIds.value, note)
      const results = res.data?.results ?? []
      const failed = results.filter((item) => item.ok === false)
      if (failed.length) {
        message.warning(`部分组合派发失败（成功 ${results.length - failed.length} / 失败 ${failed.length}）`)
        await loadReadData()
        return
      }
      message.success('派发成功')
      goBack()
      return
    }

    await workflow.assignGroup({
      fileId: fileId.value,
      groupCodes: groupCodes.value,
      remark: note,
      requirementList: assignToSystem.value ? validReqs : [],
    })
    message.success('派发成功')
    goBack()
  } catch (err) {
    message.error(firstLine(err, '派发失败'))
  } finally {
    submitting.value = false
  }
}

function goBack() {
  if (window.history.length > 1) {
    router.back()
  } else {
    void router.push('/audit')
  }
}
</script>

<template>
  <div class="mx-auto max-w-[1040px] space-y-4">
    <section class="aura-card p-5">
      <div class="flex flex-wrap items-center justify-between gap-3 border-b border-[var(--border-hairline)] pb-4">
        <div class="min-w-0">
          <div class="text-[12px] font-medium text-[var(--text-muted)]">
            {{ isComboMode ? '组合派发模式' : '单需求表派发到组' }}
          </div>
          <h2 class="mt-0.5 truncate text-[17px] font-semibold text-[var(--text-primary)]">
            {{ fileName }}
          </h2>
        </div>

        <n-button secondary @click="goBack">
          <template #icon><ArrowLeft :size="14" /></template>
          返回
        </n-button>
      </div>

      <n-alert v-if="!canReadCombo" type="warning" :bordered="false" class="mt-4">
        当前账号缺少组合查询权限（system:file:combo:list / system:file:assign:staff），无法拉取关联工业化组合。
      </n-alert>

      <div v-if="loadError" class="flex flex-col items-center justify-center gap-3 py-12 text-center">
        <p class="text-[14px] font-medium text-[var(--status-danger-text)]">{{ loadError }}</p>
        <n-button secondary type="primary" @click="loadReadData">
          <template #icon><RefreshCw :size="14" /></template>
          重试加载
        </n-button>
      </div>

      <n-spin v-else :show="loading">
        <div class="mt-5 space-y-5">
          <!-- 组合派发成员列表 -->
          <div v-if="isComboMode" class="space-y-2">
            <div class="text-[13px] font-semibold text-[var(--text-primary)]">组合成员（{{ comboMembers.length }}）</div>
            <div
              v-if="comboMembers.length"
              class="space-y-1.5 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-3.5 text-[13px] text-[var(--text-secondary)]"
            >
              <div v-for="(member, index) in comboMembers" :key="member.fileId">
                {{ index + 1 }}. {{ member.fileName || member.originalName || member.fileId }}
              </div>
            </div>
            <n-empty v-else description="暂无成员明细" class="py-6" />
          </div>

          <!-- 派发去向 -->
          <div class="space-y-2">
            <div class="text-[13px] font-semibold text-[var(--text-primary)]">派发去向</div>
            <n-checkbox-group v-model:value="groupCodes" class="flex flex-wrap gap-5">
              <n-checkbox value="data">数据组</n-checkbox>
              <n-checkbox value="system">系统组</n-checkbox>
              <n-checkbox value="industrial">工业化组</n-checkbox>
            </n-checkbox-group>
            <p class="text-[12px] text-[var(--text-muted)]">可多选；同一个组、同一个版本不可重复派发。</p>
          </div>

          <!-- 系统组开发需求列表 -->
          <template v-if="assignToSystem && !isComboMode">
            <n-divider title-placement="left">开发需求列表（系统组）</n-divider>
            <div class="space-y-2.5">
              <div v-for="(_, index) in requirementList" :key="index" class="flex items-start gap-2.5">
                <span class="mt-1.5 inline-flex h-6 w-6 shrink-0 items-center justify-center rounded-md bg-[var(--brand-tint-bg)] font-mono text-[12px] font-semibold text-[var(--brand-primary)]">
                  {{ index + 1 }}
                </span>
                <n-input
                  v-model:value="requirementList[index]"
                  type="textarea"
                  :autosize="{ minRows: 1, maxRows: 4 }"
                  placeholder="请输入开发需求描述"
                />
                <n-button
                  quaternary
                  type="error"
                  size="small"
                  :disabled="requirementList.length <= 1"
                  aria-label="删除该条需求"
                  @click="removeRequirement(index)"
                >
                  <template #icon><Trash2 :size="14" /></template>
                </n-button>
              </div>
              <n-button size="small" dashed type="primary" @click="addRequirement">
                <template #icon><Plus :size="14" /></template>
                增加一条需求
              </n-button>
            </div>
          </template>

          <!-- 工业化组按组合派发 -->
          <template v-if="showComboPicker">
            <n-divider title-placement="left">工业化组按组合派发</n-divider>
            <div class="space-y-3">
              <div class="flex flex-wrap items-center justify-between gap-2.5">
                <div class="flex flex-wrap items-center gap-2">
                  <n-input
                    v-model:value="comboKeyword"
                    clearable
                    class="!w-72"
                    placeholder="组合名称 / 工业化编号"
                    aria-label="检索工业化组合"
                  >
                    <template #prefix><Search :size="14" class="text-[var(--text-muted)]" /></template>
                  </n-input>
                  <n-button size="small" secondary :disabled="!selectableCombos.length" @click="selectAllFiltered">
                    <template #icon><CheckSquare :size="13" /></template>
                    全选可派
                  </n-button>
                  <n-button size="small" secondary :disabled="!selectedComboIds.length" @click="clearComboSelection">
                    <template #icon><RotateCcw :size="13" /></template>
                    清空选择
                  </n-button>
                </div>
                <span class="text-[12.5px] font-medium text-[var(--brand-primary)]">
                  已选 {{ selectedComboIds.length }} 个组合
                </span>
              </div>

              <div class="overflow-hidden rounded-[10px] border border-[var(--border-hairline)]">
                <div v-if="filteredCombos.length" class="overflow-x-auto">
                  <n-table class="aura-native-table" :bordered="false" :single-line="false">
                    <thead>
                      <tr>
                        <th class="w-12 text-center">选择</th>
                        <th class="min-w-[260px]">组合名称</th>
                        <th class="whitespace-nowrap">成员数</th>
                        <th class="whitespace-nowrap">工业化编号</th>
                        <th class="whitespace-nowrap">状态</th>
                      </tr>
                    </thead>
                    <tbody>
                      <tr v-for="item in filteredCombos" :key="item.comboId">
                        <td class="text-center">
                          <n-checkbox
                            :checked="selectedComboIds.includes(item.comboId)"
                            :disabled="item.status !== '0'"
                            @update:checked="(val) => toggleCombo(item.comboId, val)"
                          />
                        </td>
                        <td class="font-medium text-[var(--text-primary)]">{{ item.comboLabel || item.comboKey || item.comboId }}</td>
                        <td class="whitespace-nowrap tabular-nums text-[var(--text-secondary)]">{{ item.elemCount ?? '—' }}</td>
                        <td class="whitespace-nowrap font-mono text-[var(--text-secondary)]">{{ item.industrialCode || '—' }}</td>
                        <td class="whitespace-nowrap">
                          <n-tag size="small" :bordered="false" :type="statusMeta(item.status).type">
                            {{ statusMeta(item.status).label }}
                          </n-tag>
                        </td>
                      </tr>
                    </tbody>
                  </n-table>
                </div>
                <n-empty v-else :description="comboKeyword ? '没有匹配的组合' : '该需求暂无关联组合'" class="py-10" />
              </div>

              <p v-if="filteredCombos.length" class="text-[12px] text-[var(--text-muted)]">
                共 {{ filteredCombos.length }} 个组合，其中 {{ selectableCombos.length }} 个可派；勾选后随本次派发一并下发。
              </p>
            </div>
          </template>

          <!-- 派发说明 -->
          <div class="space-y-2">
            <div class="text-[13px] font-semibold text-[var(--text-primary)]">派发说明</div>
            <n-input v-model:value="remark" type="textarea" :rows="2" maxlength="1000" placeholder="可选" />
          </div>

          <!-- 底部操作 -->
          <div class="flex flex-wrap items-center justify-between gap-3 border-t border-[var(--border-hairline)] pt-4">
            <span v-if="submitBlockReason" class="text-[12.5px] text-[var(--status-warning-text)]">
              {{ submitBlockReason }}
            </span>
            <div class="ml-auto flex items-center gap-3">
              <n-button :disabled="submitting" @click="goBack">取消返回</n-button>
              <n-button
                v-if="canSubmitCurrent"
                type="primary"
                :loading="submitting"
                :disabled="Boolean(submitBlockReason)"
                @click="submit"
              >
                <template #icon><Send :size="14" /></template>
                确定派发
              </n-button>
            </div>
          </div>
        </div>
      </n-spin>
    </section>
  </div>
</template>
