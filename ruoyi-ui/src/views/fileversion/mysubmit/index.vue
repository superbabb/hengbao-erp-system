<template>
  <div class="app-container my-submit">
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
      <el-table-column label="状态" width="100" align="center">
        <template slot-scope="scope">
          <dict-tag :options="dict.type.req_status" :value="scope.row.auditStatus" />
        </template>
      </el-table-column>
      <el-table-column label="更新时间" prop="updateTime" width="160" align="center">
        <template slot-scope="scope">
          <span>{{ parseTime(scope.row.updateTime || scope.row.createTime, '{y}-{m}-{d} {h}:{i}') }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="300" align="center" fixed="right">
        <template slot-scope="scope">
          <!-- 已驳回的附件已被物理删除（T7），不提供下载入口 -->
          <el-button v-if="scope.row.auditStatus !== '20'" size="mini" type="text" icon="el-icon-download"
            @click="handleDownload(scope.row)" v-hasPermi="['system:file:download']">下载</el-button>
          <!-- 仅待审核 / 已驳回可修改（重走审核）；已归档及以上不可改内容 -->
          <el-button v-if="isEditable(scope.row)" size="mini" type="text" icon="el-icon-edit"
            @click="handleOpenEdit(scope.row)" v-hasPermi="['system:file:req:edit']">
            {{ scope.row.auditStatus === '20' ? '重新提交' : '修改' }}
          </el-button>
          <!-- 已归档及以上可提交新版本；无待审核版本时才出现（C2：禁止同时提交多个） -->
          <el-button v-if="canAddVersion(scope.row)" size="mini" type="text" icon="el-icon-upload2"
            @click="handleOpenAddVersion(scope.row)" v-hasPermi="['system:file:version']">新版本</el-button>
          <el-button size="mini" type="text" icon="el-icon-tickets"
            @click="handleOpenVersions(scope.row)">版本</el-button>
          <el-button size="mini" type="text" icon="el-icon-time"
            @click="handleOpenTimeline(scope.row)">时间线</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-show="total > 0" :total="total" :page.sync="queryParams.pageNum"
      :limit.sync="queryParams.pageSize" @pagination="getList" />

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
        <el-button @click="editVisible = false">关闭</el-button>
      </div>
    </el-dialog>

    <!-- 上传新版本弹窗 -->
    <el-dialog title="提交新版本" :visible.sync="addVersionVisible" width="560px" append-to-body
      :close-on-click-modal="false">
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 12px"
        title="新版本将重新走一遍审核流程；审核通过并归档后才会取代当前版本对外提供下载。" />
      <el-form ref="versionForm" :model="versionForm" label-width="100px">
        <el-form-item label="版本名称" required>
          <el-input v-model="versionForm.versionName" placeholder="请输入" />
        </el-form-item>
        <el-form-item label="文件">
          <el-upload ref="versionUpload" :action="versionUploadUrl" :headers="{ Authorization: getToken() }"
            :data="versionForm" :limit="1" :file-list="versionFileList" :on-success="handleVersionUploadSuccess"
            :before-upload="beforeVersionUpload" :on-change="handleVersionFileChange" :auto-upload="false" drag>
            <i class="el-icon-upload" />
            <div class="el-upload__text">将文件拖到此处，或<em>点击上传</em></div>
          </el-upload>
        </el-form-item>
        <el-form-item label="标签">
          <el-select v-model="versionForm.tags" multiple collapse-tags placeholder="请选择标签" style="width:100%"
            clearable>
            <el-option v-for="d in dict.type.sys_business_type" :key="d.value" :label="d.label" :value="d.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="版本描述">
          <el-input v-model="versionForm.versionDesc" type="textarea" :rows="3" maxlength="200" show-word-limit />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" @click="submitVersionUpload" :disabled="uploading" icon="el-icon-upload2">提交
        </el-button>
        <el-button @click="addVersionVisible = false" icon="el-icon-close">取消</el-button>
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
import { submitReqChange, getReqTimeline } from '@/api/fileversion/reqcenter'
import { operTypeLabel } from '@/utils/fileversion/operType'
import { getToken } from '@/utils/auth'

export default {
  name: 'MySubmit',
  dicts: ['req_status', 'sys_business_type'],
  data() {
    return {
      loading: true,
      showSearch: true,
      total: 0,
      list: [],
      // 与首页快捷入口一一对应：审核中 / 已驳回 / 已归档 / 已完成。
      // 「已归档」是**合并口径**（30 审核通过 + 40 已归档 + 50 开发中）——
      // 对提需求的人而言三者没有区别（用户 2026-09-16 确认），故不再拆三个 Tab。
      statusTabs: [
        { value: 'all', label: '全部' },
        { value: 'auditing', label: '审核中' },
        { value: '20', label: '已驳回' },
        { value: 'archived', label: '已归档' },
        { value: '60', label: '已完成' }
      ],
      activeStatus: 'all',
      queryParams: {
        pageNum: 1,
        pageSize: 10,
        fileName: null,
        projectName: null,
        auditStatus: null
      },
      // 修改 / 重新提交
      editVisible: false,
      editSubmitting: false,
      editFile: null,
      editFileList: [],
      editForm: { fileId: null, fileName: '', auditStatus: '', tags: [] },
      // 上传新版本
      addVersionVisible: false,
      uploading: false,
      versionFileList: [],
      versionForm: { fileId: null, versionName: '', versionDesc: '', tags: [] },
      versionUploadUrl: process.env.VUE_APP_BASE_API + '/system/file/upload/version',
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
    this.getList()
  },
  methods: {
    // 上传组件需要手动带 Authorization 头（el-upload 不走 axios 拦截器）
    getToken,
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
    /** 查询列表 */
    getList() {
      this.loading = true
      this.queryParams.auditStatus = this.activeStatus === 'all' ? null : this.activeStatus
      listMySubmit(this.queryParams).then(res => {
        this.list = res.rows || []
        this.total = res.total || 0
      }).catch(() => {
        this.list = []
        this.total = 0
      }).finally(() => {
        this.loading = false
      })
    },
    /** 切换状态池 */
    handleStatusChange() {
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
    /** 是否可修改：仅待审核（10）与已驳回（20） */
    isEditable(row) {
      return row.auditStatus === '10' || row.auditStatus === '20'
    },
    /**
     * 是否可提交新版本：已归档及以上，且当前没有待审核版本。
     * hasPendingVersion 由后端 SQL 带出（存在 audit_status='10' 的版本即为 '1'），
     * 与后端 C2 校验双重把关，避免用户点了才被拒。
     */
    canAddVersion(row) {
      const s = row.auditStatus
      if (!s || String(s) < '40') return false
      return row.hasPendingVersion !== '1'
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
        auditStatus: row.auditStatus,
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
    /** 打开提交新版本弹窗，默认继承当前版本的标签 */
    handleOpenAddVersion(row) {
      this.versionForm = {
        fileId: row.fileId,
        versionName: '',
        versionDesc: '',
        tags: (row.tags || []).slice()
      }
      this.versionFileList = []
      this.addVersionVisible = true
      this.$nextTick(() => {
        this.$refs.versionUpload && this.$refs.versionUpload.clearFiles()
      })
    },
    handleVersionFileChange(file, fileList) {
      this.versionFileList = fileList
    },
    beforeVersionUpload() {
      this.uploading = true
      return true
    },
    submitVersionUpload() {
      if (!this.versionFileList.length || !this.versionForm.versionName) {
        this.$message.warning('请填写版本名称并选择文件')
        return
      }
      this.$modal.confirm('确认提交新版本？提交后将进入待审核状态。').then(() => {
        this.$refs.versionUpload.submit()
      }).catch(() => {})
    },
    handleVersionUploadSuccess(res) {
      this.uploading = false
      if (res.code === 200) {
        this.$message.success(res.msg || '已提交，等待审核')
        this.addVersionVisible = false
        this.getList()
      } else {
        this.$message.error(res.msg)
      }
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
