<template>
  <div class="app-container dev-assign">
    <!--
      开发组派发组长视角（第 2 层派发）。

      ⚠ 2026-09-20（V1.6.2）：本页的功能**已合并进「我的任务」页的同名 Tab**，
      菜单也降级成了按钮权限（只保留 assign:team 权限字符串）。
      本文件暂时保留作对照，**不再是可访问的入口**；
      要改派发组长看到的东西，改 mytask/index.vue 里的那个页签。

      审核把需求派到「开发组」之后，由这里决定走系统组还是工业化组；
      选完之后，各子组的派发人员再去派人到具体开发者。

      数据范围由后端按登录角色锁死（dev_leader），前端传什么都不影响。
    -->
    <el-alert type="info" :closable="false" show-icon class="page-tip">
      <template slot="title">
        审核派到「开发组」的需求在这里往下分派 —— 选系统组或工业化组；
        选完由该组的派发人员派人到具体开发者。
      </template>
    </el-alert>

    <el-table v-loading="loading" :data="list" size="small" border>
      <el-table-column label="需求名称" prop="fileName" min-width="220" show-overflow-tooltip>
        <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
      </el-table-column>
      <el-table-column label="需求编号" width="160" align="center">
        <!-- 旧数据可能没编号，显示 --- 而不是留空 -->
        <template slot-scope="scope">{{ scope.row.reqCode || '---' }}</template>
      </el-table-column>
      <el-table-column label="存放路径" prop="currentPath" min-width="180" show-overflow-tooltip>
        <template slot-scope="scope">{{ scope.row.currentPath || '--' }}</template>
      </el-table-column>
      <el-table-column label="审核派发人" width="120" align="center">
        <template slot-scope="scope">{{ scope.row.assignByName || '--' }}</template>
      </el-table-column>
      <el-table-column label="派发时间" width="160" align="center">
        <template slot-scope="scope">{{ parseTime(scope.row.assignTime) || '--' }}</template>
      </el-table-column>
      <el-table-column label="已派往" width="170" align="center">
        <template slot-scope="scope">
          <span v-if="!scope.row.assignedGroups" class="none-text">尚未分派</span>
          <el-tag v-for="g in splitGroups(scope.row.assignedGroups)" :key="g" size="mini" effect="plain"
            style="margin-right:4px">{{ groupLabel(g) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="120" align="center" fixed="right">
        <template slot-scope="scope">
          <!--
            已派完两个子组的行不再可点 —— 后端也会拒（判重），
            这里只是别让人白点一次。
          -->
          <el-button v-if="!isFullyAssigned(scope.row)" size="mini" type="primary" icon="el-icon-s-promotion"
            @click="handleOpenAssign(scope.row)">分派</el-button>
          <span v-else class="done-text">已分派完</span>
        </template>
      </el-table-column>
    </el-table>

    <div v-if="!loading && !list.length" class="empty-tip">
      当前没有待分派的需求
    </div>

    <!-- 分派弹窗：已派过的组显示但不可选 -->
    <el-dialog title="分派到开发组" :visible.sync="assignVisible" width="480px" append-to-body
      :close-on-click-modal="false">
      <el-form label-width="90px">
        <el-form-item label="需求名称">
          <span class="check-file-name">{{ form.fileName || '--' }}</span>
        </el-form-item>
        <el-form-item label="派往">
          <el-checkbox-group v-model="form.groupCodes">
            <el-checkbox v-for="g in subGroupOptions" :key="g.code" :label="g.code"
              :disabled="isAssigned(g.code)">
              {{ g.label }}
              <span v-if="isAssigned(g.code)" class="assigned-hint">（已派发）</span>
            </el-checkbox>
          </el-checkbox-group>
          <div class="tip-text">
            可多选；已派发的组置灰，不可重复派。<br>
            派完后由该组的派发人员派人到具体开发者。
          </div>
        </el-form-item>
        <el-form-item label="派发说明">
          <el-input v-model="form.remark" type="textarea" :rows="3" maxlength="500" show-word-limit
            placeholder="可选" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="assignSubmitting" @click="submitAssign">确定</el-button>
        <el-button @click="assignVisible = false">取消</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import { listPendingSubAssigns, assignReqTeam } from '@/api/fileversion/reqcenter'

// 组编码 → 中文名。与后端 DevGroupEnum 的 label 保持一致。
const GROUP_LABELS = {
  data: '数据组',
  develop: '开发组',
  system: '系统组',
  industrial: '工业化组'
}

// 开发组的下辖组 —— 第 2 层的可选去向。与后端 DevGroupEnum.subGroupsOf('develop') 一致。
const SUB_GROUPS = [
  { code: 'system', label: '系统组' },
  { code: 'industrial', label: '工业化组' }
]

export default {
  name: 'DevAssign',
  data() {
    return {
      loading: false,
      list: [],
      subGroupOptions: SUB_GROUPS,
      // 分派弹窗
      assignVisible: false,
      assignSubmitting: false,
      current: null,
      form: { fileId: null, fileName: '', groupCodes: [], remark: '' }
    }
  },
  created() {
    this.getList()
  },
  methods: {
    getList() {
      this.loading = true
      listPendingSubAssigns('develop').then(res => {
        this.list = res.data || []
      }).catch(() => {
        this.list = []
      }).finally(() => {
        this.loading = false
      })
    },
    groupLabel(code) {
      return GROUP_LABELS[code] || code || '--'
    },
    /** assignedGroups 是逗号分隔的组编码串（后端聚合），空串表示一个都没派 */
    splitGroups(assignedGroups) {
      if (!assignedGroups) {
        return []
      }
      return String(assignedGroups).split(',').filter(Boolean)
    },
    /** 当前行的需求是否已经派到了某个子组 */
    isAssigned(code) {
      const row = this.current
      if (!row) {
        return false
      }
      return this.splitGroups(row.assignedGroups).indexOf(code) >= 0
    },
    /** 两个子组都派过了 —— 这一行没有待办 */
    isFullyAssigned(row) {
      const assigned = this.splitGroups(row.assignedGroups)
      return SUB_GROUPS.every(g => assigned.indexOf(g.code) >= 0)
    },
    /** 打开分派弹窗 */
    handleOpenAssign(row) {
      this.current = row
      this.form = {
        fileId: row.fileId,
        fileName: row.fileName,
        groupCodes: [],
        remark: ''
      }
      this.assignVisible = true
    },
    /** 提交分派（第 2 层） */
    submitAssign() {
      if (!this.form.groupCodes || !this.form.groupCodes.length) {
        this.$message.warning('请至少选择一个组（系统组 / 工业化组）')
        return
      }
      // 已派过的组理论上点不动，但多选组件的值仍可能被程序改，这里再挡一道
      const dup = this.form.groupCodes.find(c => this.isAssigned(c))
      if (dup) {
        this.$message.warning('「' + this.groupLabel(dup) + '」已经派发过，请勿重复派发')
        return
      }
      this.assignSubmitting = true
      assignReqTeam(this.form.fileId, this.form.groupCodes, this.form.remark)
        .then(() => {
          this.$modal.msgSuccess('分派成功')
          this.assignVisible = false
          this.getList()
        }).catch(() => {}).finally(() => {
          this.assignSubmitting = false
        })
    }
  }
}
</script>

<style scoped>
.dev-assign .page-tip {
  margin-bottom: 12px;
}

.dev-assign .check-file-name {
  color: #172B4D;
  font-weight: 500;
}

.dev-assign .none-text {
  color: #8993A4;
  font-size: 13px;
}

.dev-assign .done-text {
  color: #67C23A;
  font-size: 13px;
}

.dev-assign .assigned-hint {
  color: #8993A4;
  font-size: 12px;
}

.dev-assign .tip-text {
  margin-top: 6px;
  color: #8993A4;
  font-size: 12px;
  line-height: 1.5;
}

.dev-assign .empty-tip {
  margin-top: 16px;
  text-align: center;
  color: #8993A4;
  font-size: 13px;
}
</style>
