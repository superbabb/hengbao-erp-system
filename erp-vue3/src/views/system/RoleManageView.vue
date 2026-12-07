<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { Edit3, Plus, RefreshCw, RotateCcw, Search, Trash2, UserPlus, Users } from 'lucide-vue-next'
import {
  NButton,
  NCheckbox,
  NEmpty,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
  NRadio,
  NRadioGroup,
  NSelect,
  NSpin,
  NSwitch,
  NTable,
  NTag,
  useDialog,
  useMessage,
} from 'naive-ui'
import TablePagination from '@/components/TablePagination.vue'
import { systemApi, type SysRoleRecord, type SysUserRecord } from '@/api/system'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/dateTime'

const auth = useAuthStore()
const message = useMessage()
const dialog = useDialog()

const canAdd = computed(() => auth.hasPermission('system:role:add'))
const canEdit = computed(() => auth.hasPermission('system:role:edit'))
const canRemove = computed(() => auth.hasPermission('system:role:remove'))

const loading = ref(false)
const busy = ref(false)
const loadError = ref('')
const rows = ref<SysRoleRecord[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)

const query = reactive({
  roleName: '',
  roleKey: '',
  status: null as string | null,
})

const rowOffset = computed(() => (page.value - 1) * pageSize.value)

function firstLine(err: unknown, fallback: string): string {
  return err instanceof Error ? err.message.split(/\r?\n/)[0] || fallback : fallback
}

function isAdminRole(row: SysRoleRecord): boolean {
  return Number(row.roleId) === 1 || row.admin === true
}

async function loadRoles(nextPage = page.value) {
  page.value = nextPage
  loading.value = true
  loadError.value = ''
  try {
    const res = await systemApi.listRoles({
      pageNum: page.value,
      pageSize: pageSize.value,
      roleName: query.roleName.trim() || undefined,
      roleKey: query.roleKey.trim() || undefined,
      status: query.status || undefined,
    })
    rows.value = res.rows ?? []
    total.value = Number(res.total) || 0
  } catch (err) {
    loadError.value = firstLine(err, '角色列表加载失败')
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function resetQuery() {
  query.roleName = ''
  query.roleKey = ''
  query.status = null
  void loadRoles(1)
}

function onPageSizeChange(size: number) {
  pageSize.value = size
  void loadRoles(1)
}

// 新增 / 编辑弹窗
const formOpen = ref(false)
const formLoading = ref(false)
const editingId = ref<number | null>(null)
const form = reactive({
  roleName: '',
  roleKey: '',
  roleSort: 1,
  status: '0' as '0' | '1',
  remark: '',
})

function openCreate() {
  editingId.value = null
  Object.assign(form, {
    roleName: '',
    roleKey: '',
    roleSort: total.value + 1,
    status: '0',
    remark: '',
  })
  formOpen.value = true
}

async function openEdit(row: SysRoleRecord) {
  editingId.value = row.roleId
  formOpen.value = true
  formLoading.value = true
  try {
    const res = await systemApi.getRole(row.roleId)
    const detail = res.data ?? row
    Object.assign(form, {
      roleName: detail.roleName,
      roleKey: detail.roleKey,
      roleSort: detail.roleSort ?? 0,
      status: (detail.status || '0') as '0' | '1',
      remark: detail.remark || '',
    })
  } catch (err) {
    formOpen.value = false
    message.error(firstLine(err, '加载角色详情失败'))
  } finally {
    formLoading.value = false
  }
}

async function submitForm() {
  if (!form.roleName.trim()) return message.warning('请输入角色名称')
  if (!form.roleKey.trim()) return message.warning('请输入权限字符')
  busy.value = true
  try {
    const payload = {
      roleId: editingId.value ?? undefined,
      roleName: form.roleName.trim(),
      roleKey: form.roleKey.trim(),
      roleSort: form.roleSort,
      status: form.status,
      remark: form.remark.trim(),
      menuIds: [],
      deptIds: [],
    }
    if (editingId.value === null) {
      await systemApi.addRole(payload)
      message.success('已新增角色')
    } else {
      await systemApi.updateRole(payload)
      message.success('已更新角色')
    }
    formOpen.value = false
    await loadRoles()
  } catch (err) {
    message.error(firstLine(err, '保存角色失败'))
  } finally {
    busy.value = false
  }
}

async function toggleStatus(row: SysRoleRecord, next: boolean) {
  const prev = row.status
  const targetStatus: '0' | '1' = next ? '0' : '1'
  row.status = targetStatus
  try {
    await systemApi.changeRoleStatus(row.roleId, targetStatus)
    message.success(next ? '已启用角色' : '已停用角色')
  } catch (err) {
    row.status = prev
    message.error(firstLine(err, '修改状态失败'))
  }
}

function removeRole(row: SysRoleRecord) {
  dialog.warning({
    title: '删除角色',
    content: `确认删除角色「${row.roleName}（${row.roleKey}）」？`,
    positiveText: '确认删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        await systemApi.deleteRole(row.roleId)
        message.success('已删除角色')
        await loadRoles()
      } catch (err) {
        message.error(firstLine(err, '删除角色失败'))
      }
    },
  })
}

// 成员管理弹窗（已授权 / 添加成员）
const memberModalOpen = ref(false)
const memberTarget = ref<SysRoleRecord | null>(null)
const memberLoading = ref(false)
const memberKeyword = ref('')
const allocatedRows = ref<SysUserRecord[]>([])
const addMemberMode = ref(false)
const unallocatedRows = ref<SysUserRecord[]>([])
const selectedUserIds = ref<number[]>([])

async function loadMembers() {
  if (!memberTarget.value) return
  memberLoading.value = true
  try {
    const params = {
      roleId: memberTarget.value.roleId,
      pageNum: 1,
      pageSize: 50,
      userName: memberKeyword.value.trim() || undefined,
    }
    if (addMemberMode.value) {
      const res = await systemApi.unallocatedUsers(params)
      unallocatedRows.value = res.rows ?? []
      selectedUserIds.value = []
    } else {
      const res = await systemApi.allocatedUsers(params)
      allocatedRows.value = res.rows ?? []
    }
  } catch (err) {
    message.error(firstLine(err, '加载角色成员失败'))
  } finally {
    memberLoading.value = false
  }
}

function openMembers(row: SysRoleRecord) {
  memberTarget.value = row
  addMemberMode.value = false
  memberKeyword.value = ''
  memberModalOpen.value = true
  void loadMembers()
}

function toggleSelectUser(userId: number, checked: boolean) {
  if (checked) {
    if (!selectedUserIds.value.includes(userId)) {
      selectedUserIds.value = [...selectedUserIds.value, userId]
    }
  } else {
    selectedUserIds.value = selectedUserIds.value.filter((id) => id !== userId)
  }
}

async function confirmAddMembers() {
  if (!memberTarget.value || !selectedUserIds.value.length) return message.warning('请至少选择一名用户')
  busy.value = true
  try {
    await systemApi.selectRoleUsers(memberTarget.value.roleId, selectedUserIds.value)
    message.success('已添加角色成员')
    addMemberMode.value = false
    await loadMembers()
  } catch (err) {
    message.error(firstLine(err, '添加成员失败'))
  } finally {
    busy.value = false
  }
}

async function cancelMember(user: SysUserRecord) {
  if (!memberTarget.value) return
  busy.value = true
  try {
    await systemApi.cancelRoleUser(memberTarget.value.roleId, user.userId)
    message.success('已取消该用户授权')
    await loadMembers()
  } catch (err) {
    message.error(firstLine(err, '取消授权失败'))
  } finally {
    busy.value = false
  }
}

onMounted(() => {
  void loadRoles(1)
})
</script>

<template>
  <div class="space-y-4">
    <section class="aura-card p-4">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div class="flex flex-wrap items-center gap-2.5">
          <n-input
            v-model:value="query.roleName"
            clearable
            class="!w-48"
            placeholder="角色名称"
            aria-label="角色名称"
            @keyup.enter="loadRoles(1)"
          >
            <template #prefix>
              <Search :size="14" class="text-[var(--text-muted)]" />
            </template>
          </n-input>
          <n-input
            v-model:value="query.roleKey"
            clearable
            class="!w-44"
            placeholder="权限字符"
            aria-label="权限字符"
            @keyup.enter="loadRoles(1)"
          />
          <n-select
            v-model:value="query.status"
            clearable
            class="!w-32"
            placeholder="角色状态"
            aria-label="角色状态"
            :options="[
              { label: '正常', value: '0' },
              { label: '停用', value: '1' },
            ]"
          />
          <n-button type="primary" secondary @click="loadRoles(1)">查询</n-button>
          <n-button secondary @click="resetQuery">
            <template #icon>
              <RotateCcw :size="14" />
            </template>
            重置
          </n-button>
        </div>

        <n-button v-if="canAdd" type="primary" @click="openCreate">
          <template #icon>
            <Plus :size="15" />
          </template>
          新增角色
        </n-button>
      </div>
    </section>

    <section class="aura-card overflow-hidden p-4">
      <div v-if="loadError" class="flex flex-col items-center justify-center gap-3 py-12 text-center">
        <p class="text-[14px] font-medium text-[var(--status-danger-text)]">{{ loadError }}</p>
        <n-button secondary type="primary" @click="loadRoles()">
          <template #icon>
            <RefreshCw :size="14" />
          </template>
          重新加载
        </n-button>
      </div>

      <div v-else class="overflow-hidden rounded-[10px] border border-[var(--border-hairline)]">
        <n-spin :show="loading">
          <div v-if="rows.length" class="overflow-x-auto">
            <n-table class="aura-native-table" :bordered="false" :single-line="false">
              <thead>
                <tr>
                  <th class="aura-col-index">序号</th>
                  <th class="whitespace-nowrap">角色编号</th>
                  <th class="min-w-[140px]">角色名称</th>
                  <th class="whitespace-nowrap">权限字符</th>
                  <th class="whitespace-nowrap">显示顺序</th>
                  <th class="whitespace-nowrap">状态</th>
                  <th class="whitespace-nowrap">创建时间</th>
                  <th class="aura-col-actions">操作</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="(row, index) in rows" :key="row.roleId">
                  <td class="aura-col-index">{{ rowOffset + index + 1 }}</td>
                  <td class="whitespace-nowrap font-mono tabular-nums text-[var(--text-secondary)]">
                    {{ row.roleId }}
                  </td>
                  <td class="font-medium text-[var(--text-primary)]">{{ row.roleName }}</td>
                  <td class="whitespace-nowrap font-mono text-[var(--brand-primary)]">{{ row.roleKey }}</td>
                  <td class="whitespace-nowrap tabular-nums text-[var(--text-secondary)]">{{ row.roleSort }}</td>
                  <td class="whitespace-nowrap">
                    <n-switch
                      :value="row.status === '0'"
                      :disabled="isAdminRole(row) || !canEdit"
                      size="small"
                      @update:value="(val) => toggleStatus(row, val)"
                    />
                  </td>
                  <td class="whitespace-nowrap font-mono tabular-nums text-[var(--text-secondary)]">
                    {{ formatDateTime(row.createTime) }}
                  </td>
                  <td class="aura-col-actions">
                    <div v-if="!isAdminRole(row)" class="flex flex-nowrap items-center gap-1.5">
                      <n-button v-if="canEdit" size="tiny" secondary @click="openEdit(row)">
                        <template #icon><Edit3 :size="12" /></template>
                        修改
                      </n-button>
                      <n-button v-if="canEdit" size="tiny" secondary type="primary" @click="openMembers(row)">
                        <template #icon><Users :size="12" /></template>
                        分配用户
                      </n-button>
                      <n-button v-if="canRemove" size="tiny" secondary type="error" @click="removeRole(row)">
                        <template #icon><Trash2 :size="12" /></template>
                        删除
                      </n-button>
                    </div>
                    <n-tag v-else size="small" :bordered="false">内置保护</n-tag>
                  </td>
                </tr>
              </tbody>
            </n-table>
          </div>
          <n-empty v-else description="暂无匹配的角色数据" class="py-12" />
        </n-spin>

        <TablePagination
          v-if="total > 0"
          :page="page"
          :page-size="pageSize"
          :total="total"
          compact
          @update:page="(p) => loadRoles(p)"
          @update:page-size="onPageSizeChange"
        />
      </div>
    </section>

    <!-- 新增 / 编辑角色弹窗 -->
    <n-modal v-model:show="formOpen" preset="card" :title="editingId === null ? '新增角色' : '修改角色'" style="width: 500px; max-width: 92vw">
      <n-spin :show="formLoading">
        <n-form label-placement="top">
          <n-form-item label="角色名称" required>
            <n-input v-model:value="form.roleName" placeholder="请输入角色名称" maxlength="30" />
          </n-form-item>
          <n-form-item label="权限字符" required>
            <n-input v-model:value="form.roleKey" placeholder="如 auditor / system_leader" maxlength="50" />
          </n-form-item>
          <div class="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <n-form-item label="显示顺序">
              <n-input-number v-model:value="form.roleSort" :min="0" class="w-full" />
            </n-form-item>
            <n-form-item label="角色状态">
              <n-radio-group v-model:value="form.status">
                <n-radio value="0">正常</n-radio>
                <n-radio value="1">停用</n-radio>
              </n-radio-group>
            </n-form-item>
          </div>
          <n-form-item label="备注">
            <n-input v-model:value="form.remark" type="textarea" placeholder="角色职责说明（可选）" :rows="2" />
          </n-form-item>
        </n-form>
      </n-spin>
      <template #footer>
        <div class="flex justify-end gap-2">
          <n-button :disabled="busy" @click="formOpen = false">取消</n-button>
          <n-button type="primary" :loading="busy" @click="submitForm">确认保存</n-button>
        </div>
      </template>
    </n-modal>

    <!-- 分配用户弹窗 -->
    <n-modal v-model:show="memberModalOpen" preset="card" :title="`分配用户 · ${memberTarget?.roleName || ''}`" style="width: 720px; max-width: 94vw">
      <div class="space-y-3">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex items-center gap-2">
            <n-input
              v-model:value="memberKeyword"
              clearable
              size="small"
              class="!w-52"
              placeholder="按账号搜索"
              @keyup.enter="loadMembers"
            />
            <n-button size="small" secondary @click="loadMembers">查询</n-button>
          </div>
          <n-button
            size="small"
            :type="addMemberMode ? 'default' : 'primary'"
            @click="addMemberMode = !addMemberMode; loadMembers()"
          >
            <template #icon><UserPlus :size="13" /></template>
            {{ addMemberMode ? '返回已授权列表' : '添加成员' }}
          </n-button>
        </div>

        <n-spin :show="memberLoading">
          <div class="overflow-hidden rounded-[10px] border border-[var(--border-hairline)]">
            <template v-if="!addMemberMode">
              <div v-if="allocatedRows.length" class="max-h-80 overflow-auto">
                <n-table class="aura-native-table" :bordered="false" :single-line="false">
                  <thead>
                    <tr>
                      <th>登录账号</th>
                      <th>用户昵称</th>
                      <th>手机号码</th>
                      <th class="aura-col-actions">操作</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-for="user in allocatedRows" :key="user.userId">
                      <td class="font-mono">{{ user.userName }}</td>
                      <td>{{ user.nickName }}</td>
                      <td class="font-mono text-[var(--text-secondary)]">{{ user.phonenumber || '—' }}</td>
                      <td class="aura-col-actions">
                        <n-button size="tiny" secondary type="error" :disabled="busy" @click="cancelMember(user)">
                          取消授权
                        </n-button>
                      </td>
                    </tr>
                  </tbody>
                </n-table>
              </div>
              <n-empty v-else description="该角色暂无已授权用户" class="py-8" />
            </template>

            <template v-else>
              <div v-if="unallocatedRows.length" class="max-h-80 overflow-auto">
                <n-table class="aura-native-table" :bordered="false" :single-line="false">
                  <thead>
                    <tr>
                      <th class="w-12 text-center">选择</th>
                      <th>登录账号</th>
                      <th>用户昵称</th>
                      <th>手机号码</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-for="user in unallocatedRows" :key="user.userId">
                      <td class="text-center">
                        <n-checkbox
                          :checked="selectedUserIds.includes(user.userId)"
                          @update:checked="(val) => toggleSelectUser(user.userId, val)"
                        />
                      </td>
                      <td class="font-mono">{{ user.userName }}</td>
                      <td>{{ user.nickName }}</td>
                      <td class="font-mono text-[var(--text-secondary)]">{{ user.phonenumber || '—' }}</td>
                    </tr>
                  </tbody>
                </n-table>
              </div>
              <n-empty v-else description="没有可添加的未授权用户" class="py-8" />
            </template>
          </div>
        </n-spin>
      </div>
      <template #footer>
        <div class="flex justify-end gap-2">
          <n-button @click="memberModalOpen = false">关闭</n-button>
          <n-button v-if="addMemberMode" type="primary" :loading="busy" :disabled="!selectedUserIds.length" @click="confirmAddMembers">
            确认添加（{{ selectedUserIds.length }}）
          </n-button>
        </div>
      </template>
    </n-modal>
  </div>
</template>
