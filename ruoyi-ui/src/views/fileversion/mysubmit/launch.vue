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
          <el-input v-model="launchForm.fileName" placeholder="选择文件后自动填充，可修改" maxlength="200" />
        </el-form-item>
        <el-form-item label="备注">
          <!-- 备注保持选填：提需求的人常常只是甩一个文件，强制填写只会增加无意义的门槛 -->
          <el-input v-model="launchForm.remark" type="textarea" :rows="3" maxlength="200" show-word-limit
            placeholder="选填，最多 200 字" />
        </el-form-item>
      </el-form>
    </div>

    <!-- 底部操作区：取消 / 提交（暂存按 2026-09-24 拍板不做 —— 后端没有草稿态） -->
    <div class="form-footer">
      <el-button type="primary" :loading="submitting" icon="el-icon-upload2" @click="handleSubmit">
        提交
      </el-button>
      <el-button @click="handleCancel">取消</el-button>
    </div>
  </div>
</template>

<script>
import { submitNewRequirement } from '@/api/fileversion/reqcenter'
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
      baseInfo: { nickName: '', applyDate: '', roleLabel: '', deptName: '' }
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
    },
    onFileRemove() {
      this.fileList = []
      this.launchFile = null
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
</style>
