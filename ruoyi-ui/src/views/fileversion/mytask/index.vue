<template>
  <div class="app-container my-task">
    <!--
      页面分工（2026-09-20）：
        我的任务   —— 开发人员的过程清单 + 派发人员的待验收（原有，未改动）
        待派人     —— 叶子组派发人员：本组已派到、还没派人
        开发组派发 —— 开发组派发组长：审核已派到开发组、未分到子组

      派发人员的全部业务操作都在本页完成 —— 需求中心将只对审核角色开放。
      三个 Tab 各自按权限显示，彼此不重合，差异直接摆在页签上。
    -->
    <el-tabs v-model="activeTab" class="mytask-tabs">
      <el-tab-pane label="我的任务" name="myTask">
    <!--
      T27 派发待办：验收是两级的 ——
        一级  组派发人员（system_leader / industrial_leader / data_leader）验收**过程**；
        二级  开发组派发组长（dev_leader）验收**整条线**。
      不是派发人员的用户两个列表都是空的，整块不渲染。
      派发人员的业务操作就都在这一页完成。
    -->
    <div v-if="verifyProcesses.length || verifyLines.length" class="verify-section">
      <div class="section-title">
        待我验收
        <el-tag v-if="verifyProcesses.length" size="mini" type="warning" effect="plain">
          {{ verifyProcesses.length }} 个过程
        </el-tag>
        <el-tag v-if="verifyLines.length" size="mini" type="primary" effect="plain">
          {{ verifyLines.length }} 条线
        </el-tag>
      </div>

      <!-- 一级验收：组派发人员验过程 -->
      <el-table v-if="verifyProcesses.length" v-loading="verifyLoading" :data="verifyProcesses"
        size="small" border>
        <el-table-column label="需求名称" prop="fileName" min-width="200" show-overflow-tooltip>
          <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
        </el-table-column>
        <el-table-column label="需求编号" width="150" align="center">
          <template slot-scope="scope">{{ scope.row.reqCode || '---' }}</template>
        </el-table-column>
        <el-table-column label="支线" width="120" align="center">
          <template slot-scope="scope">
            <el-tag size="mini" effect="plain">{{ lineLabel(scope.row.lineType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="过程" min-width="160">
          <template slot-scope="scope">{{ scope.row.seqNo }}. {{ scope.row.processName }}</template>
        </el-table-column>
        <el-table-column label="提交人" width="110" align="center">
          <template slot-scope="scope">{{ scope.row.devUserName || '--' }}</template>
        </el-table-column>
        <el-table-column label="开发说明" min-width="140" show-overflow-tooltip>
          <template slot-scope="scope">{{ scope.row.devRemark || '--' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="140" align="center" fixed="right">
          <template slot-scope="scope">
            <el-button size="mini" type="primary"
              @click="handleVerifyProcess(scope.row, true)">通过</el-button>
            <el-button size="mini" @click="handleVerifyProcess(scope.row, false)">退回</el-button>
          </template>
        </el-table-column>
      </el-table>

      <!-- 二级验收：开发组派发组长验整线 -->
      <el-table v-if="verifyLines.length" v-loading="verifyLoading" :data="verifyLines"
        size="small" border style="margin-top:10px">
        <el-table-column label="需求名称" prop="fileName" min-width="200" show-overflow-tooltip>
          <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
        </el-table-column>
        <el-table-column label="需求编号" width="150" align="center">
          <template slot-scope="scope">{{ scope.row.reqCode || '---' }}</template>
        </el-table-column>
        <el-table-column label="支线" width="130" align="center">
          <template slot-scope="scope">
            <el-tag size="mini" type="success" effect="plain">{{ lineLabel(scope.row.lineType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="开发人员" width="110" align="center">
          <template slot-scope="scope">{{ scope.row.devUserNickName || '--' }}</template>
        </el-table-column>
        <el-table-column label="过程数" width="80" align="center">
          <template slot-scope="scope">{{ scope.row.processCount || 0 }}</template>
        </el-table-column>
        <el-table-column label="说明" min-width="160">
          <template slot-scope="scope">该线过程已全部验收完毕，待你验收整条线</template>
        </el-table-column>
        <el-table-column label="操作" width="100" align="center" fixed="right">
          <template slot-scope="scope">
            <el-button size="mini" type="primary"
              @click="handleVerifyLine(scope.row)">验收</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!--
      开发人员视角：派给我的过程清单。
      数据范围由后端按登录用户锁死（dev_user_id），前端无需也无法指定。
    -->
    <el-tabs v-model="activeStatus" @tab-click="handleStatusChange">
      <el-tab-pane v-for="t in statusTabs" :key="t.value" :label="t.label" :name="t.value" />
    </el-tabs>

    <el-table v-loading="loading" :data="list" size="small" border>
      <el-table-column label="需求名称" prop="fileName" min-width="220" show-overflow-tooltip>
        <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
      </el-table-column>
      <el-table-column label="需求编号" width="160" align="center">
        <!-- 旧数据可能没编号，显示 --- 而不是留空 -->
        <template slot-scope="scope">{{ scope.row.reqCode || '---' }}</template>
      </el-table-column>
      <el-table-column label="线路" width="130" align="center">
        <template slot-scope="scope">
          <el-tag size="mini" effect="plain">{{ lineLabel(scope.row.lineType) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="过程" min-width="200">
        <template slot-scope="scope">
          <span>{{ scope.row.seqNo }}. {{ scope.row.processName }}</span>
          <el-tag v-if="scope.row.needAttach === '1'" size="mini" type="warning" effect="plain"
            style="margin-left:6px">需附件</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="100" align="center">
        <template slot-scope="scope">
          <el-tag :type="statusType(scope.row.status)" size="mini">{{ statusLabel(scope.row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="说明 / 意见" min-width="180" show-overflow-tooltip>
        <template slot-scope="scope">
          <span v-if="scope.row.status === '2' && scope.row.verifyRemark">{{ scope.row.verifyRemark }}</span>
          <span v-else-if="scope.row.devRemark">{{ scope.row.devRemark }}</span>
          <span v-else>--</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="150" align="center" fixed="right">
        <template slot-scope="scope">
          <!--
            只有「未开始」能点。已提交的等验收，已完成的不用再动。
            这里没有加 v-hasPermi：后端 /req/process/complete 已有 @PreAuthorize 把关。
          -->
          <el-button v-if="scope.row.status === '0'" key="btn-finish" size="mini" type="primary"
            icon="el-icon-check" @click="handleComplete(scope.row)">完成</el-button>
          <span v-else-if="scope.row.status === '1'" class="waiting-text">等待验收</span>
          <span v-else class="done-text">已完成</span>
        </template>
      </el-table-column>
    </el-table>

    <div v-if="!loading && !list.length" class="empty-tip">
      当前没有需要处理的任务
    </div>

    <!-- 完成弹窗：需附件的过程必须传附件 -->
    <el-dialog title="提交完成" :visible.sync="completeVisible" width="520px" append-to-body
      :close-on-click-modal="false">
      <el-form ref="completeForm" :model="completeForm" label-width="100px">
        <el-form-item label="需求">
          <span class="check-file-name">{{ completeForm.fileName || '--' }}</span>
        </el-form-item>
        <el-form-item label="过程">
          <span class="check-file-name">{{ completeForm.processName }}</span>
        </el-form-item>
        <el-form-item :label="completeForm.needAttach === '1' ? '附件' : '附件（可选）'"
          :required="completeForm.needAttach === '1'">
          <el-upload ref="attachUpload" action="#" :auto-upload="false" :limit="1"
            :file-list="attachFileList" :on-change="onAttachChange" :on-remove="onAttachRemove"
            :on-exceed="onAttachExceed">
            <el-button size="mini" icon="el-icon-upload2">选择文件</el-button>
          </el-upload>
          <div class="tip-text">
            {{ completeForm.needAttach === '1' ? '该过程必须上传附件才能提交。' : '可不传。' }}
          </div>
        </el-form-item>
        <el-form-item label="开发说明">
          <el-input v-model="completeForm.remark" type="textarea" :rows="3" maxlength="500" show-word-limit
            placeholder="可选。会记入过程记录" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="submitting" @click="submitComplete">提交</el-button>
        <el-button @click="completeVisible = false">取消</el-button>
      </div>
    </el-dialog>
      </el-tab-pane>

      <!-- 待派人：叶子组派发人员（system_leader / industrial_leader / data_leader） -->
      <el-tab-pane v-if="canAssignStaff" label="待派人" name="pendingAssign">
        <el-table v-loading="dispatcherLoading" :data="pendingAssign" size="small" border>
          <el-table-column label="需求名称" prop="fileName" min-width="220" show-overflow-tooltip>
            <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
          </el-table-column>
          <el-table-column label="需求编号" width="160" align="center">
            <template slot-scope="scope">{{ scope.row.reqCode || '---' }}</template>
          </el-table-column>
          <el-table-column label="存放路径" prop="currentPath" min-width="180" show-overflow-tooltip>
            <template slot-scope="scope">{{ scope.row.currentPath || '--' }}</template>
          </el-table-column>
          <el-table-column label="审核派发人" width="120" align="center">
            <template slot-scope="scope">{{ scope.row.assignByName || '--' }}</template>
          </el-table-column>
          <el-table-column label="操作" width="100" align="center" fixed="right">
            <template slot-scope="scope">
              <el-button size="mini" type="primary"
                @click="handleOpenStaff(scope.row)">派人</el-button>
            </template>
          </el-table-column>
        </el-table>
        <div v-if="!dispatcherLoading && !pendingAssign.length" class="empty-tip">
          当前没有待派人需求
        </div>
      </el-tab-pane>

      <!-- 开发组派发：仅开发组派发组长可见（dev_leader / assign:team） -->
      <el-tab-pane v-if="canDevAssign" label="开发组派发" name="devAssign">
        <el-alert type="info" :closable="false" show-icon class="tab-tip">
          <template slot="title">
            审核派到「开发组」的需求在这里往下分派 —— 选系统组或工业化组；
            选完由该组的派发人员派人到具体开发者。
          </template>
        </el-alert>
        <el-table v-loading="dispatcherLoading" :data="pendingSubAssign" size="small" border>
          <el-table-column label="需求名称" prop="fileName" min-width="220" show-overflow-tooltip>
            <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
          </el-table-column>
          <el-table-column label="需求编号" width="160" align="center">
            <template slot-scope="scope">{{ scope.row.reqCode || '---' }}</template>
          </el-table-column>
          <el-table-column label="存放路径" prop="currentPath" min-width="180" show-overflow-tooltip>
            <template slot-scope="scope">{{ scope.row.currentPath || '--' }}</template>
          </el-table-column>
          <el-table-column label="审核派发人" width="120" align="center">
            <template slot-scope="scope">{{ scope.row.assignByName || '--' }}</template>
          </el-table-column>
          <el-table-column label="已派往" width="170" align="center">
            <template slot-scope="scope">
              <span v-if="!scope.row.assignedGroups" class="none-text">尚未分派</span>
              <el-tag v-for="g in splitGroups(scope.row.assignedGroups)" :key="g" size="mini"
                effect="plain" style="margin-right:4px">{{ groupLabel(g) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="110" align="center" fixed="right">
            <template slot-scope="scope">
              <el-button v-if="!isFullyAssigned(scope.row)" size="mini" type="primary"
                @click="handleOpenTeamAssign(scope.row)">分派</el-button>
              <span v-else class="done-text">已分派完</span>
            </template>
          </el-table-column>
        </el-table>
        <div v-if="!dispatcherLoading && !pendingSubAssign.length" class="empty-tip">
          当前没有待分派需求
        </div>
      </el-tab-pane>
    </el-tabs>

    <!-- 派人弹窗（从需求中心搬来，派发人员不再需要进需求中心） -->
    <el-dialog title="派发给开发人员" :visible.sync="staffVisible" width="480px" append-to-body
      :close-on-click-modal="false">
      <el-form label-width="90px">
        <el-form-item label="需求名称">
          <span class="check-file-name">{{ staffForm.fileName || '--' }}</span>
        </el-form-item>
        <el-form-item label="开发组">
          <el-radio-group v-model="staffForm.groupCode" @change="onStaffGroupChange">
            <el-radio label="system">系统组</el-radio>
            <el-radio label="industrial">工业化组</el-radio>
            <el-radio label="data">数据组</el-radio>
          </el-radio-group>
          <div class="tip-text">只能派发本人所属组；派人后会按支线生成全部过程记录。</div>
        </el-form-item>
        <el-form-item v-for="item in staffForm.lines" :key="item.lineType" :label="item.label">
          <el-select v-model="item.devUserId" filterable placeholder="选择开发人员"
            style="width: 100%" :loading="devUserLoading">
            <el-option v-for="u in devUserOptions" :key="u.userId"
              :label="u.nickName ? (u.nickName + '（' + u.userName + '）') : u.userName" :value="u.userId" />
          </el-select>
        </el-form-item>
        <div v-if="!devUserLoading && !devUserOptions.length" class="tip-text" style="padding-left:90px">
          该组暂无可派发的开发人员（需先为用户分配成员角色）
        </div>
        <el-form-item label="派发说明">
          <el-input v-model="staffForm.remark" type="textarea" :rows="3" maxlength="500"
            show-word-limit placeholder="可选" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="staffSubmitting" @click="submitStaff">确定</el-button>
        <el-button @click="staffVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- 分派弹窗（第 2 层，从开发组派发页搬来） -->
    <el-dialog title="分派到开发组" :visible.sync="teamAssignVisible" width="480px" append-to-body
      :close-on-click-modal="false">
      <el-form label-width="90px">
        <el-form-item label="需求名称">
          <span class="check-file-name">{{ teamAssignForm.fileName || '--' }}</span>
        </el-form-item>
        <el-form-item label="派往">
          <el-checkbox-group v-model="teamAssignForm.groupCodes">
            <el-checkbox v-for="g in subGroupOptions" :key="g.code" :label="g.code"
              :disabled="isAssignedGroup(g.code)">
              {{ g.label }}
              <span v-if="isAssignedGroup(g.code)" class="assigned-hint">（已派发）</span>
            </el-checkbox>
          </el-checkbox-group>
          <div class="tip-text">
            可多选；已派发的组置灰，不可重复派。<br>
            派完后由该组的派发人员派人到具体开发者。
          </div>
        </el-form-item>
        <el-form-item label="派发说明">
          <el-input v-model="teamAssignForm.remark" type="textarea" :rows="3" maxlength="500"
            show-word-limit placeholder="可选" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="teamAssignSubmitting" @click="submitTeamAssign">确定</el-button>
        <el-button @click="teamAssignVisible = false">取消</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import { listMyTasks, completeProcess, myDispatcherTasks, verifyProcess, verifyAssign } from '@/api/fileversion/mytask'
import { listDevUsers, assignReqStaff, assignReqTeam } from '@/api/fileversion/reqcenter'
import { checkPermi } from '@/utils/permission'

// 线路编码 → 中文名。与后端 DevLineEnum 的 label 保持一致。
const LINE_LABELS = {
  system: '系统线',
  data: '数据组',
  industrial_dev: '工业化线·开发',
  industrial_test: '工业化线·测试'
}

// 组 → 支线的映射（派人弹窗用），与后端 DevGroupEnum / DevLineEnum 保持一致。
// 工业化组有两条支线，所以会出两个选人框。
const GROUP_LINES = {
  system: [{ lineType: 'system', label: '系统线' }],
  industrial: [
    { lineType: 'industrial_dev', label: '工业化线·开发' },
    { lineType: 'industrial_test', label: '工业化线·测试' }
  ],
  data: [{ lineType: 'data', label: '数据组线' }]
}

// 组编码 → 中文名（开发组派发页显示「已派往」用）
const GROUP_LABELS = {
  data: '数据组',
  develop: '开发组',
  system: '系统组',
  industrial: '工业化组'
}

// 开发组的下辖组 —— 第 2 层派发的可选去向
const SUB_GROUPS = [
  { code: 'system', label: '系统组' },
  { code: 'industrial', label: '工业化组' }
]

export default {
  name: 'MyTask',
  data() {
    return {
      loading: false,
      list: [],
      // 与后端过程状态一致：0 未开始 / 1 待验收 / 2 已完成
      statusTabs: [
        { value: '0', label: '待完成' },
        { value: '1', label: '待验收' },
        { value: '2', label: '已完成' },
        { value: 'all', label: '全部' }
      ],
      activeStatus: '0',
      // 外层页签：我的任务 / 待派人 / 开发组派发
      activeTab: 'myTask',
      // T27：派发待办（一级验收的过程 / 二级验收的线）
      verifyLoading: false,
      verifyProcesses: [],
      verifyLines: [],
      // 派发待办：待派人 / 待分派
      dispatcherLoading: false,
      pendingAssign: [],
      pendingSubAssign: [],
      // 派人弹窗（从需求中心搬来）
      staffVisible: false,
      staffSubmitting: false,
      devUserLoading: false,
      devUserOptions: [],
      staffForm: { fileId: null, fileName: '', groupCode: 'system', lines: [], remark: '' },
      // 分派弹窗（第 2 层，从开发组派发页搬来）
      teamAssignVisible: false,
      teamAssignSubmitting: false,
      teamAssignRow: null,
      subGroupOptions: SUB_GROUPS,
      teamAssignForm: { fileId: null, fileName: '', groupCodes: [], remark: '' },
      // 完成弹窗
      completeVisible: false,
      submitting: false,
      attachFileList: [],
      completeForm: { processId: null, fileName: '', processName: '', needAttach: '0', lineType: '', remark: '' }
    }
  },
  computed: {
    /** 叶子组派发人员？（决定「待派人」页签是否出现） */
    canAssignStaff() {
      return checkPermi(['system:file:assign:staff'])
    },
    /** 开发组派发组长？（决定「开发组派发」页签是否出现） */
    canDevAssign() {
      return checkPermi(['system:file:assign:team'])
    }
  },
  created() {
    this.getList()
    this.getDispatcherTasks()
  },
  methods: {
    getList() {
      this.loading = true
      listMyTasks(this.activeStatus === 'all' ? null : this.activeStatus).then(res => {
        this.list = res.data || []
      }).catch(() => {
        this.list = []
      }).finally(() => {
        this.loading = false
      })
    },
    handleStatusChange() {
      this.getList()
    },
    /**
     * 加载派发人员待办（T27 / 2026-09-20）。
     * <p>
     * 一次拿到四类：待派人、待分派、待验收过程、待验收线。
     * 不是派发人员的话四者皆空，相应页签不渲染。
     */
    getDispatcherTasks() {
      this.verifyLoading = true
      this.dispatcherLoading = true
      myDispatcherTasks().then(res => {
        const data = res.data || {}
        this.verifyProcesses = data.processes || []
        this.verifyLines = data.lines || []
        this.pendingAssign = data.pendingAssign || []
        this.pendingSubAssign = data.pendingSubAssign || []
      }).catch(() => {
        this.verifyProcesses = []
        this.verifyLines = []
        this.pendingAssign = []
        this.pendingSubAssign = []
      }).finally(() => {
        this.verifyLoading = false
        this.dispatcherLoading = false
      })
    },

    /* ---------- 派人（叶子组派发人员） ---------- */

    /** 打开派人弹窗 */
    handleOpenStaff(row) {
      this.staffForm = {
        fileId: row.fileId,
        fileName: row.fileName,
        groupCode: 'system',
        lines: [],
        remark: ''
      }
      this.staffVisible = true
      this.onStaffGroupChange('system')
    },
    /** 切换组：按该组的支线重建选人行，并加载该组开发人员 */
    onStaffGroupChange(groupCode) {
      this.staffForm.lines = (GROUP_LINES[groupCode] || []).map(l => ({
        lineType: l.lineType,
        label: l.label,
        devUserId: null
      }))
      this.devUserOptions = []
      this.loadDevUsers(groupCode)
    },
    /** 按组加载开发人员（后端已按角色过滤） */
    loadDevUsers(groupCode) {
      this.devUserLoading = true
      listDevUsers(groupCode).then(res => {
        this.devUserOptions = res.data || []
      }).catch(() => {
        this.devUserOptions = []
      }).finally(() => {
        this.devUserLoading = false
      })
    },
    /** 提交派人（可一次派多条支线、各派不同的人） */
    submitStaff() {
      const lines = this.staffForm.lines || []
      if (!lines.length) {
        this.$message.warning('请选择开发组')
        return
      }
      const missing = lines.find(l => !l.devUserId)
      if (missing) {
        this.$message.warning('请为「' + missing.label + '」选择开发人员')
        return
      }
      this.staffSubmitting = true
      assignReqStaff(
        this.staffForm.fileId,
        lines.map(l => l.lineType),
        lines.map(l => l.devUserId),
        this.staffForm.remark
      ).then(() => {
        this.$modal.msgSuccess('派发成功')
        this.staffVisible = false
        this.getDispatcherTasks()
      }).catch(() => {}).finally(() => {
        this.staffSubmitting = false
      })
    },

    /* ---------- 分派（开发组派发组长，第 2 层） ---------- */

    handleOpenTeamAssign(row) {
      this.teamAssignRow = row
      this.teamAssignForm = {
        fileId: row.fileId,
        fileName: row.fileName,
        groupCodes: [],
        remark: ''
      }
      this.teamAssignVisible = true
    },
    /** assignedGroups 是逗号分隔的组编码串（后端聚合），空串表示一个都没派 */
    splitGroups(assignedGroups) {
      if (!assignedGroups) {
        return []
      }
      return String(assignedGroups).split(',').filter(Boolean)
    },
    groupLabel(code) {
      return GROUP_LABELS[code] || code || '--'
    },
    isAssignedGroup(code) {
      const row = this.teamAssignRow
      return row ? this.splitGroups(row.assignedGroups).indexOf(code) >= 0 : false
    },
    isFullyAssigned(row) {
      const assigned = this.splitGroups(row.assignedGroups)
      return SUB_GROUPS.every(g => assigned.indexOf(g.code) >= 0)
    },
    submitTeamAssign() {
      if (!this.teamAssignForm.groupCodes || !this.teamAssignForm.groupCodes.length) {
        this.$message.warning('请至少选择一个组（系统组 / 工业化组）')
        return
      }
      const dup = this.teamAssignForm.groupCodes.find(c => this.isAssignedGroup(c))
      if (dup) {
        this.$message.warning('「' + this.groupLabel(dup) + '」已经派发过，请勿重复派发')
        return
      }
      this.teamAssignSubmitting = true
      assignReqTeam(this.teamAssignForm.fileId, this.teamAssignForm.groupCodes, this.teamAssignForm.remark)
        .then(() => {
          this.$modal.msgSuccess('分派成功')
          this.teamAssignVisible = false
          this.getDispatcherTasks()
        }).catch(() => {}).finally(() => {
          this.teamAssignSubmitting = false
        })
    },
    /** 一级验收：组派发人员验收过程 */
    handleVerifyProcess(row, pass) {
      const tip = pass
        ? '确认验收通过「' + row.processName + '」？'
        : '确认退回？开发人员需要重新提交该过程。'
      this.$modal.confirm(tip).then(() => {
        return verifyProcess(row.processId, pass, null)
      }).then(res => {
        this.$message.success((res && res.msg) || '已处理')
        this.getDispatcherTasks()
        this.getList()
      }).catch(() => {})
    },
    /** 二级验收：开发组派发组长验收整条线 */
    handleVerifyLine(row) {
      this.$modal.confirm('确认验收通过「' + this.lineLabel(row.lineType) + '」整条线？')
        .then(() => {
          return verifyAssign(row.assignId, true, null)
        }).then(res => {
          this.$message.success((res && res.msg) || '已验收')
          this.getDispatcherTasks()
          this.getList()
        }).catch(() => {})
    },
    lineLabel(code) {
      return LINE_LABELS[code] || code || '--'
    },
    statusLabel(status) {
      return { '0': '待完成', '1': '待验收', '2': '已完成' }[status] || status
    },
    statusType(status) {
      return { '0': 'warning', '1': 'primary', '2': 'success' }[status] || 'info'
    },
    /** 打开完成弹窗 */
    handleComplete(row) {
      this.completeForm = {
        processId: row.processId,
        fileName: row.fileName,
        processName: (row.seqNo ? row.seqNo + '. ' : '') + row.processName,
        needAttach: row.needAttach || '0',
        lineType: row.lineType || '',
        remark: ''
      }
      this.attachFileList = []
      this.completeVisible = true
      this.$nextTick(() => {
        this.$refs.attachUpload && this.$refs.attachUpload.clearFiles()
      })
    },
    onAttachChange(file, fileList) {
      // :limit="1" 只管计数，拖多个进来时 on-change 仍会收到多个，这里再截一道
      if (fileList.length > 1) {
        fileList.splice(0, fileList.length - 1)
      }
      this.attachFileList = fileList
    },
    onAttachRemove(file, fileList) {
      this.attachFileList = fileList
    },
    onAttachExceed() {
      this.$message.warning('只能上传一个附件')
    },
    /** 提交完成 */
    submitComplete() {
      const picked = this.attachFileList[0]
      const file = picked && picked.raw
      if (this.completeForm.needAttach === '1' && !file) {
        this.$message.warning('该过程需要上传附件后才能提交')
        return
      }
      // 数据组线是自助式的：点完成即结束，不经过验收（2026-09-20）
      const selfService = this.completeForm.lineType === 'data'
      this.$modal.confirm(selfService
        ? '确认完成？「数据组线」不需要验收，完成后这条线即结束。'
        : '确认提交？提交后由派发人员验收，通过才算完成。').then(() => {
        const formData = new FormData()
        formData.append('processId', this.completeForm.processId)
        if (this.completeForm.remark) {
          formData.append('remark', this.completeForm.remark)
        }
        if (file) {
          formData.append('file', file)
        }
        this.submitting = true
        completeProcess(formData).then(res => {
          this.$message.success((res && res.msg) || '已提交，等待验收')
          this.completeVisible = false
          this.getList()
        }).catch(() => {}).finally(() => {
          this.submitting = false
        })
      }).catch(() => {})
    }
  }
}
</script>

<style scoped>
    mytask-tabs >>> .el-tabs__header {
  margin-bottom: 12px;
}

.my-task .tab-tip {
  margin-bottom: 12px;
}

.my-task .check-file-name {
  color: #172B4D;
  font-weight: 500;
}

.my-task .none-text {
  color: #8993A4;
  font-size: 13px;
}

.my-task .assigned-hint {
  color: #8993A4;
  font-size: 12px;
}

.my-task .tip-text {
  margin-top: 6px;
  color: #8993A4;
  font-size: 12px;
  line-height: 1.5;
}

.my-task .verify-section {
  margin-bottom: 18px;
  padding-bottom: 14px;
  border-bottom: 1px dashed #DCDFE6;
}

.my-task .section-title {
  margin-bottom: 8px;
  color: #172B4D;
  font-size: 14px;
  font-weight: 600;
}

.my-task .section-title .el-tag {
  margin-left: 6px;
}

.my-task .waiting-text {
  color: #409EFF;
  font-size: 13px;
}

.my-task .done-text {
  color: #67C23A;
  font-size: 13px;
}

.my-task .check-file-name {
  color: #172B4D;
  font-weight: 500;
}

.my-task .tip-text {
  margin-top: 6px;
  color: #8993A4;
  font-size: 12px;
  line-height: 1.5;
}

.my-task .empty-tip {
  margin-top: 16px;
  text-align: center;
  color: #8993A4;
  font-size: 13px;
}
</style>
