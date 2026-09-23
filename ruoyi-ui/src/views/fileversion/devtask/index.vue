<template>
  <div class="app-container dev-task">
    <!-- 筛选：与「待结单页」共用同一套查询，排序口径也一致（期望完成时间升序、空值最后） -->
    <el-form :model="query" :inline="true" size="small" class="filter-bar">
      <el-form-item label="任务编号">
        <el-input v-model="query.taskNo" placeholder="模糊" clearable style="width: 140px"
          @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item label="项目名称">
        <el-input v-model="query.projectName" placeholder="模糊" clearable style="width: 160px"
          @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item label="分类">
        <el-select v-model="query.category" placeholder="全部" clearable style="width: 120px">
          <el-option v-for="d in categoryOptions" :key="d.dictValue" :label="d.dictLabel" :value="d.dictValue" />
        </el-select>
      </el-form-item>
      <el-form-item label="项目类型">
        <el-select v-model="query.projectType" placeholder="全部" clearable style="width: 120px">
          <el-option v-for="d in typeOptions" :key="d.dictValue" :label="d.dictLabel" :value="d.dictValue" />
        </el-select>
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="query.taskStatus" placeholder="全部" clearable style="width: 120px">
          <el-option v-for="d in statusOptions" :key="d.dictValue" :label="d.dictLabel" :value="d.dictValue" />
        </el-select>
      </el-form-item>
      <el-form-item label="只看超时">
        <el-switch v-model="query.overdue" active-value="1" inactive-value="" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" @click="handleQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" @click="resetQuery">重置</el-button>
        <el-button v-hasPermi="['system:dev:task:add']" type="primary" plain icon="el-icon-plus"
          @click="handleAdd">添加任务</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="list" size="small" border :row-class-name="rowClassName">
      <el-table-column label="任务编号" prop="taskNo" width="140" align="center">
        <template slot-scope="scope">{{ scope.row.taskNo || '--' }}</template>
      </el-table-column>
      <el-table-column label="稿号" prop="orderNo" width="130" show-overflow-tooltip>
        <template slot-scope="scope">{{ scope.row.orderNo || '--' }}</template>
      </el-table-column>
      <el-table-column label="项目名称" prop="projectName" min-width="200" show-overflow-tooltip>
        <template slot-scope="scope">{{ scope.row.projectName || '--' }}</template>
      </el-table-column>
      <el-table-column label="类型" width="90" align="center">
        <template slot-scope="scope">{{ dictLabel(typeOptions, scope.row.projectType) }}</template>
      </el-table-column>
      <el-table-column label="分类" width="100" align="center">
        <template slot-scope="scope">{{ dictLabel(categoryOptions, scope.row.category) }}</template>
      </el-table-column>
      <el-table-column label="期望完成时间" width="160" align="center">
        <template slot-scope="scope">
          <span :class="{ 'overdue-text': isOverdue(scope.row) }">
            {{ parseTime(scope.row.expectFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
          </span>
        </template>
      </el-table-column>
      <el-table-column label="开发人员" width="110" align="center">
        <template slot-scope="scope">
          {{ scope.row.developUserNickName || scope.row.developUserName || '--' }}
        </template>
      </el-table-column>
      <el-table-column label="状态" width="100" align="center">
        <template slot-scope="scope">
          <el-tag :type="statusType(scope.row.taskStatus)" size="mini">
            {{ dictLabel(statusOptions, scope.row.taskStatus) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="230" align="center" fixed="right">
        <template slot-scope="scope">
          <!-- 待派发：派发 -->
          <el-button v-if="scope.row.taskStatus === '10'" v-hasPermi="['system:dev:task:assign']"
            size="mini" type="primary" @click="handleAssign(scope.row)">派发</el-button>
          <!-- 进行中：接受 / 提交完成 -->
          <el-button v-if="scope.row.taskStatus === '20' && !scope.row.acceptTime"
            v-hasPermi="['system:dev:task:accept']"
            size="mini" type="success" plain @click="handleAccept(scope.row)">接受</el-button>
          <el-button v-if="scope.row.taskStatus === '20'" v-hasPermi="['system:dev:task:finish']"
            size="mini" type="success" @click="handleFinish(scope.row)">提交完成</el-button>
          <!-- 待结单：一级验收 / 组长关闭（关闭单独控件在下面） -->
          <el-button v-if="scope.row.taskStatus === '30'" v-hasPermi="['system:dev:task:verify']"
            size="mini" type="primary" plain @click="handleVerify(scope.row, true)">验收</el-button>
          <el-button v-if="scope.row.taskStatus === '30'" v-hasPermi="['system:dev:task:close']"
            size="mini" type="warning" @click="handleClose(scope.row)">关闭</el-button>
          <el-button v-hasPermi="['system:dev:task:list']" size="mini" type="text"
            @click="handleDetail(scope.row)">明细</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-show="total > 0" :total="total" :page.sync="query.pageNum" :limit.sync="query.pageSize"
      @pagination="getList" />

    <!-- ============ 添加 / 编辑 ============ -->
    <el-dialog :title="form.taskId ? '编辑任务' : '添加任务'" :visible.sync="formVisible" width="620px"
      append-to-body :close-on-click-modal="false" :destroy-on-close="true">
      <el-form ref="form" :model="form" :rules="rules" label-width="120px">
        <el-form-item label="项目分类" prop="category">
          <el-select v-model="form.category" placeholder="先选分类 —— 它决定任务编号的前缀"
            style="width: 100%" @change="onCategoryChange">
            <el-option v-for="d in categoryOptions" :key="d.dictValue" :label="d.dictLabel" :value="d.dictValue" />
          </el-select>
          <div class="tip-text">箱盒贴 → 编号前缀 QS；其余 → DS</div>
        </el-form-item>
        <el-form-item label="任务编号" prop="taskNo">
          <el-input v-model="form.taskNo" placeholder="留空则自动生成；也可手工填写" maxlength="50" />
          <div class="tip-text">选中分类后自动带出下一个可用编号，可改。立项书不存在时就在这里手工填。</div>
        </el-form-item>
        <el-form-item label="稿号/施工单号">
          <el-input v-model="form.orderNo" maxlength="50" />
        </el-form-item>
        <el-form-item label="项目名称" prop="projectName">
          <el-input v-model="form.projectName" placeholder="可手工输入" maxlength="200" />
        </el-form-item>
        <el-form-item label="项目类型" prop="projectType">
          <el-select v-model="form.projectType" placeholder="选择" style="width: 100%">
            <el-option v-for="d in typeOptions" :key="d.dictValue" :label="d.dictLabel" :value="d.dictValue" />
          </el-select>
        </el-form-item>
        <el-form-item label="任务下达时间">
          <el-date-picker v-model="form.orderTime" type="datetime" value-format="yyyy-MM-dd HH:mm:ss"
            placeholder="默认当前时间" style="width: 100%" />
        </el-form-item>
        <el-form-item label="期望完成时间">
          <el-date-picker v-model="form.expectFinishTime" type="datetime" value-format="yyyy-MM-dd HH:mm:ss"
            placeholder="选择" style="width: 100%" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="submitting" @click="submitForm">确定</el-button>
        <el-button @click="formVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- ============ 派发 ============ -->
    <el-dialog title="派发任务" :visible.sync="assignVisible" width="520px" append-to-body
      :close-on-click-modal="false" :destroy-on-close="true">
      <el-form label-width="110px">
        <el-form-item label="任务编号">
          <span class="strong-text">{{ assignForm.taskNo }}</span>
        </el-form-item>
        <el-form-item label="项目名称">
          <span class="strong-text">{{ assignForm.projectName }}</span>
        </el-form-item>
        <el-form-item label="开发人员">
          <el-select v-model="assignForm.developUserId" filterable placeholder="选择开发人员"
            style="width: 100%" :loading="userLoading">
            <el-option v-for="u in userOptions" :key="u.userId"
              :label="u.nickName ? (u.nickName + '（' + u.userName + '）') : u.userName" :value="u.userId" />
          </el-select>
          <div v-if="!userLoading && !userOptions.length" class="tip-text">
            暂无可派发的开发人员（需先给用户分配「系统组」成员角色）
          </div>
        </el-form-item>
        <el-form-item label="期望完成时间">
          <el-date-picker v-model="assignForm.expectFinishTime" type="datetime"
            value-format="yyyy-MM-dd HH:mm:ss" placeholder="选择" style="width: 100%" />
        </el-form-item>
        <el-form-item label="派发说明">
          <el-input v-model="assignForm.remark" type="textarea" :rows="2" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="submitting" @click="submitAssign">确定</el-button>
        <el-button @click="assignVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- ============ 提交完成 ============ -->
    <el-dialog title="提交完成" :visible.sync="finishVisible" width="520px" append-to-body
      :close-on-click-modal="false" :destroy-on-close="true">
      <el-form label-width="110px">
        <el-form-item label="任务编号">
          <span class="strong-text">{{ finishForm.taskNo }}</span>
        </el-form-item>
        <el-form-item label="成果附件">
          <el-upload ref="attachUpload" action="#" :auto-upload="false" :limit="1"
            :file-list="finishFileList" :on-change="onAttachChange" :on-remove="onAttachRemove"
            :on-exceed="onAttachExceed">
            <el-button size="mini" icon="el-icon-upload2">选择文件</el-button>
          </el-upload>
          <div class="tip-text">可选。提交后任务进入「待结单」，等验收与关闭。</div>
        </el-form-item>
        <el-form-item label="提交说明">
          <el-input v-model="finishForm.submitRemark" type="textarea" :rows="3" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="submitting" @click="submitFinish">确定</el-button>
        <el-button @click="finishVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- ============ 明细 ============ -->
    <el-dialog title="任务明细" :visible.sync="detailVisible" width="640px" append-to-body
      :close-on-click-modal="false" :destroy-on-close="true">
      <el-descriptions :column="2" border size="small">
        <el-descriptions-item label="任务编号">{{ detail.taskNo }}</el-descriptions-item>
        <el-descriptions-item label="稿号">{{ detail.orderNo || '--' }}</el-descriptions-item>
        <el-descriptions-item label="项目名称">{{ detail.projectName || '--' }}</el-descriptions-item>
        <el-descriptions-item label="项目类型">{{ dictLabel(typeOptions, detail.projectType) }}</el-descriptions-item>
        <el-descriptions-item label="分类">{{ dictLabel(categoryOptions, detail.category) }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="statusType(detail.taskStatus)" size="mini">
            {{ dictLabel(statusOptions, detail.taskStatus) }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="下单时间">{{ parseTime(detail.orderTime, '{y}-{m}-{d} {h}:{i}') }}</el-descriptions-item>
        <el-descriptions-item label="期望完成">{{ parseTime(detail.expectFinishTime, '{y}-{m}-{d} {h}:{i}') }}</el-descriptions-item>
        <el-descriptions-item label="开发人员">
          {{ detail.developUserNickName || detail.developUserName || '--' }}
        </el-descriptions-item>
        <el-descriptions-item label="接受时间">{{ parseTime(detail.acceptTime, '{y}-{m}-{d} {h}:{i}') }}</el-descriptions-item>
        <el-descriptions-item label="完成时间">
          {{ parseTime(detail.realFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
        </el-descriptions-item>
        <el-descriptions-item label="关闭时间">
          {{ parseTime(detail.closeTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
        </el-descriptions-item>
        <el-descriptions-item label="一级验收">{{ detail.verifyName || '--' }}</el-descriptions-item>
        <el-descriptions-item label="验收意见">{{ detail.verifyRemark || '--' }}</el-descriptions-item>
        <el-descriptions-item label="成果附件" :span="2">
          <el-link v-if="detail.attachPath" type="primary" @click="handleDownloadAttach(detail)">
            {{ detail.attachName || '下载' }}
          </el-link>
          <span v-else>--</span>
        </el-descriptions-item>
        <el-descriptions-item label="备注" :span="2">{{ detail.remark || '--' }}</el-descriptions-item>
        <el-descriptions-item label="执行备注" :span="2">
          {{ detail.workerRemark || '--' }}
        </el-descriptions-item>
      </el-descriptions>

      <!--
        执行备注（S3.5 第 5 项 / 2026-09-22）。
        与「提交说明」区分：submitRemark 是提交完成时写一次的交付说明，
        这个是**随时**可写的进展记录（等图纸、返工过几次之类）。
        后端限「被派发的人或管理员」能改，其他人保存会被拒。
        样式直接内联，没另开 style 段 —— 这段只在这一个弹窗里用。
      -->
      <div style="margin-top:14px; padding-top:12px; border-top:1px dashed #dcdfe6">
        <div style="margin-bottom:8px; font-weight:600; color:#303133">
          执行备注
          <span style="margin-left:8px; font-weight:normal; font-size:12px; color:#909399">
            随时可写；只有被派发的人能改
          </span>
        </div>
        <el-input v-model="workerRemarkForm.remark" type="textarea" :rows="3" maxlength="500"
          show-word-limit placeholder="例如：等图纸确认 / 已按新口径返工一次" />
        <div style="margin-top:8px; text-align:right">
          <el-button size="mini" type="primary" :loading="workerRemarkSaving"
            @click="saveWorkerRemark">保存备注</el-button>
        </div>
      </div>

      <div slot="footer">
        <el-button @click="detailVisible = false">关闭</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import {
  listDevTask, getDevTask, nextTaskNo, addDevTask, updateDevTask,
  listDevTaskUsers, assignDevTask, acceptDevTask, finishDevTask,
  verifyDevTask, closeDevTask, downloadDevTaskAttach, updateWorkerRemark
} from '@/api/fileversion/devtask'

export default {
  name: 'DevTask',
  data() {
    return {
      loading: false,
      submitting: false,
      list: [],
      total: 0,
      query: {
        pageNum: 1,
        pageSize: 10,
        taskNo: null,
        projectName: null,
        category: null,
        projectType: null,
        taskStatus: null,
        overdue: ''
      },
      typeOptions: [],
      categoryOptions: [],
      statusOptions: [],
      usersLoaded: false,

      formVisible: false,
      form: {},

      assignVisible: false,
      assignForm: {},
      userOptions: [],
      userLoading: false,

      finishVisible: false,
      finishForm: {},
      finishFileList: [],

      detailVisible: false,
      // S3.5 第 5 项：执行备注（开发人员随时可写）
      workerRemarkForm: { taskId: null, remark: '' },
      workerRemarkSaving: false,
      detail: {},

      rules: {
        category: [{ required: true, message: '请选择项目分类', trigger: 'change' }],
        projectName: [{ required: true, message: '请填写项目名称', trigger: 'blur' }],
        projectType: [{ required: true, message: '请选择项目类型', trigger: 'change' }]
      }
    }
  },
  created() {
    this.loadDicts()
    this.getList()
  },
  methods: {
    /* ---------- 字典 ---------- */
    /** 载入三个字典（S1 建的，值见方案 §2.1） */
    loadDicts() {
      this.fillDict('dev_project_type', 'typeOptions')
      this.fillDict('dev_task_category', 'categoryOptions')
      this.fillDict('dev_task_status', 'statusOptions')
    },
    /**
     * 填一个字典。
     * ⚠ 方法名别叫 getDicts —— 那是若依全局混入的方法，重名会把全局的盖掉。
     */
    fillDict(dictType, target) {
      this.getDicts(dictType).then(res => {
        this[target] = res.data || []
      }).catch(() => {
        this[target] = []
      })
    },
    dictLabel(options, value) {
      if (!value) return '--'
      const hit = (options || []).find(d => d.dictValue === value)
      return hit ? hit.dictLabel : value
    },

    /* ---------- 列表 ---------- */
    getList() {
      this.loading = true
      const q = Object.assign({}, this.query)
      if (q.overdue === '1') {
        q.params = { overdue: '1' }
      }
      listDevTask(q).then(res => {
        this.list = res.rows || []
        this.total = Number(res.total) || 0
      }).catch(() => {
        this.list = []
        this.total = 0
      }).finally(() => {
        this.loading = false
      })
    },
    handleQuery() {
      this.query.pageNum = 1
      this.getList()
    },
    resetQuery() {
      this.query = {
        pageNum: 1, pageSize: 10, taskNo: null, projectName: null,
        category: null, projectType: null, taskStatus: null, overdue: ''
      }
      this.getList()
    },

    /* ---------- 超时判定（纯前端算，不需要定时任务） ---------- */
    isOverdue(row) {
      if (!row || !row.expectFinishTime) return false
      if (row.taskStatus === '40') return false
      return new Date(String(row.expectFinishTime).replace(/-/g, '/')) < new Date()
    },
    /** 超时整行飘红 */
    rowClassName({ row }) {
      return this.isOverdue(row) ? 'overdue-row' : ''
    },
    statusType(status) {
      return { '10': 'info', '20': 'primary', '30': 'warning', '40': 'success' }[status] || 'info'
    },

    /* ---------- 添加 / 编辑 ---------- */
    handleAdd() {
      this.form = { category: null, taskNo: null, projectType: null, groupCode: 'system_dev' }
      this.formVisible = true
    },
    /** 选完分类就预演一个编号 —— 箱盒贴 QS / 其余 DS */
    onCategoryChange(category) {
      if (!category) return
      nextTaskNo(category).then(res => {
        const no = res.taskNo || (res.data && res.data.taskNo)
        if (no) {
          this.form.taskNo = no
        }
      }).catch(() => {})
    },
    submitForm() {
      this.$refs.form.validate(valid => {
        if (!valid) return
        this.submitting = true
        const call = this.form.taskId ? updateDevTask : addDevTask
        call(this.form).then(res => {
          this.$modal.msgSuccess((res && res.msg) || '已保存')
          this.formVisible = false
          this.getList()
        }).catch(() => {}).finally(() => {
          this.submitting = false
        })
      })
    },

    /* ---------- 派发 ---------- */
    handleAssign(row) {
      this.assignForm = {
        taskId: row.taskId,
        taskNo: row.taskNo,
        projectName: row.projectName,
        developUserId: null,
        expectFinishTime: row.expectFinishTime || null,
        remark: ''
      }
      this.assignVisible = true
      if (!this.usersLoaded) {
        this.userLoading = true
        listDevTaskUsers().then(res => {
          this.userOptions = res.data || []
          this.usersLoaded = true
        }).catch(() => {
          this.userOptions = []
        }).finally(() => {
          this.userLoading = false
        })
      }
    },
    submitAssign() {
      if (!this.assignForm.developUserId) {
        this.$message.warning('请选择开发人员')
        return
      }
      this.submitting = true
      assignDevTask(this.assignForm).then(res => {
        this.$modal.msgSuccess((res && res.msg) || '已派发')
        this.assignVisible = false
        this.getList()
      }).catch(() => {}).finally(() => {
        this.submitting = false
      })
    },

    /* ---------- 接受 ---------- */
    handleAccept(row) {
      this.$modal.confirm('确认接受任务「' + row.taskNo + '」？').then(() => {
        return acceptDevTask(row.taskId)
      }).then(res => {
        this.$modal.msgSuccess((res && res.msg) || '已接受')
        this.getList()
      }).catch(() => {})
    },

    /* ---------- 提交完成 ---------- */
    handleFinish(row) {
      this.finishForm = { taskId: row.taskId, taskNo: row.taskNo, submitRemark: '' }
      this.finishFileList = []
      this.finishVisible = true
      this.$nextTick(() => {
        this.$refs.attachUpload && this.$refs.attachUpload.clearFiles()
      })
    },
    onAttachChange(file, fileList) {
      if (fileList.length > 1) {
        fileList.splice(0, fileList.length - 1)
      }
      this.finishFileList = fileList
    },
    onAttachRemove(file, fileList) {
      this.finishFileList = fileList
    },
    onAttachExceed() {
      this.$message.warning('只能上传一个附件')
    },
    submitFinish() {
      const picked = this.finishFileList[0]
      const formData = new FormData()
      formData.append('taskId', this.finishForm.taskId)
      if (this.finishForm.submitRemark) {
        formData.append('submitRemark', this.finishForm.submitRemark)
      }
      if (picked && picked.raw) {
        formData.append('file', picked.raw)
      }
      this.submitting = true
      finishDevTask(formData).then(res => {
        this.$modal.msgSuccess((res && res.msg) || '已提交')
        this.finishVisible = false
        this.getList()
      }).catch(() => {}).finally(() => {
        this.submitting = false
      })
    },

    /* ---------- 验收 / 关闭 ---------- */
    handleVerify(row, pass) {
      const tip = pass
        ? '确认验收通过「' + row.taskNo + '」？通过后仍待组长确认关闭。'
        : '确认退回？开发人员可重新提交。'
      this.$modal.confirm(tip).then(() => {
        return verifyDevTask({ taskId: row.taskId, pass: pass, remark: null })
      }).then(res => {
        this.$modal.msgSuccess((res && res.msg) || '已处理')
        this.getList()
      }).catch(() => {})
    },
    handleClose(row) {
      this.$prompt('确认关闭任务「' + row.taskNo + '」？关闭后流程结束。', '确认关闭', {
        inputType: 'textarea',
        inputPlaceholder: '可选：关闭说明'
      }).then(({ value }) => {
        return closeDevTask({ taskId: row.taskId, remark: value || null })
      }).then(res => {
        this.$modal.msgSuccess((res && res.msg) || '已结单')
        this.getList()
      }).catch(() => {})
    },

    /* ---------- 明细与附件 ---------- */
    handleDetail(row) {
      getDevTask(row.taskId).then(res => {
        this.detail = res.data || res
        // S3.5 第 5 项：把当前的执行备注灌进编辑框
        this.workerRemarkForm = { taskId: row.taskId, remark: this.detail.workerRemark || '' }
        this.detailVisible = true
      }).catch(() => {})
    },
    /**
     * 保存执行备注（S3.5 第 5 项 / 2026-09-22）。
     *<p>
     * 不占任务状态、不推进流程 —— 就是一条随时能改、能看的记录。
     * 保存后顺手把明细里显示的那份也改掉，免得关掉弹窗重开才更新。
     */
    saveWorkerRemark() {
      const f = this.workerRemarkForm
      if (!f.taskId) {
        return
      }
      this.workerRemarkSaving = true
      updateWorkerRemark({ taskId: f.taskId, remark: f.remark }).then(() => {
        this.workerRemarkSaving = false
        this.$modal.msgSuccess('执行备注已保存')
        this.$set(this.detail, 'workerRemark', f.remark)
      }).catch((err) => {
        console.warn('[DevTask] 保存执行备注失败：', err)
        this.workerRemarkSaving = false
      })
    },
    /** 下载成果附件 */
    handleDownloadAttach(task) {
      downloadDevTaskAttach(task.taskId).then(blob => {
        this.saveBlob(blob, task.attachName || 'attachment')
      }).catch(() => this.$modal.msgError('附件下载失败'))
    },
    /**
     * 把响应体存成文件。
     * 后端出错时回的是 JSON，别把错误信息当文件存下来 ——
     * 「下载了个 200 字节的坏文件」是最难查的一类问题。
     */
    saveBlob(blob, fileName) {
      if (blob && blob.type && blob.type.indexOf('application/json') >= 0) {
        const reader = new FileReader()
        reader.onload = () => {
          console.warn('[DevTask] 下载返回的其实是错误信息：', reader.result)
          this.$modal.msgError('下载失败：' + reader.result)
        }
        reader.readAsText(blob)
        return
      }
      const url = window.URL.createObjectURL(blob)
      const a = document.createElement('a')
      a.href = url
      a.download = fileName
      document.body.appendChild(a)
      a.click()
      document.body.removeChild(a)
      window.URL.revokeObjectURL(url)
    }
  }
}
</script>

<style scoped>
.dev-task .filter-bar {
  margin-bottom: 4px;
}

.dev-task .tip-text {
  margin-top: 4px;
  color: #8993A4;
  font-size: 12px;
  line-height: 1.5;
}

.dev-task .strong-text {
  color: #172B4D;
  font-weight: 500;
}

.dev-task .overdue-text {
  color: #F56C6C;
  font-weight: 600;
}

/* 超时整行红色预警（需求第六节） */
.dev-task >>> .overdue-row {
  background-color: #FEF0F0 !important;
}

.dev-task >>> .overdue-row td {
  color: #F56C6C;
}
</style>
