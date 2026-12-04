<template>
  <div class="app-container req-launch">
    <!--
      流程发起独立页面。
      本页只负责提交；提交后进入审核，项目名称 / 业务类型 / 存放路径由审核在归档时补齐。
    -->
    <el-alert type="info" :closable="false" show-icon style="margin-bottom: 16px"
      title="提交后直接进入审核。项目名称、业务类型与存放路径由审核在归档时补齐。" />

    <!--
      顶部只留「文件」与「文件名」两个框，左右并排。
    -->
    <el-form ref="launchForm" :model="launchForm" label-width="70px" size="small" class="launch-top">
      <el-row :gutter="16">
        <el-col :xs="24" :sm="12">
          <el-form-item label="文件" required>
            <el-upload ref="launchUpload" action="#" :auto-upload="false" :limit="1" :file-list="fileList"
              :on-change="onFileChange" :on-remove="onFileRemove" :on-exceed="onFileExceed">
              <el-button size="mini" icon="el-icon-upload2">选择文件</el-button>
            </el-upload>
          </el-form-item>
        </el-col>
        <el-col :xs="24" :sm="12">
          <el-form-item label="文件名" required>
            <el-input v-model="launchForm.fileName" placeholder="选择文件后自动填充，可修改" maxlength="200"
              @input="onFileNameInput" />
          </el-form-item>
        </el-col>
      </el-row>
    </el-form>

    <!--
      同系列文件与版本查重。选完文件 / 改完文件名后自动查一次：
        · series     同系列的全部文件（含他人上传，带上传人与状态）
        · duplicated 该版本号是否已存在（判重范围同样是所有人）
      命中重复时禁用「提交」，后端提交时再校一道。
      没有相关文件时整块不渲染。
    -->
    <div v-if="dupInfo || (seriesChecked && seriesList.length)" class="form-section">
      <div class="form-section-title">
        相关文件
        <span v-if="seriesLoading" class="series-loading">查询中…</span>
      </div>

      <el-alert v-if="dupInfo" type="error" :closable="false" show-icon style="margin-bottom: 12px"
        :title="'该版本已存在：' + (dupInfo.originalName || '')"
        :description="'状态：' + (dupInfo.auditStatusLabel || dupInfo.auditStatus || '') + '。请确认版本号后再提交。'" />

      <!--
        不分页：一个系列通常没几个版本；给一个 max-height 让它内部滚动，
        免得版本多起来把底部的提交按钮顶出屏幕。
      -->
      <el-table v-if="seriesList.length" v-loading="seriesLoading" :data="seriesList" size="small" border
        max-height="420">
        <el-table-column label="版本" prop="versionDisplay" width="110" align="center" sortable>
          <template slot-scope="scope">
            <!--
              只用后端解析出的完整版本名（V1.3 / S1.5）。
              versionLabel 只有数字，自己拼字母会把 S 版本显示成 V 版本。
              两者同源（VersionParser），versionDisplay 为空即表示文件名里没有版本号。
            -->
            {{ scope.row.versionDisplay || '无版本号' }}
          </template>
        </el-table-column>
        <el-table-column label="文件名" prop="originalName" min-width="240" show-overflow-tooltip sortable>
          <template slot-scope="scope">{{ scope.row.originalName || '--' }}</template>
        </el-table-column>
        <el-table-column label="状态" prop="auditStatus" width="110" align="center" sortable
          :sort-method="auditStatusSort">
          <template slot-scope="scope">
            <el-tag size="mini" :type="seriesTagType(scope.row.auditStatus)" effect="plain">
              {{ scope.row.auditStatusLabel || scope.row.auditStatus }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="上传人" prop="createBy" width="110" align="center" sortable>
          <!-- 本人标「我」，其余显示账号名（历史数据可能为空） -->
          <template slot-scope="scope">
            <span :class="{ 'is-mine': scope.row.mine }">
              {{ scope.row.mine ? '我' : (scope.row.createBy || '--') }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="上传时间" prop="createTime" width="160" align="center" sortable>
          <template slot-scope="scope">
            {{ parseTime(scope.row.createTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
          </template>
        </el-table-column>
        <el-table-column label="需求编号" prop="reqCode" width="160" align="center" sortable>
          <template slot-scope="scope">{{ scope.row.reqCode || '--' }}</template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 底部操作区：取消 / 提交 -->
    <div class="form-footer">
      <el-button type="primary" :loading="submitting" :disabled="!!dupInfo" icon="el-icon-upload2"
        @click="handleSubmit">
        提交
      </el-button>
      <el-button @click="handleCancel">取消</el-button>
    </div>
  </div>
</template>

<script>
import { submitNewRequirement, checkReqSeries } from '@/api/fileversion/reqcenter'

export default {
  name: 'ReqLaunch',
  data() {
    return {
      submitting: false,
      // el-upload 用的是非自动上传（action="#"），选中后手动取 raw 提交
      fileList: [],
      launchFile: null,
      launchForm: { fileName: '' },
      // 同系列查重状态
      seriesList: [],          // 本人上传过的同系列文件
      seriesChecked: false,    // 是否已查过一次（控制「第一个文件」提示的显示）
      seriesLoading: false,
      dupInfo: null,           // 命中的重复版本；非 null 时禁用提交
      seriesTimer: null        // 防抖句柄
    }
  },
  beforeDestroy() {
    if (this.seriesTimer) {
      clearTimeout(this.seriesTimer)
    }
  },
  methods: {
    /**
     * 选择文件：填文件名（默认用上传时的名字，用户可改），限制单个。
     * :limit="1" 只管「已选数量」的计数，拖多个文件进来时 on-change 仍会收到多个，
     * 所以这里再截一道，只保留最后一个。
     */
    onFileChange(file, fileList) {
      if (fileList.length > 1) {
        fileList.splice(0, fileList.length - 1)
      }
      this.fileList = fileList
      this.launchFile = file.raw
      if (!this.launchForm.fileName) {
        this.launchForm.fileName = file.name
      }
      // 选完文件立刻查一次同系列（不等防抖 —— 用户刚选完就想看到）
      this.checkSeries()
    },
    onFileRemove() {
      this.fileList = []
      this.launchFile = null
      /*
       * 文件清掉了，文件名与同系列查重结果也一并清。
       * 否则会留下指向不存在文件的名字，或上一个文件查出来的结果。
       */
      this.launchForm.fileName = ''
      if (this.seriesTimer) {
        clearTimeout(this.seriesTimer)
      }
      this.seriesList = []
      this.seriesChecked = false
      this.dupInfo = null
    },
    onFileExceed() {
      this.$message.warning('一次只能上传一个文件')
    },
    /** 提交：单个文件 + 文件名 → 直接进审核 */
    handleSubmit() {
      const file = this.launchFile
      if (!file) {
        this.$message.warning('请选择要上传的文件')
        return
      }
      const fileName = (this.launchForm.fileName || '').trim()
      if (!fileName) {
        this.$message.warning('请填写文件名')
        return
      }
      // 版本重复时按钮已禁用，这里再兜一道（防禁用状态与数据不同步）
      if (this.dupInfo) {
        this.$message.error('该版本已存在，请确认版本号后再提交')
        return
      }
      this.$modal.confirm('确认提交？提交后将直接进入待审核状态。').then(() => {
        const formData = new FormData()
        formData.append('file', file)
        formData.append('fileName', fileName)
        this.submitting = true
        return submitNewRequirement(formData)
      }).then(res => {
        this.$message.success((res && res.msg) || '已提交，等待审核')
        // 回列表页；列表 created 会重新查询，新记录落在「审核中」Tab
        this.$router.push('/mysubmit')
      }).catch(() => {}).finally(() => {
        this.submitting = false
      })
    },
    /**
     * 文件名变化 → 防抖 500ms 后再查一次。
     */
    onFileNameInput() {
      if (this.seriesTimer) {
        clearTimeout(this.seriesTimer)
      }
      // 改名后旧的判重结果作废
      this.dupInfo = null
      this.seriesTimer = setTimeout(() => {
        this.checkSeries()
      }, 500)
    },
    /**
     * 查同系列 + 版本判重。判重口径由后端保证与提交时一致。
     */
    checkSeries() {
      const name = (this.launchForm.fileName || '').trim()
      if (!name) {
        this.seriesList = []
        this.seriesChecked = false
        this.dupInfo = null
        return
      }
      this.seriesLoading = true
      checkReqSeries(name).then(res => {
        const d = res.data || {}
        this.seriesList = d.series || []
        this.dupInfo = d.duplicated ? (d.duplicatedWith || {}) : null
        this.seriesChecked = true
      }).catch(() => {
        // 预检挂了不该挡住提交 —— 后端在提交时还会再校一道，那一道才是保证
        this.seriesList = []
        this.dupInfo = null
        this.seriesChecked = false
      }).finally(() => {
        this.seriesLoading = false
      })
    },
    /** 状态标签配色（与「我的提交」的版本列表同口径） */
    seriesTagType(status) {
      return {
        '10': 'warning', '20': 'danger', '30': 'primary',
        '40': 'success', '50': 'primary', '60': 'success'
      }[status] || 'info'
    },
    /**
     * 状态排序码：展示上 ≥40 统一归并为「已归档」，排序按归并后的码值。
     */
    auditStatusSortCode(status) {
      if (status === null || status === undefined || status === '') {
        return null
      }
      const code = Number(status)
      if (Number.isNaN(code)) {
        return null
      }
      return code >= 40 ? 40 : code
    },
    /** 状态列排序：空值排末尾 */
    auditStatusSort(a, b) {
      const va = this.auditStatusSortCode(a && a.auditStatus)
      const vb = this.auditStatusSortCode(b && b.auditStatus)
      if (va === null && vb === null) {
        return 0
      }
      if (va === null) {
        return 1
      }
      if (vb === null) {
        return -1
      }
      return va - vb
    },
    /** 取消：不发任何请求，直接回列表页 */
    handleCancel() {
      this.$router.push('/mysubmit')
    }
  }
}
</script>

<style scoped>
/* 顶部两个框（文件 / 文件名）：并排、限宽，别被拉成一整行 */
.req-launch .launch-top {
  max-width: 1100px;
  margin-bottom: 18px;
}
/* 相关文件区块 */
.req-launch .form-section {
  margin-bottom: 18px;
}
/* 底部操作区：与顶部表单左对齐（label-width 70px） */
.req-launch .form-footer {
  margin-top: 8px;
  padding-left: 70px;
}

/* 同系列列表 */
.req-launch .series-loading {
  margin-left: 8px;
  font-size: 12px;
  font-weight: 400;
  color: #909399;
}
.req-launch .is-mine {
  color: var(--primary);
  font-weight: 600;
}
</style>
