<template>
  <div class="app-container req-launch">
    <!--
      流程发起独立页面（2026-09-24）。
      原为「我的提交」页的 el-dialog，按 doc/design.txt 改为独立页面：
      在列表页点「流程发起」按钮后路由跳转到本页，不再弹窗。
      本页只负责「提交」；提交后进入审核，项目名称 / 业务类型 / 存放路径由审核在归档时补齐。
    -->
    <el-alert type="info" :closable="false" show-icon style="margin-bottom: 16px"
      title="提交后直接进入审核。项目名称、业务类型与存放路径由审核在归档时补齐。" />

    <!-- 区块 1：基本信息（全部只读，取自当前登录用户） -->
    <div class="form-section">
      <div class="form-section-title">基本信息</div>
      <el-form label-width="100px" size="small">
        <el-row :gutter="24">
          <el-col :xs="24" :sm="12">
            <el-form-item label="申请人">
              <span class="readonly-text">{{ baseInfo.nickName || '--' }}</span>
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="申请日期">
              <span class="readonly-text">{{ baseInfo.applyDate || '--' }}</span>
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="用户身份">
              <span class="readonly-text">{{ baseInfo.roleLabel || '--' }}</span>
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="部门">
              <span class="readonly-text">{{ baseInfo.deptName || '--' }}</span>
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
    </div>

    <!-- 区块 2：提交需求信息 -->
    <div class="form-section">
      <div class="form-section-title">提交需求信息</div>
      <el-form ref="launchForm" :model="launchForm" label-width="100px" size="small" class="launch-form">
        <el-form-item label="文件" required>
          <el-upload ref="launchUpload" action="#" :auto-upload="false" :limit="1" :file-list="fileList"
            :on-change="onFileChange" :on-remove="onFileRemove" :on-exceed="onFileExceed">
            <el-button size="mini" icon="el-icon-upload2">选择文件</el-button>
          </el-upload>
          <div class="edit-tip">仅支持单个文件。</div>
        </el-form-item>
        <el-form-item label="文件名" required>
          <el-input v-model="launchForm.fileName" placeholder="选择文件后自动填充，可修改" maxlength="200"
            @input="onFileNameInput" />
        </el-form-item>
        <el-form-item label="备注">
          <!-- 备注保持选填：提需求的人常常只是甩一个文件，强制填写只会增加无意义的门槛 -->
          <el-input v-model="launchForm.remark" type="textarea" :rows="3" maxlength="200" show-word-limit
            placeholder="选填，最多 200 字" />
        </el-form-item>
      </el-form>
    </div>

    <!--
      同系列文件与版本查重（2026-09-28；展示范围同日改为所有人）。
      选完文件 / 改完文件名后自动查一次：
        · series     —— 同系列的全部文件（含他人上传，带上传人与状态）
        · duplicated —— 这个版本号是否已存在（判重范围同样是所有人）
      展示与判重**同范围**，免得出现「提示有重复、列表里却一条也看不到」的矛盾。
      命中重复时禁用「提交」，后端在提交时还会再校一道。
    -->
    <div class="form-section">
      <div class="form-section-title">
        相关文件
        <span v-if="seriesLoading" class="series-loading">查询中…</span>
      </div>

      <el-alert v-if="dupInfo" type="error" :closable="false" show-icon style="margin-bottom: 12px"
        :title="'该版本已存在：' + (dupInfo.originalName || '')"
        :description="'状态：' + (dupInfo.auditStatusLabel || dupInfo.auditStatus || '') + '。请确认版本号后再提交。'" />

      <div v-if="seriesChecked" class="series-box">
        <div v-if="!seriesList.length" class="series-empty">这是该系列的第一个文件。</div>
        <div v-else class="series-list">
          <div v-for="(r, i) in seriesList" :key="i" class="series-row">
            <span class="series-version">{{ r.versionLabel ? ('V' + r.versionLabel) : '无版本号' }}</span>
            <span class="series-name" :title="r.originalName">{{ r.originalName }}</span>
            <el-tag size="mini" :type="seriesTagType(r.auditStatus)" effect="plain">
              {{ r.auditStatusLabel || r.auditStatus }}
            </el-tag>
            <!-- 上传人：本人标「我」，其余显示账号名（历史数据可能为空） -->
            <span class="series-owner" :class="{ 'is-mine': r.mine }">
              {{ r.mine ? '我' : (r.createBy || '--') }}
            </span>
            <span class="series-time">{{ parseTime(r.createTime, '{y}-{m}-{d} {h}:{i}') }}</span>
            <span class="series-req">{{ r.reqCode || '--' }}</span>
          </div>
        </div>
      </div>
      <div v-else class="series-hint">选择文件或填入文件名后，会自动查一下有没有相关记录。</div>
    </div>

    <!-- 底部操作区：取消 / 提交（暂存按 2026-09-24 拍板不做 —— 后端没有草稿态） -->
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
// 区块 1 要「申请人 / 身份 / 部门」—— store 里只有昵称与角色键，部门得问一次自己
import { getUserProfile } from '@/api/system/user'

export default {
  name: 'ReqLaunch',
  data() {
    return {
      submitting: false,
      // el-upload 用的是非自动上传（action="#"），选中后手动取 raw 提交
      fileList: [],
      launchFile: null,
      launchForm: { fileName: '', remark: '' },
      // 区块 1「基本信息」（只读）：申请人与身份先取 store，部门再向 profile 接口补
      baseInfo: { nickName: '', applyDate: '', roleLabel: '', deptName: '' },
      // 同系列查重（2026-09-28）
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
  created() {
    this.loadBaseInfo()
  },
  methods: {
    /**
     * 区块 1「基本信息」。
     * <p>
     * 申请人 / 身份 / 部门都是当前登录用户自己的信息，只读展示。
     * store 里只有昵称与角色（且是角色键，如 common），部门根本没有，
     * 所以再问一次 `/system/user/profile`；接口挂了就退化成 store 里的值，
     * 不让页面因为一次请求失败就显示成空白。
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
        console.warn('[ReqLaunch] 取用户资料失败，区块 1 降级显示：', err)
      })
    },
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
       * 文件清掉了，文件名也跟着清（2026-09-28 用户要求）。
       * 否则会留下一个指向不存在文件的名字：用户以为还能提交，
       * 点下去又被「请选择要上传的文件」拦住 —— 白填一次。
       * 同系列提示也一并作废，免得还挂着上一个文件查出来的结果。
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
        if (this.launchForm.remark) {
          formData.append('remark', this.launchForm.remark)
        }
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
     * 文件名变化 → 防抖查一次（2026-09-28）。
     * 每敲一下就发请求太吵，500ms 静默后再查。
     */
    onFileNameInput() {
      if (this.seriesTimer) {
        clearTimeout(this.seriesTimer)
      }
      // 改名后旧的判重结果立刻作废，免得「改了名字按钮还灰着」
      this.dupInfo = null
      this.seriesTimer = setTimeout(() => {
        this.checkSeries()
      }, 500)
    },
    /**
     * 查同系列 + 版本判重。
     * 判重口径由后端保证与提交时一致，所以这里的结果可以直接当事。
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
    /** 状态标签配色（与「我的提交」的版本弹窗同口径） */
    seriesTagType(status) {
      return {
        '10': 'warning', '20': 'danger', '30': 'primary',
        '40': 'success', '50': 'primary', '60': 'success'
      }[status] || 'info'
    },
    /** 取消：不发任何请求，直接回列表页 */
    handleCancel() {
      this.$router.push('/mysubmit')
    }
  }
}
</script>

<style scoped>
/* 区块：基本信息 / 提交需求信息（与「我的提交」弹窗视觉保持一致） */
.req-launch .form-section {
  margin-bottom: 18px;
}
.req-launch .form-section-title {
  margin-bottom: 12px;
  padding-left: 8px;
  border-left: 3px solid #409EFF;
  font-weight: 600;
  color: #303133;
}
.req-launch .readonly-text {
  color: #606266;
}
.req-launch .edit-tip {
  color: #909399;
  font-size: 12px;
  line-height: 1.5;
  margin-top: 4px;
}
/* 独立页面是全宽，表单区限宽免得输入框被拉成一整行 */
.req-launch .launch-form {
  max-width: 720px;
}
/* 底部操作区：与表单左对齐（label-width 100px） */
.req-launch .form-footer {
  margin-top: 8px;
  padding-left: 100px;
}

/* 同系列列表（2026-09-28） */
.req-launch .series-loading {
  margin-left: 8px;
  font-size: 12px;
  font-weight: 400;
  color: #909399;
}
.req-launch .series-hint {
  color: #909399;
  font-size: 12px;
}
.req-launch .series-empty {
  padding: 6px 0;
  color: #909399;
  font-size: 13px;
}
.req-launch .series-box {
  max-width: 720px;
}
.req-launch .series-list {
  border: 1px solid #ebeef5;
  border-radius: 6px;
  overflow: hidden;
}
.req-launch .series-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 8px 12px;
  font-size: 13px;
  border-bottom: 1px solid #f2f6fc;
}
.req-launch .series-row:last-child {
  border-bottom: none;
}
.req-launch .series-version {
  min-width: 62px;
  flex-shrink: 0;
  color: #004DA3;
  font-weight: 600;
}
.req-launch .series-name {
  flex: 1;
  min-width: 0;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.req-launch .series-owner {
  min-width: 70px;
  flex-shrink: 0;
  font-size: 12px;
  color: #909399;
}
.req-launch .series-owner.is-mine {
  color: #004DA3;
  font-weight: 600;
}
.req-launch .series-time {
  flex-shrink: 0;
  font-size: 12px;
  color: #909399;
}
.req-launch .series-req {
  min-width: 130px;
  flex-shrink: 0;
  font-size: 12px;
  color: #909399;
  text-align: right;
}
</style>
