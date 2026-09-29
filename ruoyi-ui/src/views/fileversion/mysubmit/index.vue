<template>
  <div class="app-container my-submit">
    <!--
      流程发起（S6 / 2026-09-22）。
      位置：页面顶部、Tag 之上（原来是塞在查询表单里的「上传」按钮；
      2026-09-28 查询区下沉到 Tab 之后，它就成了最上面那一行）。
      改名理由：它发起的是「提交→审核→归档」整条流程，不只是传一个文件。
    -->
    <div class="flow-launch-bar">
      <el-button type="success" icon="el-icon-upload2" size="small" @click="goLaunch"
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

    <!--
      查询区（S5 查询下沉 2026-09-22；2026-09-28 从 Tag 上方移到这里）。
      表单绑的是**当前 Tab 自己的**条件对象，切 Tab 不会把上一条查询带过去、
      也不会把页码重置掉。位置改到 Tab 之下、表格之上后，
      搜索框在视觉上就归于当前那个 Tab 了。
    -->
    <el-form :model="curQuery" ref="queryForm" size="small" :inline="true" v-show="showSearch"
      label-width="80px" style="margin-top: 4px">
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

    <!--
      修改 / 重新提交弹窗已移除（2026-09-28）：改为跳转独立页面 reqedit.vue。
      页面路由 /reqedit，带 fileId 与几个基础字段，见 handleOpenEdit。
    -->

    <!--
      流程发起弹窗已移除（2026-09-24）：改为跳转独立页面。
      页面组件：views/fileversion/mysubmit/launch.vue，路由 /reqlaunch。
      见 doc/流程发起-独立页面改造方案.md
    -->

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
import { getReqTimeline } from '@/api/fileversion/reqcenter'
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
    getTagLabels(tags) {
      if (!tags || !tags.length) return []
      const map = {}
      ;(this.dict.type.sys_business_type || []).forEach(d => { map[d.value] = d.label })
      return tags.map(t => map[t] || t)
    },
         
    goLaunch() {
      this.$router.push("/reqlaunch").catch(() => {});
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
    /**
     * 打开修改 / 重新提交**独立页面**（2026-09-28 从弹窗改成页面）。
     * <p>
     * 带 fileId 与几个基础字段过去；**提交时后端仍按 fileId 查真实记录**，
     * 所以 query 里的值即便被改动也不影响写入结果。
     * 没另开一个「查单条」接口，是因为只为填两个只读字段不值得。
     */
    handleOpenEdit(row) {
      this.$router.push({
        path: '/reqedit',
        query: {
          fileId: row.fileId,
          fileName: row.currentVersionOriginalName || row.fileName || '',
          status: row.latestVersionAuditStatus || '',
          tags: (row.tags || []).join(',')
        }
      })
    },
    /**
     * 打开版本记录弹窗 */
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
