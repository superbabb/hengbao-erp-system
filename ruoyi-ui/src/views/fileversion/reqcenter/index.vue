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
      <!-- 需求名称：用 el-table 自带的 show-overflow-tooltip。
           不再套自定义 el-tooltip —— 后者会把 el-tooltip 类加到内部 span 上，
           与表格内置的溢出提示机制撞车，出现两个提示框重叠；
           而且它无条件触发，文本未截断时也会弹框。 -->
      <el-table-column label="需求名称" prop="fileName" min-width="170"
        show-overflow-tooltip class-name="req-name-col">
        <template slot-scope="scope">
          <span class="req-name">{{ scope.row.currentVersionOriginalName || scope.row.fileName }}</span>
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
          <!-- 仅「已归档」可派发到组（40 → 50）；同一需求可各派一条线 -->
          <el-button v-if="scope.row.auditStatus === '40'" size="mini" type="text" icon="el-icon-s-promotion"
            @click="handleAssign(scope.row)" v-hasPermi="['system:file:assign:group']">派发</el-button>
          <!-- 仅「开发中」可组内派人（写人员级派发 + 生成过程记录） -->
          <el-button v-if="scope.row.auditStatus === '50'" size="mini" type="text" icon="el-icon-user"
            @click="handleAssignStaff(scope.row)" v-hasPermi="['system:file:assign:staff']">派人</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-show="total > 0" :total="total" :page.sync="queryParams.pageNum"
      :limit.sync="queryParams.pageSize" @pagination="getList" />

    <!-- 派发到组：仅「已归档」可进入 -->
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

    <!-- 组内派人：仅「开发中」可进入 -->
    <el-dialog title="派发给开发人员" :visible.sync="staffVisible" width="460px" append-to-body
      :close-on-click-modal="false">
      <el-form label-width="90px">
        <el-form-item label="需求名称">
          <span class="check-file-name">{{ staffForm.fileName }}</span>
        </el-form-item>
        <el-form-item label="开发线路">
          <el-radio-group v-model="staffForm.lineType" @change="onStaffLineChange">
            <el-radio label="system">系统线</el-radio>
            <el-radio label="industrial">工业化线</el-radio>
          </el-radio-group>
          <div class="edit-tip">只能派发本人所属线路；派人后会按线路生成全部过程记录。</div>
        </el-form-item>
        <el-form-item label="开发人员">
          <el-select v-model="staffForm.devUserId" filterable placeholder="选择开发人员" style="width: 100%"
            :loading="devUserLoading">
            <el-option v-for="u in devUserOptions" :key="u.userId"
              :label="u.nickName ? (u.nickName + '（' + u.userName + '）') : u.userName" :value="u.userId" />
          </el-select>
          <div v-if="!devUserLoading && !devUserOptions.length" class="edit-tip">
            该线路暂无可派发的开发人员（需先为用户分配「系统组」或「工业化组」角色）
          </div>
        </el-form-item>
        <el-form-item label="派发说明">
          <el-input v-model="staffForm.remark" type="textarea" :rows="3" placeholder="可选" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="staffSubmitting" @click="submitAssignStaff">确定</el-button>
        <el-button @click="staffVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- 上传审核弹窗：审核意见必填（前端校验 + 后端兜底） -->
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
            placeholder="可留空；以 / 开头、以 / 结尾，如 /项目A/业务1/" clearable />
          <div class="edit-tip">目录需已存在；填写后归档时一并移动，移动失败会整体回滚。</div>
        </el-form-item>
        <el-form-item label="归档说明">
          <el-input v-model="archiveForm.remark" type="textarea" :rows="3" maxlength="500" show-word-limit
            placeholder="选填" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="archiveSubmitting" @click="submitArchive">确定归档</el-button>
        <el-button @click="archiveVisible = false">取消</el-button>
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
        </el-form-item>
        <el-form-item label="替换附件">
          <el-upload ref="editUpload" action="#" :auto-upload="false" :limit="1" :file-list="editFileList"
            :on-change="onEditFileChange" :on-remove="onEditFileRemove"
            :on-exceed="onEditFileExceed">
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
  </div>
</template>

<script>
import { mapGetters } from 'vuex'
import { listReqCenter, checkReq, submitReqChange, archiveReq, assignReqGroup, assignReqStaff, listDevUsers } from '@/api/fileversion/reqcenter'
import { downloadFile } from '@/api/fileversion/file'

// 状态码 → 需求中心可见权限。
// ⚠ 必须与后端 FileManageServiceImpl.STATUS_VIEW_PERM_SUFFIX 保持一致。
// 权限由 doc/需求中心权限配置.sql 建立，在【系统管理→角色管理】里调整。
const STATUS_VIEW_PERMS = {
  '10': 'system:file:req:view:pending',
  '20': 'system:file:req:view:rejected',
  '30': 'system:file:req:view:passed',
  '40': 'system:file:req:view:archived',
  '50': 'system:file:req:view:developing',
  '60': 'system:file:req:view:finished'
}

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
        currentPath: '',
        checkResult: '1',
        remark: ''
      },
      // 归档弹窗
      archiveVisible: false,
      archiveSubmitting: false,
      archiveForm: { fileId: null, fileName: '', currentPath: '', targetPath: '', remark: '' },
      checkRules: {
        checkResult: [{ required: true, message: '请选择审核结果', trigger: 'change' }],
        remark: [{ required: true, message: '审核意见不能为空', trigger: 'blur' }]
      },
      // 修改需求弹窗
      editVisible: false,
      editSubmitting: false,
      editFile: null,
      editFileList: [],
      // 派发到组弹窗
      assignVisible: false,
      assignSubmitting: false,
      assignForm: {
        fileId: null,
        fileName: '',
        lineType: 'system',
        remark: ''
      },
      // 组内派人弹窗
      staffVisible: false,
      staffSubmitting: false,
      devUserLoading: false,
      devUserOptions: [],
      staffForm: {
        fileId: null,
        fileName: '',
        lineType: 'system',
        devUserId: null,
        remark: ''
      },
      editForm: {
        fileId: null,
        fileName: '',
        auditStatus: '',
        tags: []
      }
    }
  },
  computed: {
    ...mapGetters(['roles', 'permissions']),
    /**
     * 修改弹窗的提示文案：按状态区分。
     * 待审核与已驳回的修改场景不同 —— 前者可只改标签，后者必须换附件
     * （驳回时物理文件已被删除），提示混用会误导。
     */
    editTip() {
      return this.editForm.auditStatus === '20'
        ? '已驳回，请重新选择文件并上传替换后再提交。'
        : ''
    },
    /**
     * 当前用户在需求中心可见的状态码集合。
     * <p>
     * 由 system:file:req:view:* 权限决定（不再写死角色），
     * 与后端 resolveReqCenterStatuses() 口径一致；
     * 后端仍会二次校验，前端此处的过滤只影响 Tab 的显示。
     * 返回空数组表示「不限制」（仅管理员）—— 无权限的普通用户同样会得到
     * 空数组，但后端会返回空数据，不存在越权。
     */
    allowedStatuses() {
      const perms = this.permissions || []
      if (perms.includes('*:*:*')) return []
      return Object.keys(STATUS_VIEW_PERMS).filter(code => perms.includes(STATUS_VIEW_PERMS[code]))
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
        currentPath: row.currentPath || '',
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
    /**
     * 提交修改（标签 + 附件一次性生效）。
     * 二次确认之前不动数据库与物理文件；已驳回状态必须已选附件。
     */
    submitEditChange() {
      const isRejected = this.editForm.auditStatus === '20'
      // 已驳回必须换附件：驳回时物理文件已被删除（T7 设计），
      // 不换附件就提交会得到「状态可下载但文件不存在」的记录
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
    /** 打开派发到组弹窗 */
    handleAssign(row) {
      this.assignForm = {
        fileId: row.fileId,
        fileName: row.currentVersionOriginalName || row.fileName,
        lineType: 'system',
        remark: ''
      }
      this.assignVisible = true
    },
    /** 提交派发（40 已归档 → 50 开发中） */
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
    /** 打开组内派人弹窗 */
    handleAssignStaff(row) {
      this.staffForm = {
        fileId: row.fileId,
        fileName: row.currentVersionOriginalName || row.fileName,
        lineType: 'system',
        devUserId: null,
        remark: ''
      }
      this.devUserOptions = []
      this.staffVisible = true
      this.loadDevUsers('system')
    },
    /** 切换线路时重新加载该线路的开发人员，并清空已选 */
    onStaffLineChange(lineType) {
      this.staffForm.devUserId = null
      this.devUserOptions = []
      this.loadDevUsers(lineType)
    },
    /** 按线路加载开发人员（后端已按角色过滤） */
    loadDevUsers(lineType) {
      this.devUserLoading = true
      listDevUsers(lineType).then(res => {
        this.devUserOptions = res.data || []
      }).catch(() => {
        this.devUserOptions = []
      }).finally(() => {
        this.devUserLoading = false
      })
    },
    /** 提交派人（写人员级派发 + 生成过程记录） */
    submitAssignStaff() {
      if (!this.staffForm.lineType) {
        this.$message.warning('请选择开发线路')
        return
      }
      if (!this.staffForm.devUserId) {
        this.$message.warning('请选择开发人员')
        return
      }
      this.staffSubmitting = true
      assignReqStaff(this.staffForm.fileId, this.staffForm.lineType, this.staffForm.devUserId, this.staffForm.remark)
        .then(() => {
          this.$modal.msgSuccess('派发成功')
          this.staffVisible = false
          this.getList()
        }).catch(() => {}).finally(() => {
          this.staffSubmitting = false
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
     * 提交归档（30 → 40）。
     * 二次确认后才动数据 —— 归档会生成唯一编号，是不可逆的节点。
     * 填了目标路径就一并移动；移动失败时整个归档回滚（由后端事务保证）。
     */
    submitArchive() {
      const target = (this.archiveForm.targetPath || '').trim()
      const tip = target
        ? '确认归档？归档后将生成需求编号，并把文件移动到「' + target + '」。'
        : '确认归档该需求？归档后将生成需求编号，内容锁定不可修改。'
      this.$modal.confirm(tip).then(() => {
        this.archiveSubmitting = true
        return archiveReq(this.archiveForm.fileId, this.archiveForm.remark, target || null)
      }).then(res => {
        const code = res && res.reqCode ? '，编号 ' + res.reqCode : ''
        this.$modal.msgSuccess('归档成功' + code)
        this.archiveVisible = false
        this.getList()
      }).catch(() => {}).finally(() => {
        this.archiveSubmitting = false
      })
    }
  }
}
</script>

<style scoped>
/* 需求名称：
   1. 列上已启用 show-overflow-tooltip，实际截断时由 el-table 统一弹框；
   2. 需要给本列单独加 nowrap 才能产生“溢出”，否则 .cell 默认换行，
      表格判断不出溢出、提示框不会出现；
   3. 自定义 el-tooltip 已移除（原因见模板处注释）。 */
.req-center>>>.el-table .req-name-col .cell {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.req-center .req-name {
  color: #172B4D;
  font-weight: 500;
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

/* 文件路径：可能很长，允许断行，否则会撑破弹窗 */
.req-center .check-file-path {
  color: #606266;
  word-break: break-all;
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
