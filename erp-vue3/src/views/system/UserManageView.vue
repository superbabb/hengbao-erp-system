<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { KeyRound, Plus, RefreshCw, RotateCcw, Search, ShieldCheck, Trash2, UserCog } from 'lucide-vue-next'
import {
  NButton,
  NCheckbox,
  NCheckboxGroup,
  NEmpty,
  NForm,
  NFormItem,
  NInput,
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

const canAdd = computed(() => auth.hasPermission('system:user:add'))
const canEdit = computed(() => auth.hasPermission('system:user:edit'))
const canRemove = computed(() => auth.hasPermission('system:user:remove'))
const canResetPwd = computed(() => auth.hasPermission('system:user:resetPwd'))

const loading = ref(false)
const busy = ref(false)
const loadError = ref('')
const rows = ref<SysUserRecord[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)

const query = reactive({
  userName: '',
  phonenumber: '',
  status: null as string | null,
})

const rowOffset = computed(() => (page.value - 1) * pageSize.value)

function firstLine(err: unknown, fallback: string): string {
  return err instanceof Error ? err.message.split(/\r?\n/)[0] || fallback : fallback
}

function isAdminUser(row: SysUserRecord): boolean {
  return Number(row.userId) === 1 || row.admin === true
}

async function loadUsers(nextPage = page.value) {
  page.value = nextPage
  loading.value = true
  loadError.value = ''
  try {
    const res = await systemApi.listUsers({
      pageNum: page.value,
      pageSize: pageSize.value,
      userName: query.userName.trim() || undefined,
      phonenumber: query.phonenumber.trim() || undefined,
      status: query.status || undefined,
    })
    rows.value = res.rows ?? []
    total.value = Number(res.total) || 0
  } catch (err) {
    loadError.value = firstLine(err, '用户列表加载失败')
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function resetQuery() {
  query.userName = ''
  query.phonenumber = ''
  query.status = null
  void loadUsers(1)
}

function onPageSizeChange(size: number) {
  pageSize.value = size
  void loadUsers(1)
}

// 新增 / 编辑弹窗
const formOpen = ref(false)
const formLoading = ref(false)
const editingId = ref<number | null>(null)
const roleOptions = ref<SysRoleRecord[]>([])
const form = reactive({
  userName: '',
  nickName: '',
  password: '',
  phonenumber: '',
  email: '',
  sex: '0' as '0' | '1' | '2',
  status: '0' as '0' | '1',
  roleIds: [] as number[],
  remark: '',
})

async function openCreate() {
  editingId.value = null
  Object.assign(form, {
    userName: '',
    nickName: '',
    password: '',
    phonenumber: '',
    email: '',
    sex: '0',
    status: '0',
    roleIds: [],
    remark: '',
  })
  formOpen.value = true
  formLoading.value = true
  try {
    const res = await systemApi.getUser()
    roleOptions.value = res.roles ?? []
  } catch (err) {
    message.error(firstLine(err, '加载角色选项失败'))
  } finally {
    formLoading.value = false
  }
}

async function openEdit(row: SysUserRecord) {
  editingId.value = row.userId
  formOpen.value = true
  formLoading.value = true
  try {
    const res = await systemApi.getUser(row.userId)
    const detail = res.data ?? row
    roleOptions.value = res.roles ?? []
    Object.assign(form, {
      userName: detail.userName,
      nickName: detail.nickName,
      password: '',
      phonenumber: detail.phonenumber || '',
      email: detail.email || '',
      sex: (detail.sex || '0') as '0' | '1' | '2',
      status: (detail.status || '0') as '0' | '1',
      roleIds: [...(res.roleIds ?? [])],
      remark: detail.remark || '',
    })
  } catch (err) {
    formOpen.value = false
    message.error(firstLine(err, '加载用户详情失败'))
  } finally {
    formLoading.value = false
  }
}

async function submitForm() {
  if (!form.nickName.trim()) return message.warning('请输入用户昵称')
  if (editingId.value === null) {
    if (!form.userName.trim()) return message.warning('请输入登录账号')
    if (!form.password.trim()) return message.warning('请输入初始密码')
  }
  busy.value = true
  try {
    if (editingId.value === null) {
      await systemApi.addUser({
        userName: form.userName.trim(),
        nickName: form.nickName.trim(),
        password: form.password.trim(),
        phonenumber: form.phonenumber.trim(),
        email: form.email.trim(),
        sex: form.sex,
        status: form.status,
        roleIds: form.roleIds,
        remark: form.remark.trim(),
      })
      message.success('已新增用户')
    } else {
      await systemApi.updateUser({
        userId: editingId.value,
        userName: form.userName,
        nickName: form.nickName.trim(),
        phonenumber: form.phonenumber.trim(),
        email: form.email.trim(),
        sex: form.sex,
        status: form.status,
        roleIds: form.roleIds,
        remark: form.remark.trim(),
      })
      message.success('已更新用户')
    }
    formOpen.value = false
    await loadUsers()
  } catch (err) {
    message.error(firstLine(err, '保存用户失败'))
  } finally {
    busy.value = false
  }
}

async function toggleStatus(row: SysUserRecord, next: boolean) {
  const prev = row.status
  const targetStatus: '0' | '1' = next ? '0' : '1'
  row.status = targetStatus
  try {
    await systemApi.changeUserStatus(row.userId, targetStatus)
    message.success(next ? '已启用账号' : '已停用账号')
  } catch (err) {
    row.status = prev
    message.error(firstLine(err, '修改状态失败'))
  }
}

// 重置密码弹窗
const pwdOpen = ref(false)
const pwdTarget = ref<SysUserRecord | null>(null)
const newPassword = ref('')

function openResetPwd(row: SysUserRecord) {
  pwdTarget.value = row
  newPassword.value = ''
  pwdOpen.value = true
}

async function submitResetPwd() {
  if (!pwdTarget.value) return
  if (!newPassword.value.trim() || newPassword.value.trim().length < 5) {
    return message.warning('新密码至少 5 位')
  }
  busy.value = true
  try {
    await systemApi.resetUserPwd(pwdTarget.value.userId, newPassword.value.trim())
    pwdOpen.value = false
    message.success('密码已重置')
  } catch (err) {
    message.error(firstLine(err, '重置密码失败'))
  } finally {
    busy.value = false
  }
}

// 分配角色弹窗
const roleModalOpen = ref(false)
const roleLoading = ref(false)
const roleTarget = ref<SysUserRecord | null>(null)
const authRoleList = ref<SysRoleRecord[]>([])
const checkedRoleIds = ref<number[]>([])

async function openAssignRole(row: SysUserRecord) {
  roleTarget.value = row
  roleModalOpen.value = true
  roleLoading.value = true
  try {
    const res = await systemApi.getUserAuthRole(row.userId)
    authRoleList.value = res.roles ?? []
    checkedRoleIds.value = authRoleList.value.filter((item) => item.flag).map((item) => item.roleId)
  } catch (err) {
    roleModalOpen.value = false
    message.error(firstLine(err, '加载角色授权失败'))
  } finally {
    roleLoading.value = false
  }
}

async function submitAssignRole() {
  if (!roleTarget.value) return
  busy.value = true
  try {
    await systemApi.updateUserAuthRole(roleTarget.value.userId, checkedRoleIds.value)
    roleModalOpen.value = false
    message.success('角色分配已更新')
    await loadUsers()
  } catch (err) {
    message.error(firstLine(err, '保存角色分配失败'))
  } finally {
    busy.value = false
  }
}

function removeUser(row: SysUserRecord) {
  dialog.warning({
    title: '删除用户',
    content: `确认删除账号「${row.userName}（${row.nickName}）」？`,
    positiveText: '确认删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        await systemApi.deleteUser(row.userId)
        message.success('已删除用户')
        await loadUsers()
      } catch (err) {
        message.error(firstLine(err, '删除用户失败'))
      }
    },
  })
}

onMounted(() => {
  void loadUsers(1)
})
</script>

<template>
  <div class="space-y-4">
    <section class="aura-card p-4">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div class="flex flex-wrap items-center gap-2.5">
          <n-input
            v-model:value="query.userName"
            clearable
            class="!w-52"
            placeholder="登录账号"
            aria-label="登录账号"
            @keyup.enter="loadUsers(1)"
          >
            <template #prefix>
              <Search :size="14" class="text-[var(--text-muted)]" />
            </template>
          </n-input>
          <n-input
            v-model:value="query.phonenumber"
            clearable
            class="!w-44"
            placeholder="手机号码"
            aria-label="手机号码"
            @keyup.enter="loadUsers(1)"
          />
          <n-select
            v-model:value="query.status"
            clearable
            class="!w-32"
            placeholder="账号状态"
            aria-label="账号状态"
            :options="[
              { label: '正常', value: '0' },
              { label: '停用', value: '1' },
            ]"
          />
          <n-button type="primary" secondary @click="loadUsers(1)">查询</n-button>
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
          新增用户
        </n-button>
      </div>
    </section>

    <section class="aura-card overflow-hidden p-4">
      <div v-if="loadError" class="flex flex-col items-center justify-center gap-3 py-12 text-center">
        <p class="text-[14px] font-medium text-[var(--status-danger-text)]">{{ loadError }}</p>
        <n-button secondary type="primary" @click="loadUsers()">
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
                  <th class="whitespace-nowrap">用户编号</th>
                  <th class="whitespace-nowrap">登录账号</th>
                  <th class="min-w-[140px]">用户昵称</th>
                  <th class="whitespace-nowrap">手机号码</th>
                  <th class="whitespace-nowrap">状态</th>
                  <th class="whitespace-nowrap">创建时间</th>
                  <th class="aura-col-actions">操作</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="(row, index) in rows" :key="row.userId">
                  <td class="aura-col-index">{{ rowOffset + index + 1 }}</td>
                  <td class="whitespace-nowrap font-mono tabular-nums text-[var(--text-secondary)]">
                    {{ row.userId }}
                  </td>
                  <td class="whitespace-nowrap font-mono font-medium text-[var(--text-primary)]">
                    {{ row.userName }}
                  </td>
                  <td>{{ row.nickName }}</td>
                  <td class="whitespace-nowrap font-mono tabular-nums text-[var(--text-secondary)]">
                    {{ row.phonenumber || '—' }}
                  </td>
                  <td class="whitespace-nowrap">
                    <n-switch
                      :value="row.status === '0'"
                      :disabled="isAdminUser(row) || !canEdit"
                      size="small"
                      @update:value="(val) => toggleStatus(row, val)"
                    />
                  </td>
                  <td class="whitespace-nowrap font-mono tabular-nums text-[var(--text-secondary)]">
                    {{ formatDateTime(row.createTime) }}
                  </td>
                  <td class="aura-col-actions">
                    <div v-if="!isAdminUser(row)" class="flex flex-nowrap items-center gap-1.5">
                      <n-button v-if="canEdit" size="tiny" secondary @click="openEdit(row)">
                        <template #icon><UserCog :size="12" /></template>
                        修改
                      </n-button>
                      <n-button v-if="canResetPwd" size="tiny" secondary @click="openResetPwd(row)">
                        <template #icon><KeyRound :size="12" /></template>
                        重置密码
                      </n-button>
                      <n-button v-if="canEdit" size="tiny" secondary type="primary" @click="openAssignRole(row)">
                        <template #icon><ShieldCheck :size="12" /></template>
                        角色
                      </n-button>
                      <n-button v-if="canRemove" size="tiny" secondary type="error" @click="removeUser(row)">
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
          <n-empty v-else description="暂无匹配的用户数据" class="py-12" />
        </n-spin>

        <TablePagination
          v-if="total > 0"
          :page="page"
          :page-size="pageSize"
          :total="total"
          compact
          @update:page="(p) => loadUsers(p)"
          @update:page-size="onPageSizeChange"
        />
      </div>
    </section>

    <!-- 新增 / 编辑用户弹窗 -->
    <n-modal v-model:show="formOpen" preset="card" :title="editingId === null ? '新增用户' : '修改用户'" style="width: 560px; max-width: 94vw">
      <n-spin :show="formLoading">
        <n-form label-placement="top" class="grid grid-cols-1 gap-x-4 sm:grid-cols-2">
          <n-form-item v-if="editingId === null" label="登录账号" required>
            <n-input v-model:value="form.userName" placeholder="请输入登录账号" maxlength="30" />
          </n-form-item>
          <n-form-item v-if="editingId === null" label="初始密码" required>
            <n-input v-model:value="form.password" type="password" show-password-on="click" placeholder="请输入初始密码" maxlength="20" />
          </n-form-item>
          <n-form-item label="用户昵称" required>
            <n-input v-model:value="form.nickName" placeholder="请输入用户昵称" maxlength="30" />
          </n-form-item>
          <n-form-item label="手机号码">
            <n-input v-model:value="form.phonenumber" placeholder="请输入手机号码" maxlength="11" />
          </n-form-item>
          <n-form-item label="邮箱">
            <n-input v-model:value="form.email" placeholder="请输入邮箱" maxlength="50" />
          </n-form-item>
          <n-form-item label="性别">
            <n-select
              v-model:value="form.sex"
              :options="[
                { label: '男', value: '0' },
                { label: '女', value: '1' },
                { label: '未知', value: '2' },
              ]"
            />
          </n-form-item>
          <n-form-item label="账号状态">
            <n-radio-group v-model:value="form.status">
              <n-radio value="0">正常</n-radio>
              <n-radio value="1">停用</n-radio>
            </n-radio-group>
          </n-form-item>
          <n-form-item label="角色" class="sm:col-span-2">
            <n-select
              v-model:value="form.roleIds"
              multiple
              placeholder="请选择角色"
              :options="roleOptions.map((r) => ({ label: r.roleName, value: r.roleId, disabled: r.status === '1' }))"
            />
          </n-form-item>
          <n-form-item label="备注" class="sm:col-span-2">
            <n-input v-model:value="form.remark" type="textarea" placeholder="备注信息（可选）" :rows="2" />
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

    <!-- 重置密码弹窗 -->
    <n-modal v-model:show="pwdOpen" preset="card" title="重置密码" style="width: 420px; max-width: 92vw">
      <div class="space-y-3">
        <p class="text-[13px] text-[var(--text-secondary)]">
          为账号 <span class="font-mono font-semibold text-[var(--text-primary)]">{{ pwdTarget?.userName }}</span> 设置新密码：
        </p>
        <n-input v-model:value="newPassword" type="password" show-password-on="click" placeholder="请输入新密码" />
      </div>
      <template #footer>
        <div class="flex justify-end gap-2">
          <n-button :disabled="busy" @click="pwdOpen = false">取消</n-button>
          <n-button type="primary" :loading="busy" @click="submitResetPwd">确认重置</n-button>
        </div>
      </template>
    </n-modal>

    <!-- 分配角色弹窗 -->
    <n-modal v-model:show="roleModalOpen" preset="card" title="分配角色" style="width: 500px; max-width: 92vw">
      <n-spin :show="roleLoading">
        <div class="space-y-3">
          <p class="text-[13px] text-[var(--text-secondary)]">
            当前用户：<span class="font-semibold text-[var(--text-primary)]">{{ roleTarget?.nickName }}</span>
            （<span class="font-mono">{{ roleTarget?.userName }}</span>）
          </p>
          <n-checkbox-group v-model:value="checkedRoleIds">
            <div class="grid grid-cols-1 gap-2 sm:grid-cols-2">
              <div
                v-for="role in authRoleList"
                :key="role.roleId"
                class="rounded-[8px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3 py-2"
              >
                <n-checkbox :value="role.roleId" :disabled="role.status === '1'">
                  <span>{{ role.roleName }}</span>
                  <span class="ml-1.5 font-mono text-[11px] text-[var(--text-muted)]">{{ role.roleKey }}</span>
                </n-checkbox>
              </div>
            </div>
          </n-checkbox-group>
        </div>
      </n-spin>
      <template #footer>
        <div class="flex justify-end gap-2">
          <n-button :disabled="busy" @click="roleModalOpen = false">取消</n-button>
          <n-button type="primary" :loading="busy" @click="submitAssignRole">保存分配</n-button>
        </div>
      </template>
    </n-modal>
  </div>
</template>
