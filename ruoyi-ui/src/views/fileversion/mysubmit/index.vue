<template>
  <div class="app-container my-submit">
    <!-- 查询区（S5 查询下沉 2026-09-22）：表单绑的是**当前 Tab 自己的**条件对象，
         切 Tab 不会把上一条查询带过去，也不会把页码重置掉 -->
    <el-form :model="curQuery" ref="queryForm" size="small" :inline="true" v-show="showSearch" label-width="80px">
      <el-form-item label="需求名称" prop="fileName">
        <el-input v-model="curQuery.fileName" placeholder="输入需求名称" clearable style="width: 200px"
          @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item label="项目名称" prop="projectName">
        <el-input v-model="curQuery.projectName" placeholder="输入项目名称" clearable style="width: 200px"
          @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" size="mini" @click="handleQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" size="mini" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <!--
      流程发起（S6 / 2026-09-22）。
      位置：搜索栏与 Tag 之间、**靠左**（原来是塞在查询表单里的「上传」按钮）。
      改名理由：它发起的是「提交→审核→归档」整条流程，不只是传一个文件。
    -->
    <div class="flow-launch-bar">
      <el-button type="success" icon="el-icon-upload2" size="small" @click="handleOpenSubmitNew"
        v-hasPermi="['system:file:req:submit']">流程发起</el-button>
    </div>

    <!--
      状态 Tab：固定渲染全部状态，**不受需求中心状态可见性权限控制**。
      理由：这是「本人提交的东西」，理应一览无余。
      需求中心那套 system:file:req:view:* 约束的是「别人的需求」的浏览范围，
      商务在需求中心看不到 40 已归档池（对其而言已归档与审核通过无区别），
      但在自己的提交清单里必须能看到自己东西的完整状态。
    -->
    <el-tabs v-model="activeStatus" @tab-click="handleStatusChange">
      <el-tab-pane v-for="t in statusTabs" :key="t.value" :label="t.label" :name="t.value" />
    </el-tabs>

    <el-table v-loading="loading" :data="list" size="small" border>
      <el-table-column label="需求编号" prop="reqCode" width="150" align="center">
        <template slot-scope="scope">
          <span v-if="scope.row.reqCode">{{ scope.row.reqCode }}</span>
          <span v-else>--</span>
        </template>
      </el-table-column>
      <!-- 需求名称：用 el-table 自带的 show-overflow-tooltip。
           不再套自定义 el-tooltip —— 那会与表格内置的溢出提示撞车，出现两个提示框重叠。 -->
      <el-table-column label="需求名称" prop="fileName" min-width="170"
        show-overflow-tooltip class-name="req-name-col">
        <template slot-scope="scope">
          <span class="req-name">{{ scope.row.currentVersionOriginalName || scope.row.fileName }}</span>
        </template>
      </el-table-column>
      <el-table-column label="项目名称" prop="projectName" min-width="110" show-overflow-tooltip>
        <template slot-scope="scope">{{ scope.row.projectName || '--' }}</template>
      </el-table-column>
      <el-table-column label="标签" min-width="110">
        <template slot-scope="scope">
          <el-tooltip v-if="scope.row.tags && scope.row.tags.length"
            :content="getTagLabels(scope.row.tags).join('、')" placement="top" :open-delay="100">
            <div class="tag-cell">
              <!-- tags 里存的是字典键（如 001），必须映射为中文名再展示 -->
              <el-tag v-for="(t, ti) in getTagLabels(scope.row.tags)" :key="ti" size="mini" effect="plain"
                style="margin: 1px 3px 1px 0">{{ t }}</el-tag>
            </div>
          </el-tooltip>
          <span v-else>--</span>
        </template>
      </el-table-column>
      <el-table-column label="更新时间" prop="updateTime" width="160" align="center">
        <template slot-scope="scope">
          <span>{{ parseTime(scope.row.updateTime || scope.row.createTime, '{y}-{m}-{d} {h}:{i}') }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="300" align="center" fixed="right">
        <template slot-scope="scope">
          <!--
            ⚠ 连续 v-if 的 el-button 必须各带 key（2026-09-17）。
            它们同标签、同父级，不写 key 会被 Vue 当作同一个元素复用；
            配合 v-hasPermi 动过 DOM 时就可能错位。
          -->
          <!-- 已驳回的附件已被物理删除（T7），不提供下载入口 -->
          <el-button v-if="scope.row.latestVersionAuditStatus !== '20'" key="btn-download" size="mini" type="text"
            icon="el-icon-download"
            @click="handleDownload(scope.row)" v-hasPermi="['system:file:download']">下载</el-button>
          <!-- 仅待审核 / 已驳回可修改（重走审核）；已归档及以上不可改内容 -->
          <el-button v-if="isEditable(scope.row)" key="btn-edit" size="mini" type="text" icon="el-icon-edit"
            @click="handleOpenEdit(scope.row)" v-hasPermi="['system:file:req:edit']">
            {{ scope.row.latestVersionAuditStatus === '20' ? '重新提交' : '修改' }}
          </el-button>
          <el-button key="btn-version" size="mini" type="text" icon="el-icon-tickets"
            @click="handleOpenVersions(scope.row)">版本</el-button>
          <el-button key="btn-timeline" size="mini" type="text" icon="el-icon-time"
            @click="handleOpenTimeline(scope.row)">时间线</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-show="total > 0" :total="total" :page.sync="curQuery.pageNum"
      :limit.sync="curQuery.pageSize" @pagination="getList" />

    <!-- 修改 / 重新提交弹窗 -->
    <el-dialog :title="editForm.auditStatus === '20' ? '重新提交审核' : '修改需求'" :visible.sync="editVisible"
      width="580px" append-to-body :close-on-click-modal="false">
      <el-form label-width="90px">
        <el-form-item label="需求名称">
          <span class="check-file-name">{{ editForm.fileName }}</span>
        </el-form-item>
        <el-form-item label="当前状态">
          <dict-tag :options="dict.type.req_status" :value="editForm.auditStatus" />
        </el-form-item>
        <el-form-item label="标签">
          <el-select v-model="editForm.tags" multiple filterable clearable placeholder="选择业务类型"
            style="width: 100%">
            <el-option v-for="d in (dict.type.sys_business_type || [])" :key="d.value" :label="d.label"
              :value="d.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="替换附件">
          <el-upload ref="editUpload" action="#" :auto-upload="false" :limit="1" :file-list="editFileList"
            :on-change="onEditFileChange" :on-remove="onEditFileRemove" :on-exceed="onEditFileExceed">
            <el-button size="mini" icon="el-icon-upload2">选择文件</el-button>
          </el-upload>
          <div class="edit-tip">{{ editTip }}</div>
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="editSubmitting" @click="submitEditChange">
          {{ editForm.auditStatus === '20' ? '重新提交审核' : '确定提交修改' }}
        </el-button>
        <!-- 区块 3：归档信息（S7 / 2026-09-22，按需求文档 §五 规则） -->
        <div class="form-section">
          <div class="form-section-title">归档信息</div>
          <el-form label-width="100px" size="small">
            <el-form-item label="预提交版本">
              <span class="readonly-text">{{ archiveInfo.preSubmitLabel || '--' }}</span>
            </el-form-item>
            <el-form-item label="归档版本">
              <span class="readonly-text">
                {{ archiveInfo.archivedVersion ? ('版本 ' + archiveInfo.archivedVersion) : '--' }}
              </span>
            </el-form-item>
            <el-form-item label="归档版本路径">
              <span class="readonly-text">{{ archiveInfo.currentPath || '--' }}</span>
            </el-form-item>
            <el-form-item label="归档时间">
              <span class="readonly-text">{{ archiveInfo.archiveTime || '--' }}</span>
            </el-form-item>
            <el-form-item label="提交人员">
              <span class="readonly-text">{{ archiveInfo.submitterName || archiveInfo.createBy || '--' }}</span>
            </el-form-item>
            <el-form-item label="提交时间">
              <span class="readonly-text">{{ archiveInfo.createTime || '--' }}</span>
            </el-form-item>
          </el-form>
        </div>

<el-button @click="editVisible = false">关闭</el-button>
      </div>
    </el-dialog>

    <!--
      流程发起（S6 / 2026-09-22）：原「提交需求」弹窗，现按标准页面分区块。
      区块 1 基本信息（只读）· 区块 2 提交需求信息
      区块 3「归档信息」按 §五 规则在 S7 补 —— 这里预留位置，不是漏了。
    -->
    <el-dialog title="流程发起" :visible.sync="submitNewVisible" width="620px" append-to-body
      :close-on-click-modal="false">
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 12px"
        title="提交后直接进入审核。项目名称、业务类型与存放路径由审核在归档时补齐。" />

      <!-- 区块 1：基本信息（全部只读，取自当前登录用户） -->
      <div class="form-section">
        <div class="form-section-title">基本信息</div>
        <el-form label-width="100px" size="small">
          <el-form-item label="申请人">
            <span class="readonly-text">{{ baseInfo.nickName || '--' }}</span>
          </el-form-item>
          <el-form-item label="申请日期">
            <span class="readonly-text">{{ baseInfo.applyDate || '--' }}</span>
          </el-form-item>
          <el-form-item label="用户身份">
            <span class="readonly-text">{{ baseInfo.roleLabel || '--' }}</span>
          </el-form-item>
          <el-form-item label="部门">
            <span class="readonly-text">{{ baseInfo.deptName || '--' }}</span>
          </el-form-item>
        </el-form>
      </div>

      <!-- 区块 2：提交需求信息 -->
      <div class="form-section">
        <div class="form-section-title">提交需求信息</div>
        <el-form ref="submitNewForm" :model="submitNewForm" label-width="100px" size="small">
          <el-form-item label="文件" required>
            <el-upload ref="submitNewUpload" action="#" :auto-upload="false" :limit="1"
              :file-list="submitNewFileList" :on-change="onSubmitNewFileChange" :on-remove="onSubmitNewFileRemove"
              :on-exceed="onSubmitNewFileExceed">
              <el-button size="mini" icon="el-icon-upload2">选择文件</el-button>
            </el-upload>
            <div class="edit-tip">仅支持单个文件。</div>
          </el-form-item>
          <el-form-item label="文件名" required>
            <el-input v-model="submitNewForm.fileName" placeholder="选择文件后自动填充，可修改" maxlength="200" />
          </el-form-item>
          <el-form-item label="备注">
            <el-input v-model="submitNewForm.remark" type="textarea" :rows="3" maxlength="200" show-word-limit />
          </el-form-item>
        </el-form>
      </div>

      <div slot="footer">
        <el-button type="primary" :loading="submitNewSubmitting" @click="submitNewReq" icon="el-icon-upload2">
          提交
        </el-button>
        <el-button @click="submitNewVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- 版本列表弹窗：各版本状态一览（T28 决策 C1） -->
    <el-dialog title="版本记录" :visible.sync="versionsVisible" width="820px" append-to-body>
      <div class="version-file-name">{{ versionFileLabel }}</div>
      <el-table v-loading="versionsLoading" :data="versionList" size="mini" border max-height="420">
        <el-table-column label="版本号" prop="versionNumber" width="80" align="center" />
        <el-table-column label="原始文件名" prop="originalName" min-width="220" show-overflow-tooltip />
        <el-table-column label="状态" width="100" align="center">
          <template slot-scope="scope">
            <el-tag size="mini" :type="versionStatusType(scope.row.auditStatus)">
              {{ versionStatusLabel(scope.row.auditStatus) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="当前版本" width="90" align="center">
          <template slot-scope="scope">
            <span v-if="scope.row.isCurrent === '1'">是</span>
            <span v-else>--</span>
          </template>
        </el-table-column>
        <el-table-column label="上传时间" width="160" align="center">
          <template slot-scope="scope">
            <span>{{ parseTime(scope.row.createTime, '{y}-{m}-{d} {h}:{i}') }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="110" align="center">
          <template slot-scope="scope">
            <!-- 只能下载已归档版本（T28 决策 C3）：待审核/已驳回版本不对提交方之外提供 -->
            <el-button v-if="scope.row.auditStatus === '40' && scope.row.deleteFlag !== '1'" size="mini" type="text"
              icon="el-icon-download" @click="handleDownloadVersion(scope.row)"
              v-hasPermi="['system:file:version:download']">下载</el-button>
            <span v-else>--</span>
          </template>
        </el-table-column>
      </el-table>
      <div class="version-tip">仅「已归档」版本可下载；待审核版本需审核通过归档后才生效。</div>
    </el-dialog>

    <!-- 时间线弹窗 -->
    <el-dialog title="需求时间线" :visible.sync="timelineVisible" width="720px" append-to-body>
      <div v-loading="timelineLoading" class="timeline-wrap">
        <div v-if="!timelineItems.length && !timelineLoading" class="timeline-empty">暂无记录</div>
        <el-timeline v-else>
          <el-timeline-item v-for="(item, idx) in timelineItems" :key="idx" :timestamp="item.time"
            :type="item.type" placement="top">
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
import { listMySubmit } from '@/api/fileversion/mysubmit'
import { downloadFile, downloadVersionFile, getFileVersionList } from '@/api/fileversion/file'
import { submitReqChange, getReqTimeline, submitNewRequirement, getArchiveInfo } from '@/api/fileversion/reqcenter'
// S6：区块 1 要「申请人 / 身份 / 部门」—— store 里只有昵称与角色键，部门得问一次自己
import { getUserProfile } from '@/api/system/user'
import { operTypeLabel } from '@/utils/fileversion/operType'

export default {
  name: 'MySubmit',
  dicts: ['req_status', 'sys_business_type'],
  data() {
    return {
      loading: true,
      showSearch: true,
      total: 0,
      list: [],
      // 与首页快捷入口对应（2026-09-18 调整）：只留审核中 / 已驳回 / 已归档。
      // 「全部」与「已完成」已移除：提需求的人在这里分辨不出这两者与其它 Tab 的区别，
      // 反而让默认落在「全部」上、一进页就是一大堆。
      // 「已归档」仍是**合并口径**（30 审核通过 + 40 已归档 + 50 开发中）——
      // 对提需求的人而言三者没有区别（用户 2026-09-16 确认）。
      statusTabs: [
        { value: 'auditing', label: '审核中' },
        { value: '20', label: '已驳回' },
        { value: 'archived', label: '已归档' }
      ],
      activeStatus: 'auditing',
      // S5 查询下沉（2026-09-22）：每个 Tab 各持一份「条件 + 页码」。
      // key = statusTabs 的 value；由 ensureQuery() 懒创建。
      // 免得切 Tab 时把上一个池的搜索词带过去、还把页码冲成 1。
      queryMap: {},
      // 修改 / 重新提交
      editVisible: false,
      editSubmitting: false,
      editFile: null,
      editFileList: [],
      editForm: { fileId: null, fileName: '', auditStatus: '', tags: [] },
      // S7 归档信息区块（2026-09-22）
      archiveInfo: {},
      // 提交需求（页面顶端入口）：单个文件 + 文件名，直接进审核
      submitNewVisible: false,
      submitNewSubmitting: false,
      submitNewFileList: [],
      submitNewForm: { fileName: '', remark: '' },
      // S6 区块 1「基本信息」（只读）：申请人与身份先取 store，部门再向 profile 接口补
      baseInfo: { nickName: '', applyDate: '', roleLabel: '', deptName: '' },
      // 版本记录
      versionsVisible: false,
      versionsLoading: false,
      versionList: [],
      versionFileLabel: '',
      // 时间线
      timelineVisible: false,
      timelineLoading: false,
      timelineItems: []
    }
  },
  watch: {
    /**
     * 打开「修改 / 重新提交」弹窗时拉一次归档信息（S7 / 2026-09-22）。
     * 流程发起没有需求，也就没有归档信息，不查。
     */
    editVisible(v) {
      if (v && this.editForm.fileId) {
        this.loadArchiveInfo(this.editForm.fileId)
      }
    }
  },
  computed: {
    /**
     * 当前 Tab 的查询条件（S5 查询下沉）。
     * <p>
     * 返回的是 queryMap 里那个**对象本身**，所以模板 v-model 写进去的就是它，
     * 不存在「改了副本、查的却是原件」的问题。
     * created 里已经建好首个 Tab 的条件，正常不会走到兵底分支。
     */
    curQuery() {
      return this.queryMap[this.activeStatus] || { pageNum: 1, pageSize: 10, fileName: null, projectName: null }
    },
    /** 替换附件的提示语：驳回态必须换附件，待审核态可选 */
    editTip() {
      return this.editForm.auditStatus === '20'
        ? '该需求已被驳回，附件已删除，请重新选择文件并上传替换。'
        : '可选。不选则保留现有附件；选择则提交后替换。'
    }
  },
  created() {
    // 支持从首页快捷入口带 status 参数直达对应 Tab（如 status=archived）
    const q = this.$route.query || {}
    if (q.status && this.statusTabs.some(t => t.value === q.status)) {
      this.activeStatus = q.status
    }
    // S5：先把这个 Tab 的条件建好，再查（否则模板读不到 curQuery）
    this.ensureQuery(this.activeStatus)
    this.getList()
  },
  methods: {
    /**
     * 标签键 → 中文名。
     * tags 里存的是业务类型字典（sys_business_type）的键（如 001），
     * 直接渲染会显示成键而不是分类名；映射不到时原样返回，避免把数据「吞掉」。
     */
        /**
     * S7 归档信息区块（2026-09-22）。
     * <p>
     * 六项里「预提交版本」是后端算好的**预测值**：显示成「文件名（版本 x+1）」，
     * x 是该需求目前已归档的最新版本号 —— 即「若这次通过审核并归档，会变成第几版」。
     * 其余五项对未归档的需求会是空的，这是正常的。
     */
    loadArchiveInfo(fileId) {
      this.archiveInfo = {}
      getArchiveInfo(fileId).then(res => {
        this.archiveInfo = res.data || {}
      }).catch((err) => {
        console.warn('[MySubmit] 取归档信息失败：', err)
      })
    },
    getTagLabels(tags) {
      if (!tags || !tags.length) return []
      const map = {}
      ;(this.dict.type.sys_business_type || []).forEach(d => { map[d.value] = d.label })
      return tags.map(t => map[t] || t)
    },
    /** 查询列表 */
    getList() {
      const q = this.ensureQuery(this.activeStatus)
      this.loading = true
      // 状态池永远以当前 Tab 为准，不让条件对象把它带跑（S5）
      q.auditStatus = this.activeStatus
      listMySubmit(q).then(res => {
        this.list = res.rows || []
        this.total = Number(res.total) || Number(0)
      }).catch(() => {
        this.list = []
        this.total = 0
      }).finally(() => {
        this.loading = false
      })
    },
    /**
     * 取（必要时创建）某个 Tab 的查询条件。
     * <p>
     * 必须用 $set：Vue2 监听不到新增的 key，否则第一次切到该 Tab 时模板读到 undefined。
     */
    ensureQuery(status) {
      if (!this.queryMap[status]) {
        this.$set(this.queryMap, status, {
          pageNum: 1,
          pageSize: 10,
          fileName: null,
          projectName: null,
          auditStatus: status
        })
      }
      return this.queryMap[status]
    },
    /**
     * 切换状态池（S5 查询下沉）。
     * <p>
     * 不再重置页码：每个 Tab 自己记着翻到第几页、筛了什么词，切回来还在原处。
     */
    handleStatusChange() {
      this.ensureQuery(this.activeStatus)
      this.getList()
    },
    /** 搜索：只作用于当前 Tab */
    handleQuery() {
      this.curQuery.pageNum = 1
      this.getList()
    },
    /** 重置：只清当前 Tab 的条件，别的 Tab 不动 */
    resetQuery() {
      const q = this.curQuery
      q.fileName = null
      q.projectName = null
      q.pageNum = 1
      this.getList()
    },
    /** 是否可修改：仅待审核（10）与已驳回（20）。过渡期按最新版本状态判定 */
    isEditable(row) {
      const s = row.latestVersionAuditStatus
      return s === '10' || s === '20'
    },
    /** 下载最新已归档版本（后端按主表路径返回，即当前对外版本） */
    handleDownload(row) {
      const fileName = row.currentVersionOriginalName || row.fileName
      downloadFile(row.fileId).then(res => {
        // 响应拦截器返回的已是 data，不能再取一层（会得到 undefined → 垃圾文件）
        const blob = res instanceof Blob ? res : new Blob([res])
        if (!blob || blob.size === 0) {
          this.$message.error('文件内容为空，无法下载')
          return
        }
        const url = window.URL.createObjectURL(blob)
        const link = document.createElement('a')
        link.href = url
        link.download = fileName
        document.body.appendChild(link)
        link.click()
        document.body.removeChild(link)
        window.URL.revokeObjectURL(url)
      }).catch(() => {})
    },
    /** 打开修改 / 重新提交弹窗 */
    handleOpenEdit(row) {
      this.editForm = {
        fileId: row.fileId,
        fileName: row.currentVersionOriginalName || row.fileName,
        // 过渡期：状态以最新版本为准
        auditStatus: row.latestVersionAuditStatus,
        tags: (row.tags || []).slice()
      }
      this.editFile = null
      this.editFileList = []
      this.editVisible = true
      this.$nextTick(() => {
        this.$refs.editUpload && this.$refs.editUpload.clearFiles()
      })
    },
    onEditFileChange(file, fileList) {
      this.editFile = file.raw
      // limit=1 时 on-change 可能回传多个，只保留最后一个
      this.editFileList = fileList.slice(-1)
    },
    onEditFileRemove() {
      this.editFile = null
      this.editFileList = []
    },
    onEditFileExceed(files) {
      this.editFile = files[0]
      this.editFileList = [{ name: files[0].name }]
    },
    /**
     * 提交修改（标签 + 附件一次性生效）。
     * 二次确认之前不动数据库与物理文件；已驳回状态必须已选附件
     * （驳回时物理文件已被删除，不换附件会得到「可下载但文件不存在」的记录）。
     */
    submitEditChange() {
      const isRejected = this.editForm.auditStatus === '20'
      if (isRejected && !this.editFile) {
        this.$message.warning('请先选择要替换的附件')
        return
      }
      const tip = isRejected
        ? '确认重新提交审核？提交后该需求将回到「待审核」状态。'
        : '确认提交修改？'
      this.$modal.confirm(tip).then(() => {
        const formData = new FormData()
        formData.append('fileId', this.editForm.fileId)
        // 标签总是提交当前值（空串 = 清空）
        formData.append('tags', (this.editForm.tags || []).join(','))
        if (this.editFile) {
          formData.append('file', this.editFile)
        }
        this.editSubmitting = true
        return submitReqChange(formData)
      }).then(() => {
        this.$modal.msgSuccess(isRejected ? '已重新提交，等待审核' : '修改已提交')
        this.editVisible = false
        this.getList()
      }).catch(() => {}).finally(() => {
        this.editSubmitting = false
      })
    },
    /** 打开流程发起弹窗（页面顶端入口） */
    handleOpenSubmitNew() {
      this.submitNewForm = { fileName: '', remark: '' }
      this.submitNewFileList = []
      this.submitNewVisible = true
      this.$nextTick(() => {
        this.$refs.submitNewUpload && this.$refs.submitNewUpload.clearFiles()
      })
      this.loadBaseInfo()
    },
    /**
     * 区块 1「基本信息」（S6 / 2026-09-22）。
     * <p>
     * 申请人 / 身份 / 部门都是当前登录用户自己的信息，只读展示。
     * store 里只有昵称与角色（且是角色键，如 common），部门根本没有，
     * 所以再问一次 `/system/user/profile`；接口挂了就退化成 store 里的值，
     * 不让弹窗因为一次请求失败就显示成空白。
     */
    loadBaseInfo() {
      const getter = this.$store.getters
      this.baseInfo = {
        nickName: getter.nickName || getter.name || '',
        applyDate: this.parseTime(new Date(), '{y}-{m}-{d}'),
        roleLabel: (getter.roles || []).join('、'),
        deptName: ''
      }
      getUserProfile().then(res => {
        const d = res.data || {}
        if (d.nickName) {
          this.baseInfo.nickName = d.nickName
        }
        this.baseInfo.deptName = (d.dept && d.dept.deptName) || ''
        if (d.roles && d.roles.length) {
          this.baseInfo.roleLabel = d.roles.map(r => r.roleName || r.roleKey).join('、')
        }
      }).catch((err) => {
        console.warn('[MySubmit] 取用户资料失败，区块 1 降级显示：', err)
      })
    },
    /**
     * 选择文件：填文件名（默认用上传时的名字，用户可改），限制单个。
     * :limit="1" 只管「已选数量」的计数，拖多个文件进来时 on-change 仍会收到多个，
     * 所以这里再截一道，只保留最后一个。
     */
    onSubmitNewFileChange(file, fileList) {
      if (fileList.length > 1) {
        fileList.splice(0, fileList.length - 1)
      }
      this.submitNewFileList = fileList
      if (!this.submitNewForm.fileName) {
        this.submitNewForm.fileName = file.name
      }
    },
    onSubmitNewFileRemove(file, fileList) {
      this.submitNewFileList = fileList
    },
    onSubmitNewFileExceed() {
      this.$message.warning('一次只能上传一个文件')
    },
    /** 提交：单个文件 + 文件名 → 直接进审核 */
    submitNewReq() {
      const picked = this.submitNewFileList[0]
      const file = picked && picked.raw
      if (!file) {
        this.$message.warning('请选择要上传的文件')
        return
      }
      const fileName = (this.submitNewForm.fileName || '').trim()
      if (!fileName) {
        this.$message.warning('请填写文件名')
        return
      }
      this.$modal.confirm('确认提交？提交后将直接进入待审核状态。').then(() => {
        const formData = new FormData()
        formData.append('file', file)
        formData.append('fileName', fileName)
        if (this.submitNewForm.remark) {
          formData.append('remark', this.submitNewForm.remark)
        }
        this.submitNewSubmitting = true
        submitNewRequirement(formData).then(res => {
          this.$message.success(res.msg || '已提交，等待审核')
          this.submitNewVisible = false
          this.getList()
        }).catch(() => {}).finally(() => {
          this.submitNewSubmitting = false
        })
      }).catch(() => {})
    },
    /** 打开版本记录弹窗 */
    handleOpenVersions(row) {
      this.versionFileLabel = row.currentVersionOriginalName || row.fileName
      this.versionList = []
      this.versionsVisible = true
      this.versionsLoading = true
      getFileVersionList(row.fileId).then(res => {
        this.versionList = res.data || []
      }).catch(() => {
        this.versionList = []
      }).finally(() => {
        this.versionsLoading = false
      })
    },
    /** 下载指定历史版本 */
    handleDownloadVersion(row) {
      downloadVersionFile(row.versionId).then(res => {
        const blob = res instanceof Blob ? res : new Blob([res])
        if (!blob || blob.size === 0) {
          this.$message.error('文件内容为空，无法下载')
          return
        }
        const url = window.URL.createObjectURL(blob)
        const link = document.createElement('a')
        link.href = url
        link.download = row.originalName || row.fileName
        document.body.appendChild(link)
        link.click()
        document.body.removeChild(link)
        window.URL.revokeObjectURL(url)
      }).catch(() => {})
    },
    /** 版本级状态中文名（版本级只承载审核流转 10/20/30/40） */
    versionStatusLabel(status) {
      return { '10': '待审核', '20': '已驳回', '30': '待归档', '40': '已归档' }[status] || status || '--'
    },
    versionStatusType(status) {
      return { '10': 'warning', '20': 'danger', '30': 'primary', '40': 'success' }[status] || 'info'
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
     * 合并两个来源为时间线（按时间倒序，最新的在最上面）。
     * checks 是结构化审核记录（含意见），logs 是通用操作流水。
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
.my-submit>>>.el-table .req-name-col .cell {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.my-submit .req-name {
  color: #172B4D;
  font-weight: 500;
}

.my-submit .tag-cell {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  line-height: 1.6;
  width: 100%;
}

.my-submit .check-file-name {
  color: #172B4D;
  font-weight: 500;
  word-break: break-all;
}

/* S6 流程发起（2026-09-22）：位于搜索栏与 Tag 之间、靠左的那个按钮 */
.my-submit .flow-launch-bar {
  margin: 0 0 10px 0;
  text-align: left;
}

/* S6 标准页面区块：基本信息 / 提交需求信息（区块 3 归档信息在 S7 补） */
.my-submit .form-section {
  margin-bottom: 6px;
}
.my-submit .form-section-title {
  margin-bottom: 12px;
  padding-left: 8px;
  border-left: 3px solid #409EFF;
  font-weight: 600;
  color: #303133;
}
.my-submit .readonly-text {
  color: #606266;
}

.my-submit .edit-tip {
  color: #909399;
  font-size: 12px;
  line-height: 1.5;
  margin-top: 4px;
}

.my-submit .version-file-name {
  color: #172B4D;
  font-weight: 500;
  margin-bottom: 10px;
  word-break: break-all;
}

.my-submit .version-tip {
  color: #909399;
  font-size: 12px;
  margin-top: 8px;
}

.my-submit .timeline-wrap {
  min-height: 80px;
  max-height: 480px;
  overflow-y: auto;
}

.my-submit .timeline-empty {
  color: #909399;
  text-align: center;
  padding: 24px 0;
}

.my-submit .timeline-title {
  color: #172B4D;
  font-weight: 500;
}

.my-submit .timeline-detail {
  color: #606266;
  font-size: 13px;
  margin-top: 2px;
  word-break: break-all;
}

.my-submit .timeline-operator {
  color: #909399;
  font-size: 12px;
  margin-top: 2px;
}
</style>
