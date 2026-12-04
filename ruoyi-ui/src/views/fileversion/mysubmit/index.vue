<template>
  <div class="app-container my-submit">
    <!--
      流程发起入口：位于页面顶部、Tag 之上。
      发起的是「提交 → 审核 → 归档」整条流程。
    -->
    <div class="flow-launch-bar">
      <el-button type="success" icon="el-icon-upload2" size="small" @click="goLaunch"
        v-hasPermi="['system:file:req:submit']">流程发起</el-button>
    </div>

    <!--
      状态 Tab：固定渲染全部状态，不受需求中心的状态可见性权限控制。
      这是「本人提交的东西」，应能看到完整状态。
    -->
    <el-tabs v-model="activeStatus" @tab-click="handleStatusChange">
      <el-tab-pane v-for="t in statusTabs" :key="t.value" :label="t.label" :name="t.value" />
    </el-tabs>

    <!--
      查询区：表单绑的是**当前 Tab 自己的**条件对象，切 Tab 不会带走上一条查询、
      也不会重置页码。
    -->
    <el-form :model="curQuery" ref="queryForm" size="small" :inline="true" v-show="showSearch"
      label-width="80px" style="margin-top: 4px">
      <el-form-item label="需求名称" prop="fileName">
        <el-input id="fileName" v-model="curQuery.fileName" placeholder="输入需求名称" clearable style="width: 200px"
          @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item label="项目名称" prop="projectName">
        <el-input id="projectName" v-model="curQuery.projectName" placeholder="输入项目名称" clearable style="width: 200px"
          @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" size="mini" @click="handleQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" size="mini" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <el-table ref="submitTable" v-loading="loading" :data="list" size="small" border
      :default-sort="{ prop: 'updateTime', order: 'descending' }" @sort-change="onSortChange">
      <el-table-column label="需求编号" prop="reqCode" width="150" align="center" sortable="custom">
        <template slot-scope="scope">
          <span v-if="scope.row.reqCode">{{ scope.row.reqCode }}</span>
          <span v-else>--</span>
        </template>
      </el-table-column>
      <!-- 需求名称：用 el-table 自带的 show-overflow-tooltip，不叠自定义 tooltip -->
      <el-table-column label="需求名称" prop="fileName" min-width="170" sortable="custom"
        show-overflow-tooltip class-name="req-name-col">
        <template slot-scope="scope">
          <span class="req-name">{{ scope.row.currentVersionOriginalName || scope.row.fileName }}</span>
        </template>
      </el-table-column>
      <el-table-column label="项目名称" prop="projectName" min-width="110" show-overflow-tooltip sortable="custom">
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
      <el-table-column label="更新时间" prop="updateTime" width="160" align="center" sortable="custom"
        :sort-orders="['descending','ascending',null]">
        <template slot-scope="scope">
          <span>{{ parseTime(scope.row.updateTime || scope.row.createTime, '{y}-{m}-{d} {h}:{i}') }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="300" align="center" fixed="right">
        <template slot-scope="scope">
          <!--
            连续 v-if 的 el-button 必须各带 key：同标签同父级，
            不写 key 会被 Vue 当作同一元素复用，配合 v-hasPermi 动 DOM 时可能错位。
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

    <!-- 修改 / 重新提交走独立页面 reqedit.vue（路由 /aux/reqedit，带 fileId） -->

    <!-- 流程发起走独立页面 launch.vue（路由 /aux/reqlaunch） -->

    <!-- 版本列表弹窗：各版本状态一览（T28 决策 C1） -->
    <el-dialog custom-class="app-dialog" title="版本记录" :visible.sync="versionsVisible" append-to-body>
      <div class="version-file-name">{{ versionFileLabel }}</div>
      <el-table v-loading="versionsLoading" :data="versionList" size="mini" border max-height="420"
        :default-sort="{ prop: 'versionNumber', order: 'descending' }">
        <el-table-column label="版本号" prop="versionNumber" width="80" align="center" sortable :sort-method="sortByVersion" />
        <el-table-column label="原始文件名" prop="originalName" min-width="220" show-overflow-tooltip sortable />
        <el-table-column label="状态" prop="auditStatus" width="100" align="center" sortable :sort-method="sortByAuditStatus">
          <template slot-scope="scope">
            <el-tag size="mini" :type="versionStatusType(scope.row.auditStatus)">
              {{ versionStatusLabel(scope.row.auditStatus) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="当前版本" prop="isCurrent" width="90" align="center" sortable :sort-method="sortByIsCurrent">
          <template slot-scope="scope">
            <span v-if="scope.row.isCurrent === '1'">是</span>
            <span v-else>--</span>
          </template>
        </el-table-column>
        <el-table-column label="上传时间" prop="createTime" width="160" align="center" sortable>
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
    <el-dialog custom-class="app-dialog" title="需求时间线" :visible.sync="timelineVisible" append-to-body>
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
import { versionStatusLabel, versionStatusType } from '@/utils/fileversion/dict'
import { applyTableSort, compareCode } from '@/utils/fileversion/tableSort'

/**
 * 可排序列：必须带 sf. 前缀 —— 联的版本派生表 lv 也有 file_name / create_time，
 * 裸列名会歧义报错。
 */
const SORT_COLS = {
  reqCode: 'sf.req_code',
  fileName: 'sf.file_name',
  projectName: 'sf.project_name',
  updateTime: 'sf.update_time'
}

export default {
  name: 'MySubmit',
  dicts: ['req_status', 'sys_business_type'],
  data() {
    return {
      loading: true,
      showSearch: true,
      total: 0,
      list: [],
      // 与首页快捷入口对应：审核中 / 已驳回 / 已归档。
      // 「已归档」是合并口径：30 审核通过 + 40 已归档 + 50 开发中。
      statusTabs: [
        { value: 'auditing', label: '审核中' },
        { value: '20', label: '已驳回' },
        { value: 'archived', label: '已归档' }
      ],
      activeStatus: 'auditing',
      // 每个 Tab 各持一份「条件 + 页码」，key = statusTabs 的 value，由 ensureQuery() 懒创建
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
    // 先把这个 Tab 的条件建好，再查（否则模板读不到 curQuery）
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

    /** 版本号是 varchar，按数值比才对（否则 10 会排在 2 前面），空值排末尾 */
    sortByVersion(a, b) {
      const va = Number(a && a.versionNumber)
      const vb = Number(b && b.versionNumber)
      const na = Number.isNaN(va)
      const nb = Number.isNaN(vb)
      if (na && nb) return 0
      if (na) return 1
      if (nb) return -1
      return va - vb
    },

    /** 状态列按码值排，不按展示文案 */
    sortByAuditStatus(a, b) {
      return compareCode(a && a.auditStatus, b && b.auditStatus)
    },

    /** 当前版本列是/否，按码值排 */
    sortByIsCurrent(a, b) {
      return compareCode(a && a.isCurrent, b && b.isCurrent)
    },
         
    goLaunch() {
      this.$router.push("/aux/reqlaunch").catch(() => {});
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
     * 取（必要时创建）某个 Tab 的查询条件。必须用 $set：Vue2 监听不到新增的 key。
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
     * 切换状态池。不重置页码：每个 Tab 自己记着页码与筛选词。
     */
    handleStatusChange() {
      this.ensureQuery(this.activeStatus)
      // 换页签即换数据集，表头排序一并清掉
      Object.keys(this.queryMap).forEach(k => {
        this.queryMap[k].orderByColumn = null
        this.queryMap[k].isAsc = null
      })
      if (this.$refs.submitTable) {
        this.$refs.submitTable.clearSort()
      }
      this.getList()
    },
    /** 搜索：只作用于当前 Tab */
    handleQuery() {
      this.curQuery.pageNum = 1
      this.getList()
    },
    /** 表头排序：写进当前 Tab 的条件对象，取消时回落 sf.update_time desc */
    onSortChange(sort) {
      // 参数已空说明是切页签清箭头触发的，不用再查一次
      if (!sort || !sort.order) {
        if (!this.curQuery.orderByColumn) {
          return
        }
      }
      applyTableSort(this.curQuery, sort, SORT_COLS)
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
     * 打开修改 / 重新提交独立页面。带 fileId 与几个基础字段过去。
     * 提交时后端按 fileId 查真实记录，query 里的值只用于填充只读字段。
     */
    handleOpenEdit(row) {
      this.$router.push({
        path: '/aux/reqedit',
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
    versionStatusLabel,
    versionStatusType,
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
      /*
       * 新增版本节点：第 1 版叫「上传」，由后端下发并已含在 logs 里，这里跳过；
       * 从 V2 起才作为独立节点，标题用版本名区分来源（并入 / 替换 / 手动上传）。
       */
      const versions = data.versions || []
      versions.forEach(v => {
        if (String(v.versionNumber) === '1') {
          return
        }
        items.push({
          time: v.createTime ? this.parseTime(v.createTime, '{y}-{m}-{d} {h}:{i}') : '',
          sortKey: v.createTime ? new Date(v.createTime).getTime() : 0,
          type: '',
          title: '新增版本 ' + (v.versionName || ('V' + v.versionNumber)),
          detail: v.originalName || '',
          operator: v.createByName || v.createBy || ''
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

/* 流程发起按钮栏：位于搜索栏与 Tag 之间、靠左 */
.my-submit .flow-launch-bar {
  margin: 0 0 10px 0;
  text-align: left;
}

/* S6 标准页面区块：基本信息 / 提交需求信息（区块 3 归档信息在 S7 补）
   .form-section-title 的样式已由全局 ruoyi.scss 提供 */
.my-submit .form-section {
  margin-bottom: 6px;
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
