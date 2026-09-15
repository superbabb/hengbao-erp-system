<template>
  <div class="app-container req-center">
    <!-- 查询区 -->
    <el-form :model="queryParams" ref="queryForm" size="small" :inline="true" v-show="showSearch" label-width="80px">
      <el-form-item label="项目名称" prop="projectName">
        <el-input v-model="queryParams.projectName" placeholder="输入项目名称" clearable style="width: 200px"
          @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item label="需求名称" prop="fileName">
        <el-input v-model="queryParams.fileName" placeholder="输入需求名称" clearable style="width: 200px"
          @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" size="mini" @click="handleQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" size="mini" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <!-- 状态分池 Tab：仅渲染当前角色可见的状态 -->
    <el-tabs v-model="activeStatus" @tab-click="handleStatusChange">
      <!-- 注意：name 不能为 ""。Element UI 的 tabs 在 currentName 为 falsy 时会兜底成 '0'
           并通过 $emit('input') 回写，导致「全部」被当成 auditStatus='0' 传给后端而查不出数据。 -->
      <el-tab-pane label="全部" name="all" />
      <el-tab-pane v-for="d in visibleStatusTabs" :key="d.value" :label="d.label" :name="d.value" />
    </el-tabs>

    <!-- 需求列表 -->
    <el-table v-loading="loading" :data="reqList" size="small" border>
      <!-- 需求编号：归档时生成（REQ-yyyyMMdd-0001），未归档时为空 -->
      <el-table-column label="需求编号" prop="reqCode" width="150" align="center">
        <template slot-scope="scope">
          <span v-if="scope.row.reqCode">{{ scope.row.reqCode }}</span>
          <span v-else>--</span>
        </template>
      </el-table-column>
      <el-table-column label="需求名称" prop="fileName" min-width="170">
        <template slot-scope="scope">
          <el-tooltip :content="scope.row.currentVersionOriginalName || scope.row.fileName" placement="top"
            :open-delay="100">
            <span class="req-name">{{ scope.row.currentVersionOriginalName || scope.row.fileName }}</span>
          </el-tooltip>
        </template>
      </el-table-column>
      <el-table-column label="项目名称" prop="projectName" min-width="110" show-overflow-tooltip>
        <template slot-scope="scope">{{ scope.row.projectName || '--' }}</template>
      </el-table-column>
      <el-table-column label="标签" min-width="100">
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
      <!-- 状态列：需求中心必须展示，用户据此判断项目进展 -->
      <el-table-column label="状态" width="100" align="center">
        <template slot-scope="scope">
          <dict-tag :options="dict.type.req_status" :value="scope.row.auditStatus" />
        </template>
      </el-table-column>
      <el-table-column label="上传人" width="130" show-overflow-tooltip>
        <template slot-scope="scope">
          {{ scope.row.createByNickName ? scope.row.createByNickName + '(' + scope.row.createBy + ')' : scope.row.createBy }}
        </template>
      </el-table-column>
      <el-table-column label="上传时间" prop="createTime" width="160" align="center" />
      <el-table-column label="操作" width="230" align="center" fixed="right">
        <template slot-scope="scope">
          <!-- 已驳回的附件已被物理删除，不提供下载入口 -->
          <el-button v-if="scope.row.auditStatus !== '20'" size="mini" type="text" icon="el-icon-download"
            @click="handleDownload(scope.row)" v-hasPermi="['system:file:download']">下载</el-button>
          <!-- 仅「待审核」状态可审 -->
          <el-button v-if="scope.row.auditStatus === '10'" size="mini" type="text" icon="el-icon-s-check"
            @click="handleOpenCheck(scope.row)" v-hasPermi="['system:file:check:audit']">审核</el-button>
          <!-- 仅 10 待审核 / 20 已驳回 可改（状态一旦离开即锁定） -->
          <el-button v-if="scope.row.auditStatus === '10' || scope.row.auditStatus === '20'" size="mini"
            type="text" icon="el-icon-edit" @click="handleOpenEdit(scope.row)"
            v-hasPermi="['system:file:req:edit']">修改</el-button>
          <!-- 仅「审核通过」可归档，归档后生成需求编号 -->
          <el-button v-if="scope.row.auditStatus === '30'" size="mini" type="text" icon="el-icon-check"
            @click="handleArchive(scope.row)" v-hasPermi="['system:file:archive']">归档</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-show="total > 0" :total="total" :page.sync="queryParams.pageNum"
      :limit.sync="queryParams.pageSize" @pagination="getList" />

    <!-- 上传审核弹窗：审核意见必填（前端校验 + 后端兜底） -->
    <el-dialog title="上传审核" :visible.sync="checkVisible" width="520px" append-to-body
      :close-on-click-modal="false">
      <el-form ref="checkForm" :model="checkForm" :rules="checkRules" label-width="90px">
        <el-form-item label="需求名称">
          <span class="check-file-name">{{ checkForm.fileName }}</span>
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

    <!-- 修改需求：仅 10 待审核 / 20 已驳回 可进入 -->
    <el-dialog title="修改需求" :visible.sync="editVisible" width="580px" append-to-body
      :close-on-click-modal="false">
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
          <div style="margin-top: 8px">
            <el-button size="mini" type="primary" :loading="editSaving" @click="submitEditTags">保存标签</el-button>
          </div>
        </el-form-item>
        <el-form-item label="替换附件">
          <el-upload ref="editUpload" action="#" :auto-upload="false" :limit="1" :file-list="editFileList"
            :on-change="onEditFileChange" :on-remove="onEditFileRemove"
            :on-exceed="onEditFileExceed">
            <el-button size="mini" icon="el-icon-upload2">选择文件</el-button>
          </el-upload>
          <div style="margin-top: 8px">
            <el-button size="mini" type="warning" :loading="editReplacing" :disabled="!editFile"
              @click="submitReplaceFile">上传替换</el-button>
          </div>
          <div class="edit-tip">已驳回，请重新选择文件并上传替换。</div>
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button v-if="editForm.auditStatus === '20'" type="success" :loading="editResubmitting"
          @click="submitResubmit">重新提交审核</el-button>
        <el-button @click="editVisible = false">关闭</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import { mapGetters } from 'vuex'
import { listReqCenter, checkReq, replaceReqFile, updateReqTags, resubmitReq, archiveReq } from '@/api/fileversion/reqcenter'
import { downloadFile } from '@/api/fileversion/file'

export default {
  name: 'ReqCenter',
  dicts: ['req_status', 'sys_business_type'],
  data() {
    return {
      loading: true,
      showSearch: true,
      total: 0,
      reqList: [],
      // 当前选中的状态池（'all' = 全部，即该角色可见的所有状态）
      activeStatus: 'all',
      queryParams: {
        pageNum: 1,
        pageSize: 10,
        projectName: null,
        fileName: null,
        auditStatus: null
      },
      // 上传审核弹窗
      checkVisible: false,
      checkLoading: false,
      checkForm: {
        fileId: null,
        fileName: '',
        checkResult: '1',
        remark: ''
      },
      checkRules: {
        checkResult: [{ required: true, message: '请选择审核结果', trigger: 'change' }],
        remark: [{ required: true, message: '审核意见不能为空', trigger: 'blur' }]
      },
      // 修改需求弹窗
      editVisible: false,
      editSaving: false,
      editReplacing: false,
      editResubmitting: false,
      editFile: null,
      editFileList: [],
      editForm: {
        fileId: null,
        fileName: '',
        auditStatus: '',
        tags: []
      }
    }
  },
  computed: {
    ...mapGetters(['roles']),
    /**
     * 当前角色在需求中心可见的状态码集合
     * 与后端 FileManageServiceImpl.resolveReqCenterStatuses() 保持一致；
     * 后端仍会二次校验，前端此处的过滤只影响 Tab 的显示。
     */
    allowedStatuses() {
      const r = this.roles || []
      if (r.includes('admin')) return []
      if (r.includes('audit')) return ['10', '20', '30']
      // 商务不看「已归档」：在其视角中已归档与审核通过无区别
      if (r.includes('bussiness')) return ['10', '20', '30', '50', '60']
      // 技术需要看到「审核通过」才能执行归档
      if (r.includes('tech')) return ['30', '40', '50', '60']
      return []
    },
    /** 实际渲染的状态 Tab（受角色限制） */
    visibleStatusTabs() {
      const all = this.dict.type.req_status || []
      if (!this.allowedStatuses.length) return all
      return all.filter(d => this.allowedStatuses.includes(d.value))
    }
  },
  created() {
    this.getList()
  },
  methods: {
    /**
     * 标签键 → 中文名。
     * tags 里存的是业务类型字典（sys_business_type）的键（如 001），
     * 直接渲染会显示成键而不是分类名，这里统一做一次映射；
     * 映射不到时原样返回，避免把数据“吞掉”。
     */
    getTagLabels(tags) {
      if (!tags || !tags.length) return []
      const map = {}
      ;(this.dict.type.sys_business_type || []).forEach(d => { map[d.value] = d.label })
      return tags.map(t => map[t] || t)
    },
    /** 查询需求中心列表 */
    getList() {
      this.loading = true
      // 'all' 表示不加状态条件（返回该角色可见的所有状态）；后端仍会按角色二次校验
      this.queryParams.auditStatus = this.activeStatus === 'all' ? null : this.activeStatus
      listReqCenter(this.queryParams).then(res => {
        this.reqList = res.rows
        this.total = res.total
        this.loading = false
      }).catch(() => {
        this.loading = false
      })
    },
    /** 切换状态池 */
    handleStatusChange() {
      this.queryParams.pageNum = 1
      this.getList()
    },
    /** 搜索按钮 */
    handleQuery() {
      this.queryParams.pageNum = 1
      this.getList()
    },
    /** 重置按钮 */
    resetQuery() {
      this.$refs.queryForm && this.$refs.queryForm.resetFields()
      this.queryParams.projectName = null
      this.queryParams.fileName = null
      this.queryParams.pageNum = 1
      this.getList()
    },
    /** 下载附件 */
    handleDownload(row) {
      const fileName = row.currentVersionOriginalName || row.fileName
      downloadFile(row.fileId).then(res => {
        // 响应拦截器已把「错误 JSON」拦成 reject，能走到这里说明拿到的就是文件 Blob 本身
        // （不能写成 res.data —— 拦截器返回的就是 res.data，再取一层会得到 undefined，
        //   最终 new Blob([undefined]) 会生成一个内容为 "undefined" 的垃圾文件）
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
    /** 打开上传审核弹窗 */
    handleOpenCheck(row) {
      this.checkForm = {
        fileId: row.fileId,
        fileName: row.currentVersionOriginalName || row.fileName,
        checkResult: '1',
        remark: ''
      }
      this.checkVisible = true
      this.$nextTick(() => {
        this.$refs.checkForm && this.$refs.checkForm.clearValidate()
      })
    },
    /** 提交审核（通过 / 驳回） */
    submitCheck() {
      this.$refs.checkForm.validate(valid => {
        if (!valid) return
        // 审核意见必填：与后端双重校验
        if (!this.checkForm.remark || !this.checkForm.remark.trim()) {
          this.$message.warning('审核意见不能为空')
          return
        }
        this.checkLoading = true
        checkReq({
          fileId: this.checkForm.fileId,
          checkResult: this.checkForm.checkResult,
          remark: this.checkForm.remark
        }).then(() => {
          this.$modal.msgSuccess('操作成功')
          this.checkVisible = false
          this.getList()
        }).catch(() => {}).finally(() => {
          this.checkLoading = false
        })
      })
    },
    /** 打开修改需求弹窗 */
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
    /** el-upload 选择文件（自动上传关闭，仅暂存 File 对象） */
    onEditFileChange(file, fileList) {
      this.editFile = file.raw
      // limit=1 时 ond-change 可能回传多个，只保留最后一个
      this.editFileList = fileList.slice(-1)
    },
    onEditFileRemove() {
      this.editFile = null
      this.editFileList = []
    },
    onEditFileExceed(files) {
      // 超出 limit 时用新选的文件替换旧的，避免用户必须先手动删除
      this.editFile = files[0]
      this.editFileList = [{ name: files[0].name }]
    },
    /** 保存标签 */
    submitEditTags() {
      this.editSaving = true
      updateReqTags(this.editForm.fileId, this.editForm.tags).then(() => {
        this.$modal.msgSuccess('标签已保存')
        this.getList()
      }).catch(() => {}).finally(() => {
        this.editSaving = false
      })
    },
    /** 上传替换附件 */
    submitReplaceFile() {
      if (!this.editFile) {
        this.$message.warning('请先选择要替换的文件')
        return
      }
      const formData = new FormData()
      formData.append('file', this.editFile)
      formData.append('fileId', this.editForm.fileId)
      this.editReplacing = true
      replaceReqFile(formData).then(() => {
        this.$modal.msgSuccess('附件已替换')
        this.editFile = null
        this.editFileList = []
        this.$refs.editUpload && this.$refs.editUpload.clearFiles()
        this.getList()
      }).catch(() => {}).finally(() => {
        this.editReplacing = false
      })
    },
    /** 驳回后重新提交审核（20 → 10） */
    submitResubmit() {
      this.$modal.confirm('确认重新提交审核？提交后该需求将回到「待审核」状态。').then(() => {
        this.editResubmitting = true
        return resubmitReq(this.editForm.fileId, '')
      }).then(() => {
        this.$modal.msgSuccess('已重新提交，等待审核')
        this.editVisible = false
        this.getList()
      }).catch(() => {}).finally(() => {
        this.editResubmitting = false
      })
    },
    /** 归档（30 → 40），成功后生成需求编号 */
    handleArchive(row) {
      this.$modal.confirm('确认归档该需求？归档后将生成需求编号，内容锁定不可修改。').then(() => {
        return archiveReq(row.fileId, '')
      }).then(res => {
        const code = res && res.reqCode ? '，编号 ' + res.reqCode : ''
        this.$modal.msgSuccess('归档成功' + code)
        this.getList()
      }).catch(() => {})
    }
  }
}
</script>

<style scoped>
/* 需求名称：撑满单元格。
   原来用 inline-block + max-width:100%，宽度只等于文字实际宽度，
   导致「文字上」与「单元格空白处」是两个不同的触发区域，会出现两个提示框重叠。 */
.req-center .req-name {
  display: block;
  width: 100%;
  color: #172B4D;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.req-center .tag-cell {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  line-height: 1.6;
  width: 100%;
}

.req-center .check-file-name {
  color: #172B4D;
  font-weight: 500;
}

.req-center .edit-tip {
  margin-top: 6px;
  color: #8993A4;
  font-size: 12px;
  line-height: 1.5;
}

.req-center>>>.el-tabs__header {
  margin-bottom: 12px;
}

.req-center>>>.el-table .cell {
  word-break: break-word;
}
</style>
