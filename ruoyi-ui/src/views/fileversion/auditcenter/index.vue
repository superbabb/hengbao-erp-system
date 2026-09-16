<template>
  <div class="app-container audit-center">
    <!-- 查询区 -->
    <el-form :model="queryParams" ref="queryForm" size="small" :inline="true" v-show="showSearch" label-width="80px">
      <el-form-item label="需求名称" prop="fileName">
        <el-input v-model="queryParams.fileName" placeholder="输入需求名称" clearable style="width: 200px"
          @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item label="项目名称" prop="projectName">
        <el-input v-model="queryParams.projectName" placeholder="输入项目名称" clearable style="width: 200px"
          @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" size="mini" @click="handleQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" size="mini" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <!--
      分池 Tab：前三个与首页快捷入口一一对应（待审核 / 待归档 / 待派发），
      后两个是审核的往来记录（我审核过的 / 我派发的）。
    -->
    <el-tabs v-model="activeTab" @tab-click="handleTabChange">
      <el-tab-pane label="待审核" name="pending" />
      <el-tab-pane label="待归档" name="toArchive" />
      <el-tab-pane label="待派发" name="toAssign" />
      <el-tab-pane label="我审核的" name="checked" />
      <el-tab-pane label="我派发的" name="assigned" />
    </el-tabs>

    <el-table v-loading="loading" :data="list" size="small" border>
      <el-table-column label="需求编号" prop="reqCode" width="150" align="center">
        <template slot-scope="scope">
          <span v-if="scope.row.reqCode">{{ scope.row.reqCode }}</span>
          <span v-else>--</span>
        </template>
      </el-table-column>
      <el-table-column label="需求名称" prop="fileName" min-width="170" show-overflow-tooltip class-name="req-name-col">
        <template slot-scope="scope">
          <span class="req-name">{{ scope.row.currentVersionOriginalName || scope.row.fileName }}</span>
        </template>
      </el-table-column>
      <el-table-column label="项目名称" prop="projectName" min-width="110" show-overflow-tooltip>
        <template slot-scope="scope">{{ scope.row.projectName || '--' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100" align="center">
        <template slot-scope="scope">
          <dict-tag :options="dict.type.req_status" :value="scope.row.auditStatus" />
        </template>
      </el-table-column>
      <el-table-column label="上传人" width="130" show-overflow-tooltip>
        <template slot-scope="scope">
          <span>{{ scope.row.createByNickName || scope.row.createBy || '--' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="更新时间" prop="updateTime" width="160" align="center">
        <template slot-scope="scope">
          <span>{{ parseTime(scope.row.updateTime || scope.row.createTime, '{y}-{m}-{d} {h}:{i}') }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="240" align="center" fixed="right">
        <template slot-scope="scope">
          <!-- 已驳回的附件已被物理删除，不提供下载入口 -->
          <el-button v-if="scope.row.auditStatus !== '20'" size="mini" type="text" icon="el-icon-download"
            @click="handleDownload(scope.row)" v-hasPermi="['system:file:download']">下载</el-button>
          <!-- 仅「待审核」可审；已归档需求提交的新版本（T28）文件级仍是 40，靠 hasPendingVersion 判定 -->
          <el-button
            v-if="scope.row.auditStatus === '10' || scope.row.hasPendingVersion === '1'"
            size="mini" type="text" icon="el-icon-s-check"
            @click="handleOpenCheck(scope.row)" v-hasPermi="['system:file:check:audit']">审核</el-button>
          <!-- 仅「审核通过」可归档（30 → 40），归档后生成需求编号并对外可见 -->
          <el-button v-if="scope.row.auditStatus === '30'" size="mini" type="text" icon="el-icon-folder-checked"
            @click="handleArchive(scope.row)" v-hasPermi="['system:file:archive']">归档</el-button>
          <!-- 仅「已归档」可派发到组（40 → 50） -->
          <el-button v-if="scope.row.auditStatus === '40'" size="mini" type="text" icon="el-icon-s-promotion"
            @click="handleOpenAssign(scope.row)" v-hasPermi="['system:file:assign:group']">派发</el-button>
          <!-- 时间线：审核记录 + 操作日志 -->
          <el-button size="mini" type="text" icon="el-icon-time"
            @click="handleOpenTimeline(scope.row)">时间线</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-show="total > 0" :total="total" :page.sync="queryParams.pageNum"
      :limit.sync="queryParams.pageSize" @pagination="getList" />

    <!-- 审核弹窗 -->
    <el-dialog title="上传审核" :visible.sync="checkVisible" width="520px" append-to-body
      :close-on-click-modal="false">
      <el-form ref="checkForm" :model="checkForm" :rules="checkRules" label-width="90px">
        <el-form-item label="需求名称">
          <span class="check-file-name">{{ checkForm.fileName }}</span>
        </el-form-item>
        <!-- 审核时能看到文件所在目录，便于判断归档位置是否合理 -->
        <el-form-item label="文件路径">
          <span class="check-file-path">{{ checkForm.currentPath || '--' }}</span>
        </el-form-item>
        <el-form-item label="审核结果" prop="checkResult">
          <el-radio-group v-model="checkForm.checkResult">
            <el-radio label="1">通过</el-radio>
            <el-radio label="2">驳回</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="审核意见" prop="remark">
          <el-input v-model="checkForm.remark" type="textarea" :rows="4" maxlength="500" show-word-limit
            placeholder="请填写审核意见（必填）" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="checkLoading" @click="submitCheck">提交</el-button>
        <el-button @click="checkVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!--
      归档弹窗。
      与「修改路径」的交互保持一致（纯文本路径，目录必须已存在）。
      归档说明会写进 sys_file_oper_log.remark，出现在需求时间线上。
    -->
    <el-dialog title="归档需求" :visible.sync="archiveVisible" width="520px" append-to-body
      :close-on-click-modal="false">
      <el-form ref="archiveForm" :model="archiveForm" label-width="90px">
        <el-form-item label="需求名称">
          <span class="check-file-name">{{ archiveForm.fileName }}</span>
        </el-form-item>
        <el-form-item label="当前路径">
          <span class="check-file-path">{{ archiveForm.currentPath || '--' }}</span>
        </el-form-item>
        <el-form-item label="目标路径">
          <el-input v-model="archiveForm.targetPath"
            placeholder="可选。留空则不改；以 / 开头、以 / 结尾，如 /项目A/业务1/" clearable />
          <div class="tip-text">目录需已存在；填写后归档时一并移动，移动失败会整体回滚。</div>
        </el-form-item>
        <el-form-item label="归档说明">
          <el-input v-model="archiveForm.remark" type="textarea" :rows="3" maxlength="500" show-word-limit
            placeholder="可选。会记入需求时间线" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="archiveSubmitting" @click="submitArchive">确定归档</el-button>
        <el-button @click="archiveVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- 派发到组弹窗 -->
    <el-dialog title="派发到组" :visible.sync="assignVisible" width="460px" append-to-body
      :close-on-click-modal="false">
      <el-form label-width="90px">
        <el-form-item label="需求名称">
          <span class="check-file-name">{{ assignForm.fileName }}</span>
        </el-form-item>
        <el-form-item label="开发线路">
          <el-radio-group v-model="assignForm.lineType">
            <el-radio label="system">系统线</el-radio>
            <el-radio label="industrial">工业化线</el-radio>
          </el-radio-group>
          <div class="tip-text">同一需求可分别派发两条线；同一线路不可重复派发。</div>
        </el-form-item>
        <el-form-item label="派发说明">
          <el-input v-model="assignForm.remark" type="textarea" :rows="3" placeholder="可选" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="assignSubmitting" @click="submitAssign">确定</el-button>
        <el-button @click="assignVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- 时间线弹窗 -->
    <el-dialog title="需求时间线" :visible.sync="timelineVisible" width="720px" append-to-body>
      <div v-loading="timelineLoading" class="timeline-wrap">
        <div v-if="!timelineItems.length && !timelineLoading" class="timeline-empty">暂无记录</div>
        <el-timeline v-else>
          <el-timeline-item v-for="(item, idx) in timelineItems" :key="idx"
            :timestamp="item.time" :type="item.type" placement="top">
            <div class="timeline-title">{{ item.title }}</div>
            <div v-if="item.detail" class="timeline-detail">{{ item.detail }}</div>
            <div v-if="item.operator" class="timeline-operator">操作人：{{ item.operator }}</div>
          </el-timeline-item>
        </el-timeline>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import { listAuditCenter, checkReq, assignReqGroup, getReqTimeline, archiveReq } from '@/api/fileversion/reqcenter'
import { operTypeLabel } from '@/utils/fileversion/operType'
import { downloadFile } from '@/api/fileversion/file'

export default {
  name: 'AuditCenter',
  dicts: ['req_status'],
  data() {
    return {
      loading: true,
      showSearch: true,
      total: 0,
      list: [],
      // 当前分池：pending 待我审核 / checked 我审核的 / assigned 我派发的
      activeTab: 'pending',
      queryParams: {
        pageNum: 1,
        pageSize: 10,
        auditTab: 'pending',
        fileName: null,
        projectName: null
      },
      // 审核弹窗
      checkVisible: false,
      checkLoading: false,
      checkForm: { fileId: null, fileName: '', currentPath: '', checkResult: '1', remark: '' },
      checkRules: {
        checkResult: [{ required: true, message: '请选择审核结果', trigger: 'change' }],
        remark: [{ required: true, message: '审核意见不能为空', trigger: 'blur' }]
      },
      // 派发弹窗
      assignVisible: false,
      assignSubmitting: false,
      assignForm: { fileId: null, fileName: '', lineType: 'system', remark: '' },
      // 归档弹窗
      archiveVisible: false,
      archiveSubmitting: false,
      archiveForm: { fileId: null, fileName: '', currentPath: '', targetPath: '', remark: '' },
      // 时间线弹窗
      timelineVisible: false,
      timelineLoading: false,
      timelineItems: []
    }
  },
  created() {
    // 支持从首页快捷入口带 tab 参数直达对应分池（如 tab=toArchive）
    const q = this.$route.query || {}
    const valid = ['pending', 'toArchive', 'toAssign', 'checked', 'assigned']
    if (q.tab && valid.indexOf(q.tab) !== -1) {
      this.activeTab = q.tab
      this.queryParams.auditTab = q.tab
    }
    this.getList()
  },
  methods: {
    /** 查询列表 */
    getList() {
      this.loading = true
      listAuditCenter(this.queryParams).then(res => {
        this.list = res.rows || []
        this.total = res.total || 0
      }).catch(() => {
        this.list = []
        this.total = 0
      }).finally(() => {
        this.loading = false
      })
    },
    /** 切换分池 */
    handleTabChange() {
      this.queryParams.auditTab = this.activeTab
      this.queryParams.pageNum = 1
      this.getList()
    },
    handleQuery() {
      this.queryParams.pageNum = 1
      this.getList()
    },
    resetQuery() {
      this.$refs.queryForm && this.$refs.queryForm.resetFields()
      this.queryParams.fileName = null
      this.queryParams.projectName = null
      this.handleQuery()
    },
    /** 下载当前版本 */
    handleDownload(row) {
      downloadFile(row.fileId).catch(() => {
        this.$message.error('下载失败')
      })
    },
    /** 打开审核弹窗 */
    handleOpenCheck(row) {
      this.checkForm = {
        fileId: row.fileId,
        fileName: row.currentVersionOriginalName || row.fileName,
        currentPath: row.currentPath || '',
        checkResult: '1',
        remark: ''
      }
      this.checkVisible = true
      this.$nextTick(() => {
        this.$refs.checkForm && this.$refs.checkForm.clearValidate()
      })
    },
    /** 提交审核 */
    submitCheck() {
      this.$refs.checkForm.validate(valid => {
        if (!valid) return
        this.checkLoading = true
        checkReq({
          fileId: this.checkForm.fileId,
          checkResult: this.checkForm.checkResult,
          remark: this.checkForm.remark
        }).then(() => {
          this.$modal.msgSuccess('审核完成')
          this.checkVisible = false
          this.getList()
        }).catch(() => {}).finally(() => {
          this.checkLoading = false
        })
      })
    },
    /** 打开归档弹窗（可同时改路径、填归档说明） */
    handleArchive(row) {
      this.archiveForm = {
        fileId: row.fileId,
        fileName: row.currentVersionOriginalName || row.fileName,
        currentPath: row.currentPath || '',
        targetPath: '',
        remark: ''
      }
      this.archiveVisible = true
    },
    /**
     * 提交归档（30 审核通过 → 40 已归档）。
     * 二次确认后才动数据 —— 归档会生成唯一编号，是不可逆的节点。
     * 填了目标路径就一并移动；移动失败时整个归档回滚（由后端事务保证）。
     */
    submitArchive() {
      const target = (this.archiveForm.targetPath || '').trim()
      const tip = target
        ? '确认归档？归档后将生成需求编号，并把文件移动到「' + target + '」。'
        : '确认归档该需求？归档后将生成需求编号，并对外可见可下载。'
      this.$modal.confirm(tip).then(() => {
        this.archiveSubmitting = true
        return archiveReq(this.archiveForm.fileId, this.archiveForm.remark, target || null)
      }).then(() => {
        this.$modal.msgSuccess('归档成功')
        this.archiveVisible = false
        this.getList()
      }).catch(() => {}).finally(() => {
        this.archiveSubmitting = false
      })
    },
    /** 打开派发弹窗 */
    handleOpenAssign(row) {
      this.assignForm = {
        fileId: row.fileId,
        fileName: row.currentVersionOriginalName || row.fileName,
        lineType: 'system',
        remark: ''
      }
      this.assignVisible = true
    },
    /** 提交派发 */
    submitAssign() {
      if (!this.assignForm.lineType) {
        this.$message.warning('请选择开发线路')
        return
      }
      this.assignSubmitting = true
      assignReqGroup(this.assignForm.fileId, this.assignForm.lineType, this.assignForm.remark)
        .then(() => {
          this.$modal.msgSuccess('派发成功')
          this.assignVisible = false
          this.getList()
        }).catch(() => {}).finally(() => {
          this.assignSubmitting = false
        })
    },
    /** 打开时间线 */
    handleOpenTimeline(row) {
      this.timelineVisible = true
      this.timelineLoading = true
      this.timelineItems = []
      getReqTimeline(row.fileId).then(res => {
        this.timelineItems = this.buildTimeline(res.data || {})
      }).catch(() => {
        this.timelineItems = []
      }).finally(() => {
        this.timelineLoading = false
      })
    },
    /**
     * 合并两个来源为时间线。
     * checks 是结构化审核记录（含意见），logs 是通用操作流水；
     * 按时间倒序展示（最新的在最上面，与 el-timeline 的阅读习惯一致）。
     */
    buildTimeline(data) {
      const items = []
      const checks = data.checks || []
      const logs = data.logs || []
      checks.forEach(c => {
        items.push({
          time: c.checkTime ? this.parseTime(c.checkTime, '{y}-{m}-{d} {h}:{i}') : '',
          sortKey: c.checkTime ? new Date(c.checkTime).getTime() : 0,
          type: c.checkResult === '2' ? 'danger' : 'success',
          title: c.checkResult === '2' ? '审核驳回' : '审核通过',
          detail: c.checkRemark || '',
          operator: c.checkByName || c.checkBy || ''
        })
      })
      logs.forEach(l => {
        items.push({
          time: l.operTime ? this.parseTime(l.operTime, '{y}-{m}-{d} {h}:{i}') : '',
          sortKey: l.operTime ? new Date(l.operTime).getTime() : 0,
          type: '',
          // oper_type 是英文标识（如 check_reject），必须翻成中文再展示
          title: operTypeLabel(l.operType),
          detail: l.remark || '',
          operator: l.operUserNickName || l.operUserName || ''
        })
      })
      items.sort((a, b) => b.sortKey - a.sortKey)
      return items
    }
  }
}
</script>

<style scoped>
/* 需求名称列：配合 show-overflow-tooltip，需 nowrap 才能产生溢出被检测到 */
.audit-center>>>.el-table .req-name-col .cell {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.audit-center .req-name {
  color: #172B4D;
  font-weight: 500;
}

.audit-center .check-file-name {
  color: #172B4D;
  font-weight: 500;
}

/* 文件路径：可能很长，允许断行，否则会撑破弹窗 */
.audit-center .check-file-path {
  color: #606266;
  word-break: break-all;
}

.audit-center .tip-text {
  margin-top: 6px;
  color: #8993A4;
  font-size: 12px;
  line-height: 1.5;
}

.audit-center .timeline-wrap {
  min-height: 120px;
  max-height: 480px;
  overflow-y: auto;
}

.audit-center .timeline-empty {
  color: #8993A4;
  text-align: center;
  padding: 40px 0;
}

.audit-center .timeline-title {
  font-weight: 600;
  color: #172B4D;
}

.audit-center .timeline-detail {
  margin-top: 4px;
  color: #5E6C84;
  font-size: 13px;
  line-height: 1.6;
  word-break: break-word;
}

.audit-center .timeline-operator {
  margin-top: 4px;
  color: #8993A4;
  font-size: 12px;
}
</style>
