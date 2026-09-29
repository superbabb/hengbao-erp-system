<template>
  <div class="app-container req-edit">
    <!--
      修改 / 重新提交独立页面（2026-09-28）。
      原为「我的提交」页的 el-dialog，按「流程发起」同样的模式改为独立页面：
      列表页点「修改」/「重新提交」后带 fileId 跳到这里。

      为什么带 query 而不是重新查一次接口：
        列表页手上已有这份数据，再开一个「查单条」接口只为填两个只读字段不划算。
        提交时后端仍然按 fileId 查真实记录，所以 query 里的值被改动也无实际影响。
    -->
    <el-alert v-if="isRejected" type="warning" :closable="false" show-icon style="margin-bottom: 16px"
      title="该需求已被驳回，附件已删除，请重新选择文件并上传替换后再提交。" />
    <el-alert v-else type="info" :closable="false" show-icon style="margin-bottom: 16px"
      title="可选。不选文件则保留现有附件；选择则提交后替换。" />

    <!-- 区块 1：需求信息（只读） -->
    <div class="form-section">
      <div class="form-section-title">需求信息</div>
      <el-form label-width="110px" size="small">
        <el-row :gutter="24">
          <el-col :xs="24" :sm="12">
            <el-form-item label="需求名称">
              <span class="readonly-text break-all">{{ form.fileName || '--' }}</span>
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="当前状态">
              <dict-tag :options="dict.type.req_status" :value="form.auditStatus" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
    </div>

    <!-- 区块 2：修改内容 -->
    <div class="form-section">
      <div class="form-section-title">修改内容</div>
      <el-form label-width="110px" size="small" class="edit-form">
        <el-form-item label="替换附件" :required="isRejected">
          <el-upload ref="editUpload" action="#" :auto-upload="false" :limit="1" :file-list="editFileList"
            :on-change="onEditFileChange" :on-remove="onEditFileRemove" :on-exceed="onEditFileExceed">
            <el-button size="mini" icon="el-icon-upload2">选择文件</el-button>
          </el-upload>
          <div class="edit-tip">仅支持单个文件。{{ isRejected ? '驳回后必须重新选择。' : '' }}</div>
        </el-form-item>
        <!--
          修改备注（2026-09-28）：**选填**。
          写进 sys_file_oper_log.remark —— 在时间线上就是「这次修改」那一条的说明。
          不写 sys_file.remark：那是「上传备注」，覆盖它会让时间线里
          最初的上传节点跟着变味。

          标签编辑入口已移除（标签属待废弃功能，不再给新文件打标签）；
          后端仍收 tags 参数，但这里**不传** —— 见 handleSubmit 的说明。
        -->
        <el-form-item label="修改备注">
          <el-input v-model="form.remark" type="textarea" :rows="3" maxlength="200" show-word-limit
            placeholder="选填，说明这次改了什么" />
        </el-form-item>
      </el-form>
    </div>

    <!-- 区块 3：归档信息（只读，后端算好的预测值） -->
    <div class="form-section">
      <div class="form-section-title">归档信息</div>
      <el-form label-width="110px" size="small">
        <el-row :gutter="24">
          <el-col :xs="24" :sm="12">
            <el-form-item label="预提交版本">
              <span class="readonly-text">{{ archiveInfo.preSubmitLabel || '--' }}</span>
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="归档版本">
              <span class="readonly-text">
                {{ archiveInfo.archivedVersion ? ('版本 ' + archiveInfo.archivedVersion) : '--' }}
              </span>
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="归档版本路径">
              <span class="readonly-text break-all">{{ archiveInfo.currentPath || '--' }}</span>
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="归档时间">
              <span class="readonly-text">{{ archiveInfo.archiveTime || '--' }}</span>
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="提交人员">
              <span class="readonly-text">
                {{ archiveInfo.submitterName || archiveInfo.createBy || '--' }}
              </span>
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="提交时间">
              <span class="readonly-text">{{ archiveInfo.createTime || '--' }}</span>
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
    </div>

    <!-- 底部操作区 -->
    <div class="form-footer">
      <el-button type="primary" :loading="submitting" @click="handleSubmit">
        {{ isRejected ? '重新提交审核' : '确定提交修改' }}
      </el-button>
      <el-button @click="handleCancel">取消</el-button>
    </div>
  </div>
</template>

<script>
import { submitReqChange, getArchiveInfo } from '@/api/fileversion/reqcenter'

export default {
  name: 'ReqEdit',
  dicts: ['req_status', 'sys_business_type'],
  data() {
    return {
      fileId: '',
      submitting: false,
      editFile: null,
      editFileList: [],
      form: { fileName: '', auditStatus: '', remark: '' },
      archiveInfo: {}
    }
  },
  computed: {
    /** 已驳回（20）：必须换附件，附件在驳回时已被物理删除（T7 设计） */
    isRejected() {
      return this.form.auditStatus === '20'
    }
  },
  created() {
    const q = this.$route.query || {}
    this.fileId = q.fileId || ''
    if (!this.fileId) {
      // 直接手输 URL 进来会缺参数 —— 与其显示一张空表单让人填，不如退回列表
      this.$message.error('缺少需求参数，无法打开修改页')
      this.$router.replace('/mysubmit')
      return
    }
    this.form.fileName = q.fileName || ''
    this.form.auditStatus = q.status || ''
    this.loadArchiveInfo()
  },
  methods: {
    /**
     * 归档信息六项（S7 / 2026-09-22）。
     * 「预提交版本」是后端算好的**预测值**：显示成「文件名（版本 x+1）」，
     * x 是该需求目前已归档的最新版本号 —— 即「若这次通过审核并归档，会变成第几版」。
     * 其余五项对未归档的需求会是空的，这是正常的。
     */
    loadArchiveInfo() {
      this.archiveInfo = {}
      getArchiveInfo(this.fileId).then(res => {
        this.archiveInfo = res.data || {}
      }).catch((err) => {
        console.warn('[ReqEdit] 取归档信息失败：', err)
      })
    },
    onEditFileChange(file, fileList) {
      // limit=1 时 on-change 仍可能回传多个，只保留最后一个
      this.editFile = file.raw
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
     * 提交修改。
     * 二次确认之前不动数据库与物理文件；已驳回状态必须已选附件。
     * 后端在替换附件**之前**还会做一次同系列版本查重（与「流程发起」同一个方法），
     * 命中重复会直接返回错误 —— 那一道才是保证。
     */
    handleSubmit() {
      if (this.isRejected && !this.editFile) {
        this.$message.warning('请先选择要替换的附件')
        return
      }
      const tip = this.isRejected
        ? '确认重新提交审核？提交后该需求将回到「待审核」状态。'
        : '确认提交修改？'
      this.$modal.confirm(tip).then(() => {
        const formData = new FormData()
        formData.append('fileId', this.fileId)
        /*
         * **不传 tags**（2026-09-28）。
         * 后端把 tags 的两种取值分得很清楚：null = 不改标签，空串 = 清空标签。
         * 标签编辑入口撤掉后，前端能拿到的只有空值，一 append 就成了「清空」——
         * 于是每次改个备注都会把该需求的历史标签全洗掉。
         * 这里要的是「不改」，所以干脆不传。
         */
        if (this.form.remark) {
          formData.append('remark', this.form.remark)
        }
        if (this.editFile) {
          formData.append('file', this.editFile)
        }
        this.submitting = true
        return submitReqChange(formData)
      }).then(() => {
        this.$message.success(this.isRejected ? '已重新提交，等待审核' : '修改已提交')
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
.req-edit .form-section {
  margin-bottom: 18px;
}
.req-edit .form-section-title {
  margin-bottom: 12px;
  padding-left: 8px;
  border-left: 3px solid #409EFF;
  font-weight: 600;
  color: #303133;
}
.req-edit .readonly-text {
  color: #606266;
}
.req-edit .break-all {
  word-break: break-all;
}
.req-edit .edit-form {
  max-width: 720px;
}
.req-edit .edit-tip {
  color: #909399;
  font-size: 12px;
  line-height: 1.5;
  margin-top: 4px;
}
.req-edit .form-footer {
  margin-top: 8px;
  padding-left: 110px;
}
</style>
