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
          <dict-tag :options="dict.type.req_status" :value="scope.row.latestVersionAuditStatus" />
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
          <!--
            ⚠ 连续 v-if 的 el-button 必须各带 key（2026-09-17）。
            同标签、同父级且不写 key 时，Vue 会把它们当同一个元素复用 ——
            上一行状态不同导致按钮集合不同，切换后位置会错位。
          -->
          <!-- 已驳回的附件已被物理删除，不提供下载入口 -->
          <el-button v-if="scope.row.latestVersionAuditStatus !== '20'" key="btn-download" size="mini" type="text"
            icon="el-icon-download"
            @click="handleDownload(scope.row)" v-hasPermi="['system:file:download']">下载</el-button>
          <!-- 仅「待审核」状态可审 -->
          <el-button v-if="scope.row.latestVersionAuditStatus === '10'" key="btn-check" size="mini" type="text"
            icon="el-icon-s-check"
            @click="handleOpenCheck(scope.row)" v-hasPermi="['system:file:check:audit']">审核</el-button>
          <!-- 仅 10 待审核 / 20 已驳回 可改（状态一旦离开即锁定） -->
          <el-button v-if="scope.row.latestVersionAuditStatus === '10' || scope.row.latestVersionAuditStatus === '20'"
            key="btn-edit" size="mini" type="text" icon="el-icon-edit" @click="handleOpenEdit(scope.row)"
            v-hasPermi="['system:file:req:edit']">修改</el-button>
          <!-- 仅「审核通过」可归档，归档后生成需求编号 -->
          <el-button v-if="scope.row.latestVersionAuditStatus === '30'" key="btn-archive" size="mini" type="text"
            icon="el-icon-check"
            @click="handleArchive(scope.row)" v-hasPermi="['system:file:archive']">归档</el-button>
          <!-- 仅「已归档」可派发到组（40 → 50）；同一需求可各派一条线 -->
          <el-button v-if="scope.row.latestVersionAuditStatus === '40'" key="btn-assign" size="mini" type="text"
            icon="el-icon-s-promotion"
            @click="handleAssign(scope.row)" v-hasPermi="['system:file:assign:group']">派发</el-button>
          <!--
            派人按钮已于 2026-09-20 **移到「我的任务」页**（需求中心将只对审核角色开放，
            而派发人员不会拿到它的访问权）。
            下方 handleAssignStaff 等方法保留未删 —— 「我的任务」里那套派人弹窗
            就是从它们搬过去的，留着便于对照。
          -->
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
        <el-form-item label="派发去向">
          <!-- V1.6：审核只派向**顶层两个组**；系统组 / 工业化组由开发组派发组长再分 -->
          <el-checkbox-group v-model="assignForm.groupCodes">
            <el-checkbox label="data">数据组</el-checkbox>
            <el-checkbox label="develop">开发组</el-checkbox>
          </el-checkbox-group>
          <div class="edit-tip">
            可多选；同一个组、同一个版本不可重复派发。<br>
            审核只派到组 —— 系统组 / 工业化组由开发组派发组长再往下分。
          </div>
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
        <el-form-item label="开发组">
          <!-- V1.6：先选组，再按该组的支线逐条选人（工业化组有两条支线） -->
          <el-radio-group v-model="staffForm.groupCode" @change="onStaffGroupChange">
            <el-radio label="system">系统组</el-radio>
            <el-radio label="industrial">工业化组</el-radio>
            <el-radio label="data">数据组</el-radio>
          </el-radio-group>
          <div class="edit-tip">只能派发本人所属组；派人后会按支线生成全部过程记录。</div>
        </el-form-item>
        <el-form-item v-for="item in staffForm.lines" :key="item.lineType" :label="item.label">
          <el-select v-model="item.devUserId" filterable placeholder="选择开发人员" style="width: 100%"
            :loading="devUserLoading">
            <el-option v-for="u in devUserOptions" :key="u.userId"
              :label="u.nickName ? (u.nickName + '（' + u.userName + '）') : u.userName" :value="u.userId" />
          </el-select>
        </el-form-item>
        <div v-if="!devUserLoading && !devUserOptions.length" class="edit-tip" style="padding-left: 90px;">
          该组暂无可派发的开发人员（需先为用户分配「系统组」「工业化组」或「数据组」角色）
        </div>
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
    <el-dialog title="归档需求" :visible.sync="archiveVisible" width="560px" append-to-body
      :close-on-click-modal="false">
      <el-form ref="archiveForm" :model="archiveForm" label-width="100px">
        <el-form-item label="需求名称">
          <span class="check-file-name">{{ archiveForm.fileName }}</span>
        </el-form-item>
        <el-form-item label="当前路径">
          <span class="check-file-path">{{ archiveForm.currentPath || '--' }}</span>
        </el-form-item>


        <!--
          目标路径：树形下拉。
          - 逐层展开（三角箭头）+ 全量模糊搜索；
          - 点击节点只选中不展开、也不关闭下拉，可继续选；点面板外才收起；
          - 父文件夹默认收起，选中后自动展开其子文件夹；
          - 根目录不入树，从源头禁止归档到「/」。
        -->
        <el-form-item label="目标路径" required>
          <el-popover v-model="dirPopoverVisible" placement="bottom-start" :width="420" trigger="click">
            <div class="dir-tree-panel">
              <el-input v-model="dirFilter" size="mini" placeholder="搜索目录" clearable
                prefix-icon="el-icon-search" />
              <el-tree ref="dirTree" :data="dirTreeData" node-key="id"
                :props="{ label: 'label', children: 'children' }" :filter-node-method="filterDirNode"
                :expand-on-click-node="false" :default-expand-all="false" highlight-current empty-text="暂无目录"
                @node-click="onDirPick" />
            </div>
            <el-input slot="reference" v-model="archiveForm.targetPath"
              placeholder="可直接输入路径，或点右侧图标从目录树选择">
              <i slot="suffix" class="el-input__icon el-icon-folder-opened" />
            </el-input>
          </el-popover>
          <div class="edit-tip">
            可直接输入（如 /项目A/业务1/），该目录不存在时会连同各级一起自动创建；
            不支持根目录「/」。
          </div>
        </el-form-item>

        <!-- 归属信息不再手填：跟随所选目录自动继承（2026-09-18） -->
        <el-form-item v-if="!archiveForm.mergeIntoFileId" label="继承归属">
          <span class="check-file-path">
            项目：{{ inheritPreview.projectName || '--' }}　业务类型：{{ inheritPreview.tagsText || '跟随目录' }}
          </span>
          <div class="edit-tip">这两项跟随目标目录自动继承，不再手填。</div>
        </el-form-item>

        <!-- 并入需求：列出目标路径下的文件（编号为空显示 ---） -->
        <el-form-item label="并入需求">
          <el-select v-model="archiveForm.mergeIntoFileId" filterable clearable :disabled="!canMergeTarget"
            :loading="mergeLoading" :placeholder="canMergeTarget ? '可选。留空则作为新需求归档' : '请先选择目标路径'"
            style="width:100%">
            <el-option v-for="r in mergeTargets" :key="r.fileId"
              :label="mergeOptionLabel(r)"
              :value="r.fileId" />
          </el-select>
          <div class="edit-tip">
            选中后文件并入其作为新版本，不生成新编号。
          </div>
        </el-form-item>

        <!-- 归属信息已改为跟随目录继承，不再有项目名 / 业务类型输入项 -->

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
import { listReqCenter, checkReq, submitReqChange, archiveReq, assignReqGroup, assignReqStaff, listDevUsers, matchReqByName, listMergeTargets } from '@/api/fileversion/reqcenter'

// V1.6：组 → 支线的映射，与后端 DevGroupEnum / DevLineEnum 保持一致。
// 派人时先选组，再按这里的支线逐条选人 —— 工业化组因此有两个选人框。
const GROUP_LINES = {
  system: [{ lineType: 'system', label: '系统线' }],
  industrial: [
    { lineType: 'industrial_dev', label: '工业化线·开发' },
    { lineType: 'industrial_test', label: '工业化线·测试' }
  ],
  data: [{ lineType: 'data', label: '数据组线' }]
}
import { downloadFile, listDirTree } from '@/api/fileversion/file'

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
      // 归档弹窗（projectName / tags 在「作为新需求归档」时必填）
      archiveVisible: false,
      archiveSubmitting: false,
      archiveForm: {
        fileId: null,
        fileName: '',
        currentPath: '',
        targetPath: '',
        targetDirId: null,
        // 项目名与业务类型不在这里 —— 2026-09-18 起改为从目标目录继承
        mergeIntoFileId: null,
        remark: ''
      },
      // 目标路径的树形下拉
      dirPopoverVisible: false,
      dirTreeData: [],
      dirFilter: '',
      // 同名匹配结果（打开弹窗时自动查一次，用于预填目标路径）
      matchInfo: { matched: false, prefix: '', fileName: '', projectName: '', tags: [] },
      // 并入目标：只列目标路径下的已归档需求
      mergeTargets: [],
      mergeLoading: false,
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
        // V1.6：去向改为**顶层两个组**（data / develop），存数组
        groupCodes: [],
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
        // V1.6：先选组，再按该组的支线逐条选人（lines 里每项带 lineType / label / devUserId）
        groupCode: 'system',
        lines: [],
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
     * 能否填「并入需求」：目标路径已选定且不是根目录。
     * 根目录下不归属任何项目，把需求并入根目录下的某张表没有语义。
     */
    canMergeTarget() {
      const p = (this.archiveForm.targetPath || '').trim()
      return !!p && p !== '/'
    },
    /**
     * 继承预览。
     * <p>
     * 优先取「同名匹配」的结果（那里带着目标文件的完整归属）；
     * 否则从选中的目录节点取项目名。业务类型只有匹配命中时才知道，
     * 手选目录时显示「跟随目录」—— 后端会去读目录标签，只是前端不预览。
     */
    inheritPreview() {
      if (this.matchInfo && this.matchInfo.matched) {
        return {
          projectName: this.matchInfo.projectName,
          tagsText: this.tagText(this.matchInfo.tags)
        }
      }
      if (!this.archiveForm.targetDirId) {
        return {}
      }
      const node = this.findDirNode(this.dirTreeData, this.archiveForm.targetDirId)
      return { projectName: node ? node.projectName : '' }
    },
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
  watch: {
    /** 目录搜索框 → 过滤树，并把命中路径展开 */
    dirFilter(val) {
      this.$nextTick(() => {
        if (!this.$refs.dirTree) return
        this.$refs.dirTree.filter(val)
        if (val) this.expandFilteredNodes()
      })
    },
    /**
     * 下拉打开时，把输入框当前值同步成搜索词。
     * <p>
     * 路径框现在可编辑，用户往往先敲一半目录名再点开下拉 ——
     * 这时应当按他敲的内容过滤，而不是翻开一个从头开始的列表。
     * 同步后手动再跑一次 filter：新旧值相同时 dirFilter 的 watch 不会触发。
     */
    dirPopoverVisible(val) {
      if (!val) return
      const cur = (this.archiveForm.targetPath || '').trim()
      // 取路径最后一段作为搜索词：输入的通常是「/项目A/业务」，搜「业务」最有用
      const seg = cur.split('/').filter(Boolean).pop() || ''
      this.dirFilter = seg
      this.$nextTick(() => {
        if (!this.$refs.dirTree) return
        this.$refs.dirTree.filter(seg)
        if (seg) this.expandFilteredNodes()
      })
    }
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
        groupCodes: [],
        remark: ''
      }
      this.assignVisible = true
    },
    /** 提交派发（40 已归档 → 50 开发中），可多选 */
    submitAssign() {
      if (!this.assignForm.groupCodes || !this.assignForm.groupCodes.length) {
        this.$message.warning('请至少选择一个派发去向（数据组 / 开发组）')
        return
      }
      this.assignSubmitting = true
      assignReqGroup(this.assignForm.fileId, this.assignForm.groupCodes, this.assignForm.remark)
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
        groupCode: 'system',
        lines: [],
        remark: ''
      }
      this.staffVisible = true
      this.onStaffGroupChange('system')
    },
    /** 切换组：按该组的支线重建选人行，并加载该组开发人员 */
    onStaffGroupChange(groupCode) {
      this.staffForm.lines = (GROUP_LINES[groupCode] || []).map(l => ({
        lineType: l.lineType,
        label: l.label,
        devUserId: null
      }))
      this.devUserOptions = []
      this.loadDevUsers(groupCode)
    },
    /** 按组加载开发人员（后端已按角色过滤） */
    loadDevUsers(groupCode) {
      this.devUserLoading = true
      listDevUsers(groupCode).then(res => {
        this.devUserOptions = res.data || []
      }).catch(() => {
        this.devUserOptions = []
      }).finally(() => {
        this.devUserLoading = false
      })
    },
    /** 提交派人（写人员级派发 + 生成过程记录；可一次派多条支线、各派不同的人） */
    submitAssignStaff() {
      const lines = this.staffForm.lines || []
      if (!lines.length) {
        this.$message.warning('请选择开发组')
        return
      }
      const missing = lines.find(l => !l.devUserId)
      if (missing) {
        this.$message.warning('请为「' + missing.label + '」选择开发人员')
        return
      }
      this.staffSubmitting = true
      assignReqStaff(
        this.staffForm.fileId,
        lines.map(l => l.lineType),
        lines.map(l => l.devUserId),
        this.staffForm.remark
      ).then(() => {
        this.$modal.msgSuccess('派发成功')
        this.staffVisible = false
        this.getList()
      }).catch(() => {}).finally(() => {
        this.staffSubmitting = false
      })
    },
    /** 打开归档弹窗（补齐归属 + 分配路径 + 可选并入已有需求） */
    handleArchive(row) {
      this.archiveForm = {
        fileId: row.fileId,
        fileName: row.currentVersionOriginalName || row.fileName,
        currentPath: row.currentPath || '',
        targetPath: '',
        targetDirId: null,
        mergeIntoFileId: null,
        remark: ''
      }
      this.mergeTargets = []
      this.dirFilter = ''
      this.matchInfo = { matched: false, prefix: '', fileName: '', projectName: '', tags: [] }
      this.archiveVisible = true
      this.loadDirTree()
      this.autoMatchByName(row.fileId)
    },
    /**
     * 按文件名前缀（截断 V 之前）找同系列文档，命中就预填目标路径。
     * 只是「预填」—— 审核仍可改；查不到不算错。
     */
    autoMatchByName(fileId) {
      if (!fileId) return
      matchReqByName(fileId).then(res => {
        const info = (res && res.data) || { matched: false }
        this.matchInfo = info
        if (!info.matched || !info.targetPath) return
        this.archiveForm.targetPath = this.normalizePath(info.targetPath)
        // 目录ID直接取匹配结果里的 —— 不必等目录树加载完
        if (info.targetDirId) {
          this.archiveForm.targetDirId = info.targetDirId
        }
        /*
         * 命中同系列文档时，顺手把它设为**并入目标** ——
         * 归档会变成「作为它的新版本」而不是新建一个编号。
         * ⚠ 只是预选，审核可以清掉。
         */
        if (info.fileId) {
          this.archiveForm.mergeIntoFileId = info.fileId
        }
        this.loadMergeTargets()
        this.$nextTick(() => {
          const tree = this.$refs.dirTree
          if (!tree) return
          const node = this.findDirNodeByPath(tree.data, info.targetPath)
          if (!node) return
          tree.setCurrentKey(node.id)
          const stored = tree.store && tree.store.nodesMap ? tree.store.nodesMap[node.id] : null
          if (stored && stored.childNodes && stored.childNodes.length) {
            stored.expanded = true
          }
        })
      }).catch(() => {})
    },
    /** 按路径在树里找节点 */
    findDirNodeByPath(nodes, path) {
      for (const n of (nodes || [])) {
        if (n.path === path) return n
        const hit = this.findDirNodeByPath(n.children, path)
        if (hit) return hit
      }
      return null
    },
    /** 按 id 在树里找节点 */
    findDirNode(nodes, id) {
      for (const n of (nodes || [])) {
        if (n.id === id) return n
        const hit = this.findDirNode(n.children, id)
        if (hit) return hit
      }
      return null
    },
    /**
     * 并入候选的显示文案：需求名（编号）。
     * 过渡期许多旧数据是直接上传的、没有需求编号，此时编号位显示 --- 而不是留空，
     * 否则看上去像界面出了错。
     */
    mergeOptionLabel(r) {
      const name = r.currentVersionOriginalName || r.fileName || '(未命名)'
      return name + '（' + (r.reqCode || '---') + '）'
    },
    /**
     * 路径统一成「/a/b/」形态。
     * <p>
     * 库里存量数据的 current_path 有的带尾斜杠有的不带，
     * 于是自动填充得到「/学习文档」、手动选目录得到「/学习文档/」，两种写法混着看很乱。
     */
    normalizePath(p) {
      let s = (p || '').trim()
      if (!s) return ''
      if (!s.startsWith('/')) s = '/' + s
      if (!s.endsWith('/')) s = s + '/'
      return s
    },
    /** 标签键 → 中文名 */
    tagText(tags) {
      if (!tags || !tags.length) return ''
      const map = {}
      ;(this.dict.type.sys_business_type || []).forEach(d => { map[d.value] = d.label })
      return tags.map(t => map[t] || t).join('、')
    },
    /** 加载全部目录并组装成树（每次都重拉，避免新建的目录选不到） */
    loadDirTree() {
      listDirTree().then(res => {
        this.dirTreeData = this.buildDirTree(res.data || [])
      }).catch(() => {
        this.dirTreeData = []
      })
    },
    /**
     * 扁平目录列表 → 树。
     * <p>
     * 无子节点的节点**不设 children**（而不是空数组）——
     * el-tree 对空数组也会画展开箭头，而“有箭头”应当严格等价于“真的有子文件夹”。
     */
    buildDirTree(list) {
      const byId = {}
      list.forEach(d => {
        byId[d.fileId] = {
          id: d.fileId,
          label: d.fileName,
          path: d.currentPath || '/',
          parentId: d.parentId,
          projectName: d.projectName,
          children: undefined
        }
      })
      const roots = []
      Object.keys(byId).forEach(k => {
        const node = byId[k]
        const parent = node.parentId ? byId[node.parentId] : null
        if (parent) {
          if (!parent.children) parent.children = []
          parent.children.push(node)
        } else {
          roots.push(node)
        }
      })
      return roots
    },
    /**
     * 目录树模糊过滤。
     * <p>
     * 2026-09-20 修：**自身命中，或任一祖先命中，都保留**。
     * 与审核中心的同名方法保持一致 —— 两处是同一个归档弹窗的两份实现。
     *
     * 原实现只比节点自己的 label，于是搜「归档测试」时：
     * 它自己留下了，但子文件夹「子文件夹1」不匹配，被 el-tree 整个隐藏 ——
     * 展开箭头还在，点开却是空的。而对目录搜索来说，
     * 「命中某个目录」的真实意图往往就是「想看它下面的结构」。
     *
     * 另一方向（子节点命中、父链保留）本来由 el-tree 自己保证。
     */
    filterDirNode(value, data, node) {
      if (!value) return true
      const kw = value.toLowerCase()
      if (!node) {
        // 防御：拿不到 Node 实例时退化为只比自身
        return (data && data.label || '').toLowerCase().indexOf(kw) >= 0
      }
      let cur = node
      while (cur) {
        const label = (cur.data && cur.data.label) || ''
        if (label.toLowerCase().indexOf(kw) >= 0) {
          return true
        }
        cur = cur.parent
      }
      return false
    },
    /**
     * 把过滤后仍然可见的节点展开，让命中的目录连同其子文件夹一眼可见。
     */
    expandFilteredNodes() {
      const tree = this.$refs.dirTree
      if (!tree || !tree.store || !tree.store.nodesMap) return
      Object.keys(tree.store.nodesMap).forEach(id => {
        const node = tree.store.nodesMap[id]
        if (node && node.visible && node.childNodes && node.childNodes.length) {
          node.expanded = true
        }
      })
    },
    /**
     * 选中目录。
     * <p>
     * 只覆盖路径、不关闭下拉 —— 选错了可以马上重选，不必重新点开面板。
     */
    onDirPick(node) {
      if (!node || !node.id) return
      this.archiveForm.targetPath = this.normalizePath(node.path)
      this.archiveForm.targetDirId = node.id
      // 路径变了，原先选中的并入目标很可能不在新目录下 —— 清掉，避免带着失效选择提交
      this.archiveForm.mergeIntoFileId = null
      this.loadMergeTargets()
      const tree = this.$refs.dirTree
      const stored = tree && tree.store && tree.store.nodesMap ? tree.store.nodesMap[node.id] : null
      if (stored && stored.childNodes && stored.childNodes.length) {
        stored.expanded = true
      }
    },
    /**
     * 列出目标目录下已归档的需求（并入候选）。
     * <p>
     * 走专用接口 —— 之前复用 /list 查不到东西：它要先过 resolveParentId
     * （认的是 params.parentPath）再过 minAuditStatus，两处都可能把它卡掉。
     * 专用接口按 parentId 直查、只认 req_code 非空，没有中间环节。
     */
    loadMergeTargets() {
      const dirId = this.archiveForm.targetDirId
      if (!dirId) {
        this.mergeTargets = []
        return
      }
      this.mergeLoading = true
      listMergeTargets(dirId).then(res => {
        this.mergeTargets = res.data || []
      }).catch(() => {
        this.mergeTargets = []
      }).finally(() => {
        this.mergeLoading = false
      })
    },
    /**
     * 提交归档（30 → 40）。
     * 二次确认后才动数据 —— 归档会生成唯一编号（或并入既有编号），是不可逆的节点。
     */
    submitArchive() {
      const merging = !!this.archiveForm.mergeIntoFileId
      // 路径框可手动输入，统一成「/a/b/」后再提交（后端也容错，但先规整总是好的）
      const target = this.normalizePath(this.archiveForm.targetPath)

      // 只剩路径需要拦 —— 项目名 / 业务类型已改为继承，不再校验
      if (!merging && !target) {
        this.$message.warning('请指定存放路径')
        return
      }

      const tip = merging
        ? '确认归档？该文件将作为所选需求的新版本并入，不生成新编号。'
        : '确认归档？归档后将生成需求编号，并把文件移动到「' + target + '」。若目标目录不存在会自动创建。'

      this.$modal.confirm(tip).then(() => {
        this.archiveSubmitting = true
        return archiveReq({
          fileId: this.archiveForm.fileId,
          remark: this.archiveForm.remark,
          targetPath: target || null,
          mergeIntoFileId: this.archiveForm.mergeIntoFileId || null
        })
      }).then(res => {
        const code = res && res.reqCode ? '，编号 ' + res.reqCode : ''
        this.$modal.msgSuccess((res && res.msg) || ('归档成功' + code))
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

<style>
/*
  归档弹窗的目录树下拉。
  注意：el-popover 默认 append-to-body，内容渲染在组件 scope 之外，
  写在 <style scoped> 里不会生效。靠 .dir-tree-panel 前缀把影响面圈住。
*/
.dir-tree-panel {
  max-height: 320px;
  overflow: auto;
}

.dir-tree-panel .el-tree {
  margin-top: 6px;
  max-height: 270px;
  overflow: auto;
}
</style>
