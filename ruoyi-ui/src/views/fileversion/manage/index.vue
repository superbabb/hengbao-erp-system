<template>
  <div class="app-container file-management">

    <!-- 上传进度提示（固定在页面右上方，上传期间显示，按文件数量推进） -->
    <upload-progress-tip :progress="uploadProgress" @close="closeUploadProgress" />

    <!-- 搜索区域 -->
    <file-search-bar :query-params="queryParams" :show-search="showSearch"
      @query="handleQuery" @reset="resetQuery" />

    <!-- 面包屑 + 操作栏 -->
    <file-breadcrumb-bar :current-path="currentPath" :breadcrumb="breadcrumb" :view-mode="viewMode"
      :show-search.sync="showSearch" :is-ghost="isGhost"
      :can-batch-download="canBatchDownload" :can-batch-remove="canBatchRemove"
      @back="goBack" @to-root="goToRoot" @to-directory="goToDirectory"
      @upload-command="handleUploadCommand" @create-folder="openCreateFolder" @replace="openReplacePage"
      @batch-mode="enterBatchMode" @switch-view="switchView" @refresh="getList" />

    <!-- 批量选择操作栏（进入批量模式后显示） -->
    <div v-if="batchMode" class="batch-toolbar">
      <el-checkbox class="batch-check-all" :value="isAllSelected" :indeterminate="isIndeterminate"
        @change="toggleSelectAll">全选</el-checkbox>
      <span class="batch-toolbar-text">已选择 {{ selectedIds.length }} 个文件</span>
      <template v-if="batchAction === null">
        <el-button type="primary" size="mini" icon="el-icon-download" @click="batchDownload">下载</el-button>
        <el-button type="danger" size="mini" icon="el-icon-delete" @click="batchRemove">删除</el-button>
      </template>
      <template v-else>
        <el-button type="primary" size="mini" icon="el-icon-check" @click="confirmBatch">{{ batchAction === 'download' ?
          '确认下载' : '确认删除' }}</el-button>
      </template>
      <el-button size="mini" icon="el-icon-close" @click="exitBatchMode">取消</el-button>
    </div>

    <!-- 文件列表 · 网格视图 -->
    <file-grid-view v-if="viewMode === 'grid'" ref="gridView"
      :items="gridVisibleItems" :columns="gridColumns" :offset-y="gridOffsetY"
      :total-height="gridTotalHeight" :batch-mode="batchMode" :selected-ids="selectedIds"
      :empty="fileList.length === 0 && !loading" :loading="loading"
      :can-remove-file="canRemoveFile"
      @scroll="onScroll" @enter-directory="enterDirectory" @toggle-select="toggleSelect"
      @download="handleDownload" @version="handleVersion" @more="handleFileMore"
      @invalid="handleInvalid" @restore="handleRestore" @delete="handleDelete"
      @set-tags="handleSetTags" @delete-folder="handleDeleteFolder" />

    <!-- 文件列表 · 列表视图 -->
    <file-list-view v-else ref="listView"
      :items="listVisibleItems" :offset-y="listOffsetY" :total-height="listTotalHeight"
      :batch-mode="batchMode" :selected-ids="selectedIds"
      :empty="fileList.length === 0 && !loading" :loading="loading"
      :can-remove-file="canRemoveFile"
      @scroll="onScroll" @enter-directory="enterDirectory" @toggle-select="toggleSelect"
      @download="handleDownload" @version="handleVersion" @more="handleFileMore"
      @invalid="handleInvalid" @restore="handleRestore" @delete="handleDelete"
      @set-tags="handleSetTags" @delete-folder="handleDeleteFolder" />

    <!-- 替换归档件已改为独立页面 /aux/replacereq，本页不再弹窗 -->

    <!-- 新建文件夹对话框 -->
    <folder-create-dialog :visible.sync="createFolderVisible" :form="folderForm" :current-path="currentPath"
      :current-dir-id="currentDirId" :creating="creatingFolder" :dict-type="dict.type.sys_business_type"
      @submit="submitCreateFolder" />

    <!-- 上传文件对话框 -->
    <upload-file-dialog :visible.sync="singleUploadVisible" :form="singleFileForm" :current-path="currentPath"
      :current-dir-id="currentDirId" :selected-file="selectedFile"
      :new-base-name.sync="singleNewBaseName" :uploading="uploading"
      :dict-type="dict.type.sys_business_type" @close="beforeCloseSingleUploadDialog"
      @file-selected="onSingleFileSelected"
      @clear-file="clearSelectedFile" @submit="confirmSingleUpload" />

    <!-- 上传主对话框 -->
    <upload-folder-dialog :visible.sync="uploadVisible" :form="folderFormData" :current-path="currentPath"
      :folder-tree="folderTree" :selected-folder-files="selectedFolderFiles"
      :strip-top-level="stripTopLevel" :uploading="uploading" :dict-type="dict.type.sys_business_type"
      :file-new-dir="getFileNewDir" @close="beforeCloseUploadDialog"
      @folder-selected="onFolderSelected"
      @submit="confirmFolderUpload" />

    <!-- 修改路径对话框 -->
    <move-path-dialog :visible.sync="moveDialogVisible" :form="moveForm" :loading="moveLoading"
      :fetch-suggestions="queryTargetPath" @submit="submitMove" @target-pick="onTargetPathPick" />

    <!-- 设置标签对话框 -->
    <tag-dialog :visible.sync="tagDialogVisible" :form="tagForm" :loading="tagLoading"
      :dict-type="dict.type.sys_business_type" @submit="submitSetTags" />

    <!-- 版本管理 + 上传新版本 -->
    <version-dialog :visible.sync="versionVisible" :add-version-visible.sync="addVersionVisible"
      :title="versionTitle" :display-file-name="versionDisplayFileName" :version-list="versionList"
      :is-locked="isArchivedLocked(currentFile)" :can-submit-new-version="canSubmitNewVersion(currentFile)"
      :version-form="versionForm" :version-file-list="versionFileList" :version-upload-url="versionUploadUrl"
      :token="getToken()" :uploading="uploading" :dict-type="dict.type.sys_business_type"
      :before-upload="beforeVersionUpload" @close="handleVersionDialogClose"
      @add-version="handleAddVersion" @download-version="handleDownloadVersion"
      @set-version-tags="handleSetVersionTags" @set-current-version="handleSetCurrentVersion"
      @invalid-version="handleInvalidVersion" @restore-version="handleRestoreVersion"
      @delete-version="handleDeleteVersion" @upload-success="handleVersionUploadSuccess"
      @file-change="handleVersionFileChange" @submit-upload="submitVersionUpload" />

    <!-- 作废审核申请 -->
    <invalid-apply-dialog :visible.sync="auditDialogVisible" :form="auditForm" :users="auditUsers"
      :audit-type="auditType" @submit="submitAudit" @cancel="cancelAudit"
      @user-change="handleAuditUserChange" />

    <!--
      需求时间线（项目下载页）。
      与审核中心的区别：这里传 scope=public，后端只下发上传/归档日志 + 审核记录，
      派发/返工/完成等内部动作不下发 —— 这是服务端保证，不是前端隐藏。
    -->
    <el-dialog custom-class="app-dialog" title="需求时间线" :visible.sync="timelineVisible" append-to-body>
      <div v-loading="timelineLoading" class="timeline-wrap">
        <div v-if="!timelineItems.length && !timelineLoading" class="timeline-empty">暂无记录</div>
        <el-timeline v-else>
          <el-timeline-item v-for="(item, idx) in timelineItems" :key="idx"
            :timestamp="item.time" :type="item.type" placement="top">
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
import {
  listFile,
  getFileVersionList,
  setCurrentVersion,
  delFile,
  delFolder,
  createFolder,
  delFileVersion,
  downloadFile,
  downloadVersionFile,
  addAudit,
  getAuditUsers,
  restoreFile,
  restoreFileVersion,
  moveFile,
  getFileTags,
  listDirTree,
  setFileTags,
  setVersionTags,
  downloadBatchFiles,
  batchRemoveFile
} from '@/api/fileversion/file'
import { operTypeLabel } from '@/utils/fileversion/operType'
import { getReqTimeline } from '@/api/fileversion/reqcenter'
import { getToken } from '@/utils/auth'
import { checkPermi } from '@/utils/permission'
import { formatFileSize } from '@/utils/fileversion/format'
import { versionStatusLabel, versionStatusType } from '@/utils/fileversion/dict'
import { mapGetters } from 'vuex'

import uploadFolder from './mixins/uploadFolder'
import fileDisplay from './mixins/fileDisplay'
import UploadProgressTip from './components/UploadProgressTip'
import FileSearchBar from './components/FileSearchBar'
import FileBreadcrumbBar from './components/FileBreadcrumbBar'
import FolderCreateDialog from './components/FolderCreateDialog'
import UploadFileDialog from './components/UploadFileDialog'
import UploadFolderDialog from './components/UploadFolderDialog'
import MovePathDialog from './components/MovePathDialog'
import TagDialog from './components/TagDialog'
import VersionDialog from './components/VersionDialog'
import InvalidApplyDialog from './components/InvalidApplyDialog'
import FileGridView from './components/FileGridView'
import FileListView from './components/FileListView'

/*
 * 「修改路径」目标路径候选的展示上限。
 * 不超过 35 条：多了反而要往下翻，不如把关键词敲具体一些。
 */
const PATH_SUGGEST_MAX = 35
const PATH_SUGGEST_EMPTY = 20   // 未输入关键词时列这么多，方便直接浏览

// 虚拟滚动相关常量（去掉分页后，只渲染可视区域内的项）
const LIST_ROW_HEIGHT = 52      // 列表视图每行高度（px，需与 .list-row 实际高度一致）
const GRID_CARD_HEIGHT = 260    // 网格视图卡片固定高度（px，需与 .file-card 固定高度一致）
const GRID_GAP = 16             // 网格卡片间距（px）
const VIRTUAL_OVERSCAN = 8      // 虚拟滚动上下缓冲行数

export default {
  name: 'File',
  dicts: ['sys_business_type'],
  mixins: [uploadFolder, fileDisplay],
  components: {
    UploadProgressTip,
    FileSearchBar,
    FileBreadcrumbBar,
    FolderCreateDialog,
    UploadFileDialog,
    UploadFolderDialog,
    MovePathDialog,
    TagDialog,
    VersionDialog,
    InvalidApplyDialog,
    FileGridView,
    FileListView
  },
  data() {
    return {
      loading: true,
      total: 0,
      fileList: [],
      versionList: [],
      showSearch: true,
      currentPath: '/',
      currentDirId: null,
      currentFolderInfo: {},
      dirStack: [], // 目录栈：记录每层目录的 { fileId, tags, projectName }，用于返回上级/面包屑跳转时恢复自动填充信息
      breadcrumb: [],
      viewMode: 'list', // grid | list
      // 虚拟滚动（去掉分页后，只渲染可视区域内的项）
      scrollTop: 0,
      viewportHeight: 600,
      gridColumns: 4,
      queryParams: {
        pageNum: 1,
        pageSize: 10,
        fileName: null,
        // hideInvalid 由 getList 按角色写入：管理员不传，其他角色传 '1'
        params: { parentPath: '/' }
      },
      createFolderVisible: false,
      versionVisible: false,
      versionDialogDirty: false, // 版本弹窗内是否发生过会改变主列表展示的变更
      addVersionVisible: false,
      folderForm: { folderName: null, remark: null, tags: [], projectName: null },
      currentFile: {},
      versionForm: { fileId: null, versionName: null, versionDesc: null, tags: [] },
      versionFileList: [],
      versionUploadUrl: process.env.VUE_APP_BASE_API + '/system/file/upload/version',
      moveDialogVisible: false,
      moveForm: { fileId: null, fileName: null, currentPath: null, targetPath: null, isFolder: false },
      moveLoading: false,
      /* 文件夹改路径时要排除的路径前缀（自身及其子孙），防止把文件夹移进自己 */
      moveExcludePath: null,
      /* 目标路径的候选目录（懒加载一次）；每项形如 { value: '/A/B/' } */
      dirOptions: [],
      dirOptionsLoading: false,
      tagDialogVisible: false,
      tagForm: { fileId: null, versionId: null, tags: [] },
      tagLoading: false,
      creatingFolder: false,
      loadingUsers: false,
      currentUserName: '',
      auditUsers: [],
      auditDialogVisible: false,
      auditForm: {
        fileId: '',
        versionId: '',
        fileName: '',
        auditUserId: '',
        auditUserName: '',
        auditUserNickName: '',
        applyReason: ''
      },
      auditType: 'file',
      // 批量选择模式（仅在选择批量下载/删除时显示复选框）
      batchMode: false,
      batchAction: null, // 'download' | 'remove'
      selectedIds: [],
      removing: false, // 删除进行中：防止用户等待时重复点击删除导致并发死锁
      // 需求时间线（项目下载页）：
      // 只展示上传/审核/归档，由后端 scope=public 保证（不是前端过滤）
      timelineVisible: false,
      timelineLoading: false,
      timelineItems: []
    }
  },
  computed: {
    ...mapGetters(['roles', 'name']),
    // 版本管理弹窗展示的文件名：取当前版本（is_current = 1）的原始文件名，无则回退文件表文件名，
    // 与列表页展示（fv.original_name）保持一致
    versionDisplayFileName() {
      const list = this.versionList || [];
      const current = list.find(v => v.isCurrent === '1');
      if (current && current.originalName) {
        return current.originalName;
      }
      return this.currentFile.fileName || '';
    },
    versionTitle() {
      const name = this.versionDisplayFileName;
      return name ? name + ' - 版本管理' : '版本管理';
    },
    // 是否为普通用户(ghost)：游客身份只读，隐藏筛选栏与搜索开关
    isGhost() {
      return Array.isArray(this.roles) && this.roles.includes('ghost');
    },
    /** 是否管理员：管理员看得到已作废需求表，其他角色看不到 */
    isAdmin() {
      return Array.isArray(this.roles) && this.roles.includes('admin');
    },
    // 批量操作相关权限（用于“合并/不合并”判断）
    canBatchDownload() {
      return checkPermi(['system:file:batchDownload']);
    },
    canBatchRemove() {
      return checkPermi(['system:file:remove']);
    },
    // 批量选择模式：是否已全选当前目录下的所有文件/文件夹
    isAllSelected() {
      return this.fileList.length > 0 && this.selectedIds.length === this.fileList.length;
    },
    // 批量选择模式：部分选中（用于全选框半选态）
    isIndeterminate() {
      return this.selectedIds.length > 0 && this.selectedIds.length < this.fileList.length;
    },
    // ===== 虚拟滚动计算（列表视图：固定行高）=====
    listVisibleStart() {
      return Math.max(0, Math.floor(this.scrollTop / LIST_ROW_HEIGHT) - VIRTUAL_OVERSCAN);
    },
    listVisibleEnd() {
      return Math.min(this.fileList.length, Math.ceil((this.scrollTop + this.viewportHeight) / LIST_ROW_HEIGHT) + VIRTUAL_OVERSCAN);
    },
    listVisibleItems() {
      return this.fileList.slice(this.listVisibleStart, this.listVisibleEnd);
    },
    listTotalHeight() {
      return this.fileList.length * LIST_ROW_HEIGHT;
    },
    listOffsetY() {
      return this.listVisibleStart * LIST_ROW_HEIGHT;
    },
    // ===== 虚拟滚动计算（网格视图：固定卡片高度 + 固定列数）=====
    gridRowHeight() {
      return GRID_CARD_HEIGHT + GRID_GAP;
    },
    gridTotalRows() {
      return Math.ceil(this.fileList.length / this.gridColumns);
    },
    gridVisibleStartRow() {
      return Math.max(0, Math.floor(this.scrollTop / this.gridRowHeight) - VIRTUAL_OVERSCAN);
    },
    gridVisibleEndRow() {
      return Math.min(this.gridTotalRows, Math.ceil((this.scrollTop + this.viewportHeight) / this.gridRowHeight) + VIRTUAL_OVERSCAN);
    },
    gridVisibleItems() {
      return this.fileList.slice(this.gridVisibleStartRow * this.gridColumns, this.gridVisibleEndRow * this.gridColumns);
    },
    gridTotalHeight() {
      return this.gridTotalRows * this.gridRowHeight;
    },
    gridOffsetY() {
      return this.gridVisibleStartRow * this.gridRowHeight;
    }
  },
  created() {
    this.currentUserName = this.$store.state.user.name
    this.getList()
  },
  mounted() {
    this.updateViewport();
    this.updateGridColumns();
    window.addEventListener('resize', this.handleResize);
  },
  updated() {
    // 渲染态快照：只在关键值变化时打印，避免刷屏
    const sig = [this.viewMode, this.loading, this.fileList.length,
      this.listVisibleItems.length, this.gridVisibleItems.length,
      this.viewportHeight].join('|')
    if (sig === this.listRenderSig) return
    this.listRenderSig = sig
    console.log('[需求表] 渲染态', {
      viewMode: this.viewMode,
      loading: this.loading,
      fileList: this.fileList.length,
      listVisible: this.listVisibleItems.length,
      gridVisible: this.gridVisibleItems.length,
      viewportHeight: this.viewportHeight,
      scrollTop: this.scrollTop,
      listOffsetY: this.listOffsetY,
      gridOffsetY: this.gridOffsetY
    })
    if (this.fileList.length && !this.listRenderSigDumped) {
      this.listRenderSigDumped = true
      // 第一行样本：字段名与类型对不上时，页面会渲染成空白
      console.log('[需求表] 首行样本', JSON.stringify(this.fileList[0]))
    }
  },
  beforeDestroy() {
    window.removeEventListener('resize', this.handleResize);
  },
  methods: {
    /** 当前活动视图的滚动容器；两个视图互斥，只有一个存在 */
    getScrollEl() {
      if (this.viewMode === 'grid') {
        return (this.$refs.gridView && this.$refs.gridView.scrollEl) || null
      }
      return (this.$refs.listView && this.$refs.listView.scrollEl) || null
    },
    getToken,
    // ===== 虚拟滚动 =====
    onScroll(e) {
      this.scrollTop = e.target.scrollTop;
    },
    updateViewport() {
      const el = this.getScrollEl();
      this.viewportHeight = el ? el.clientHeight : 600;
    },
    updateGridColumns() {
      const el = this.getScrollEl();
      if (!el) {
        this.gridColumns = 4;
        return;
      }
      const width = el.clientWidth - 32; // 减去容器左右 padding
      this.gridColumns = Math.max(1, Math.floor((width + GRID_GAP) / (260 + GRID_GAP)));
    },
    handleResize() {
      this.updateViewport();
      this.updateGridColumns();
    },
    switchView(mode) {
      this.viewMode = mode;
      this.scrollTop = 0;
      this.$nextTick(() => {
        this.updateViewport();
        this.updateGridColumns();
      });
    },
    getList(keepScroll) {
      // keepScroll：刷新后保持当前滚动位置（用于弹窗关闭等就地刷新场景），默认回到顶部
      const scrollContainer = keepScroll ? this.getScrollEl() : null;
      const prevScrollTop = scrollContainer ? scrollContainer.scrollTop : 0;
      this.loading = true
      this.queryParams.params.parentPath = this.currentPath;
      // 已作废需求表：管理员不传 hideInvalid（照常展示），其他角色传 '1' 过滤
      this.queryParams.params.hideInvalid = this.isAdmin ? null : '1';
      const t0 = Date.now()
      console.log('[需求表] 发起查询', JSON.stringify(this.queryParams))
      listFile(this.queryParams).then(res => {
        const rows = (res && res.rows) || []
        console.log('[需求表] 返回', Date.now() - t0, 'ms, rows =', rows.length, 'total =', res && res.total)
        this.fileList = rows;
        this.total = (res && res.total) || rows.length;
        this.loading = false
        // 虚拟滚动：数据更新后回到顶部，并重算可视区高度/网格列数
        this.scrollTop = 0;
        this.$nextTick(() => {
          if (scrollContainer) {
            scrollContainer.scrollTop = prevScrollTop;
            this.scrollTop = prevScrollTop;
          }
          this.updateViewport();
          this.updateGridColumns();
        });
      }).catch(err => {
        console.error('[需求表] 查询失败', Date.now() - t0, 'ms', err)
        this.fileList = [];
        this.total = 0;
        this.loading = false
        this.$modal.msgError('需求表加载失败，请查看控制台日志')
      })
    },
    handleQuery() {
      this.queryParams.pageNum = 1;
      this.getList();
    },
    /**
     * 重置 = 清空筛选 + 回到根目录。getList 由 goToRoot 内部触发。
     */
    resetQuery() {
      this.resetForm('queryForm');
      this.clearSearchConditions();
      this.goToRoot();
    },
    clearSearchConditions() {
      this.queryParams.fileName = null;
    },
    openCreateFolder() {
      this.createFolderVisible = true;
      this.creatingFolder = false;
      if (this.currentDirId) {
        this.folderForm = {
          folderName: null,
          remark: null,
          tags: this.currentFolderInfo.tags || [],
          projectName: this.currentFolderInfo.projectName
        };
      } else {
        this.folderForm = { folderName: null, remark: null, tags: [], projectName: null };
      }
    },
    submitCreateFolder() {
      const folderName = this.folderForm.folderName;
      if (!folderName || !folderName.trim()) {
        this.$message.error('请输入文件夹名称');
        return;
      }
      // 根目录新建文件夹时，业务类型与项目名称必填（子目录已自动继承当前目录）
      if (!this.currentDirId) {
        if (!this.folderForm.tags || !this.folderForm.tags.length) {
          this.$message.error('请选择业务类型');
          return;
        }
        if (!this.folderForm.projectName || !this.folderForm.projectName.trim()) {
          this.$message.error('请输入项目名称');
          return;
        }
      }
      this.creatingFolder = true;
      const data = {
        fileName: folderName.trim(),
        remark: this.folderForm.remark,
        parentId: this.currentDirId || 'root',
        tags: this.folderForm.tags || [],
        projectName: this.folderForm.projectName,
        params: { parentPath: this.currentPath }
      };
      createFolder(data).then(res => {
        if (res.code === 200) {
          this.$message.success('新建文件夹成功');
          this.createFolderVisible = false;
          this.getList();
        } else {
          this.$message.error(res.msg);
        }
      }).catch(() => {
        this.$message.error('新建文件夹失败');
      }).finally(() => {
        this.creatingFolder = false;
      });
    },














    handleOpenTimeline(row) {
      this.timelineVisible = true
      this.timelineLoading = true
      this.timelineItems = []
      getReqTimeline(row.fileId, 'public').then(res => {
        this.timelineItems = this.buildTimeline(res.data || {})
      }).catch(() => {
        this.timelineItems = []
      }).finally(() => {
        this.timelineLoading = false
      })
    },
    /**
     * 合并两个来源为时间线。
     * checks 是结构化审核记录（含意见），logs 是通用操作流水。
     * scope=public 下后端只会给 checks + logs(upload/archive)，
     * 所以这里不处理派发节点。按时间倒序，与审核中心一致。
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
          // oper_type 是英文标识（如 upload/archive），必须翻成中文再展示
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
    },
    handleDownload(row) {
      const downloadName = row.isFolder === '1' ? (row.fileName + '.zip') : row.fileName;
      downloadFile(row.fileId).then(res => {
        console.log('下载响应:', res);
        console.log('响应类型:', typeof res);
        console.log('res.data:', res.data);
        console.log('res.data类型:', res.data ? res.data.type : 'undefined');
        console.log('res.headers:', res.headers);

        // 如果res本身就是Blob（某些封装会直接返回data）
        if (res instanceof Blob) {
          // 后端错误时返回的是 JSON（content-type: application/json），识别后提示错误而非下载空文件
          if (res.type === 'application/json') {
            const reader = new FileReader();
            reader.onload = (e) => {
              try {
                const json = JSON.parse(e.target.result);
                this.$message.error(json.msg || '下载失败');
              } catch (err) {
                this.$message.error('下载失败');
              }
            };
            reader.readAsText(res);
            return;
          }
          this.downloadBlob(res, downloadName);
          return;
        }

        // 如果res.data是Blob
        if (res.data && res.data instanceof Blob) {
          // 检查是否是JSON错误响应
          if (res.data.type === 'application/json') {
            const reader = new FileReader();
            reader.onload = (e) => {
              try {
                const json = JSON.parse(e.target.result);
                this.$message.error(json.msg || '下载失败');
              } catch (e) {
                this.$message.error('下载失败');
              }
            };
            reader.readAsText(res.data);
            return;
          }
          this.downloadBlob(res.data, downloadName);
          return;
        }

        // 如果res.data是ArrayBuffer或Uint8Array
        if (res.data) {
          const blob = new Blob([res.data]);
          this.downloadBlob(blob, downloadName);
          return;
        }

        this.$message.error('未知的响应格式');
      }).catch(err => {
        // 错误提示已由响应拦截器统一弹出（它能解析出后端的具体原因），此处只记日志避免重复提示
        console.error('下载错误:', err);
      });
    },
    handleDownloadVersion(row) {
      downloadVersionFile(row.versionId).then(res => {
        // res 就是 Blob 对象
        if (res instanceof Blob) {
          // 检查是否是 JSON 错误响应
          if (res.type === 'application/json') {
            const reader = new FileReader();
            reader.onload = (e) => {
              try {
                const json = JSON.parse(e.target.result);
                this.$message.error(json.msg || '下载失败');
              } catch (e) {
                this.$message.error('下载失败');
              }
            };
            reader.readAsText(res);
            return;
          }

          // 获取文件名：优先使用版本自己的文件名，否则使用父级文件名
          const fileName = row.fileName || this.currentFile.fileName || '下载文件';
          this.downloadBlob(res, fileName);
        } else {
          this.$message.error('未知响应格式');
        }
      }).catch(err => {
        // 错误提示已由响应拦截器统一弹出，此处只记日志避免重复提示
        console.error('下载错误:', err);
      });
    },
    handleDownloadResponse(blob, name) {
      if (!blob) return;
      const reader = new FileReader();
      reader.onload = (e) => {
        try {
          const json = JSON.parse(e.target.result);
          if (json.code !== 200) {
            this.$message.error(json.msg || '下载失败');
            return;
          }
        } catch (e) {
        }
        this.downloadBlob(blob, name);
      };
      reader.onerror = () => {
        this.downloadBlob(blob, name);
      };
      reader.readAsText(blob);
    },
    downloadBlob(blob, name) {
      if (!blob) return;
      const u = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = u;
      a.download = name;
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
      URL.revokeObjectURL(u)
    },
    handleDownloadError(err) {
      if (err.response && err.response.data) {
        const reader = new FileReader();
        reader.onload = (e) => {
          try {
            const json = JSON.parse(e.target.result);
            this.$message.error(json.msg || '下载失败');
          } catch (e) {
            this.$message.error('下载失败');
          }
        };
        reader.readAsText(err.response.data);
      } else {
        this.$message.error('下载失败');
      }
    },
    /**
     * 需求是否已归档锁定（audit_status >= '40'）：内容与附件只读。
     * 文件夹无流转状态，不锁定。
     * 需求级「作废 / 取消作废」不受此限（方案 3.2：40 已归档允许作废）。
     */
    /**
     * 需求是否已归档锁定（audit_status >= '40'）：内容与附件只读。
     * 文件夹无流转状态，不锁定。
     * 需求级「作废 / 取消作废」不受此限（方案 3.2：40 已归档允许作废）。
     *
     * 管理员不受锁限制，
     * 项目下载页与版本管理弹窗的所有按钮均对其放开。
     * 与后端 FileReqLockServiceImpl 口径一致。
     * 详见 doc/过渡期-管理员后门清单.md
     */
    isArchivedLocked(row) {
      if (Array.isArray(this.roles) && this.roles.includes('admin')) return false;
      if (!row || row.isFolder === '1') return false;
      const s = row.auditStatus;
      if (!s) return true; // 历史数据兜底：无流转状态视为已归档
      return String(s) >= '40';
    },
    /**
     * 能否删除该文件。
     * <p>
     * 归档需求（>= 40）默认锁住，只允许「作废」这类软删除；
     * 管理员例外由 {@link #isArchivedLocked} 统一处理，此处不重复判断。
     */
    canRemoveFile(row) {
      return !this.isArchivedLocked(row);
    },
    /**
     * 版本审核状态的中文名（T28）。
     * 版本级只承载审核流转（10/20/30/40），不含开发阶段的 50/60。
     */
    versionStatusLabel,
    /** 版本审核状态的标签配色（T28） */
    versionStatusType,
    /**
     * 已归档需求是否允许提交新版本（T28）。
     * 规则：限上传本人；管理员不受限。未归档需求不限制。
     */
    canSubmitNewVersion(row) {
      if (!row) return false
      if (!this.isArchivedLocked(row)) return true
      const me = this.name
      return !!me && row.createBy === me
    },
    handleVersion(row) {
      this.currentFile = row;
      this.versionDialogDirty = false; // 每次打开重置变更标记
      this.versionVisible = true;
      this.getVersionList(row.fileId)
    },
    // 版本管理弹窗关闭回调：
    // 弹窗内“上传新版本 / 设为当前 / 提交作废申请 / 取消作废”都会改变主列表展示的文件名（跟随当前版本）
    // 与状态，这里统一补一次刷新；未发生变更则跳过，避免无谓请求。刷新时保持滚动位置，避免列表跳回顶部。
    handleVersionDialogClose() {
      if (!this.versionDialogDirty) return;
      this.versionDialogDirty = false;
      this.getList(true);
    },
    getVersionList(id) {
      getFileVersionList(id).then(res => {
        this.versionList = res.data
      })
    },
    handleAddVersion() {
      this.addVersionVisible = true;
      // 标签默认继承“当前版本”（is_current = 1）的标签；无当前版本或该版本无标签时为空，上传前可修改
      const prevVersion = (this.versionList || []).find(v => v.isCurrent === '1') || null;
      const inheritedTags = (prevVersion && Array.isArray(prevVersion.tags)) ? prevVersion.tags.slice() : [];
      this.versionForm = {
        fileId: this.currentFile.fileId,
        versionName: '',
        versionDesc: '',
        tags: inheritedTags
      };
      this.versionFileList = []
    },
    handleVersionFileChange(file, fileList) {
      this.versionFileList = fileList;
    },
    beforeVersionUpload(file) {
      this.uploading = true;
      return true;
    },
    submitVersionUpload() {
      // 只校验有没有选文件（版本名称/描述非必填）
      if (!this.versionFileList.length) return;
      this.$refs.versionUpload.submit()
    },
    handleVersionUploadSuccess(res) {
      this.uploading = false;
      if (res.code === 200) {
        this.$message.success('上传成功');
        this.addVersionVisible = false;
        this.versionDialogDirty = true; // 新版本会成为当前版本，主列表文件名随之变化
        this.getVersionList(this.currentFile.fileId);
      } else {
        this.$message.error(res.msg);
      }
    },
    handleSetCurrentVersion(row) {
      this.$modal.confirm('确定设置为当前版本？').then(() => setCurrentVersion(row.versionId, row.fileId)).then(() => {
        this.$message.success('设置成功');
        this.versionDialogDirty = true; // 当前版本变化，主列表文件名随之变化
        this.getVersionList(this.currentFile.fileId)
      })
    },
    handleDelete(row) {
      if (this.removing) {
        this.$message.warning('正在删除中，请稍候，勿重复操作');
        return;
      }
      const fileId = row.fileId;
      this.$modal.confirm('确定删除该文件（含其所有版本）？').then(() => {
        this.removing = true;
        return delFile(fileId);
      }).then(() => {
        this.getList();
        this.$message.success('删除成功');
      }).finally(() => {
        this.removing = false;
      });
    },
    handleDeleteFolder(row) {
      if (this.removing) {
        this.$message.warning('正在删除中，请稍候，勿重复操作');
        return;
      }
      this.$modal.confirm('确定删除该文件夹及其所有内容？此操作不可恢复！').then(() => {
        this.removing = true;
        return delFolder(row.fileId);
      }).then(() => {
        this.getList();
        this.$message.success('删除成功');
      }).finally(() => {
        this.removing = false;
      });
    },
    handleInvalid(row) {
      if (row.hasPendingAudit === '1') {
        this.$message.warning('该文件已有待审核的作废申请，请等待审核完成');
        return;
      }
      this.auditType = 'file';
      this.auditForm = {
        fileId: row.fileId,
        versionId: '',
        fileName: row.fileName,
        projectName: row.projectName || '-',
        versionNumber: '所有版本',
        auditUserId: '',
        auditUserName: '',
        auditUserNickName: '',
        applyReason: ''
      };
      this.loadAuditUsers();
      this.auditDialogVisible = true;
    },
    handleRestore(row) {
      this.$modal.confirm('确定取消作废？').then(() => {
        restoreFile(row.fileId).then(() => {
          this.$message.success('取消作废成功');
          this.getList();
        });
      });
    },
    handleMovePath(item) {
      const isFolder = item.isFolder === '1'
      this.moveForm = {
        fileId: item.fileId,
        fileName: item.fileName,
        currentPath: item.currentPath,
        // 文件：目标就是所在目录；文件夹：目标是父目录，根级文件夹没有父目录可推，留空让用户选
        targetPath: isFolder ? this.parentPathOf(item) : item.currentPath,
        isFolder
      }
      // 文件夹改路径时，候选里要排掉自身及子孙，否则能选到非法目标
      this.moveExcludePath = isFolder ? item.currentPath : null
      this.moveDialogVisible = true
      this.loadDirOptions()
    },
    /** 由文件夹完整路径推出父目录路径；根级文件夹返回空串 */
    parentPathOf(item) {
      if (!item.parentId || item.parentId === 'root') {
        return ''
      }
      const raw = item.currentPath || ''
      const trimmed = raw.endsWith('/') ? raw.slice(0, -1) : raw
      const idx = trimmed.lastIndexOf('/')
      return idx > 0 ? trimmed.slice(0, idx + 1) : ''
    },
    /**
     * 拉一次全部目录作为「目标路径」的候选源。
     * <p>
     * 目录量不大（量级在千以内），一次拿全后在本地做模糊匹配，
     * 比每敲一个字打一次接口快，也不用处理请求先发后至的竞态。
     * 只成功加载一次；失败不缓存，下次开弹窗重试。
     */
    loadDirOptions() {
      if (this.dirOptions.length || this.dirOptionsLoading) {
        return
      }
      this.dirOptionsLoading = true
      listDirTree().then(res => {
        const rows = res.data || []
        this.dirOptions = rows
          // current_path 已经是该文件夹自身的完整路径（含自身名，如 /CUAD/Part_I/），
          // 不能再拼 fileName，否则会变成 /CUAD/Part_I/Part_I/。
          .filter(r => r && r.currentPath)
          .map(r => {
            const p = String(r.currentPath).trim()
            if (!p) {
              return null
            }
            // 统一补 / 结尾，与后端规范化口径一致
            return { value: p.endsWith('/') ? p : p + '/' }
          })
          .filter(v => v && v.value !== '/')
          // 去重：同一路径可能有多条文件夹记录（历史数据）
          .filter((v, i, arr) => arr.findIndex(x => x.value === v.value) === i)
          .sort((a, b) => a.value.localeCompare(b.value, 'zh-Hans-CN'))
      }).catch(() => {
        this.dirOptions = []
      }).finally(() => {
        this.dirOptionsLoading = false
      })
    },
    /**
     * 目标路径的模糊匹配。
     * <p>
     * 输入按 / 分段，每段都要命中路径（不区分大小写），所以
     * 「联通/5G」能匹配到 /中国联通/5G产品/。
     * 不含 / 时就是整串子串匹配。
     * <p>
     * 排序分三层：
     *   ① 整段完全相等（3 分）> 段前缀命中（2 分）> 仅子串命中（1 分）——
     *      否则输 Part_I 会把 Part_II 混到前面；
     *   ② 总分高的在前；
     *   ③ 同分按路径长度升序 —— 越短越接近用户意图。
     */
    queryTargetPath(qs, cb) {
      // 文件夹改路径：候选里排掉自身及子孙（按路径段边界匹配，不会误伤 /金融/通讯部/）
      const exclude = this.moveExcludePath
      const all = exclude
        ? this.dirOptions.filter(d => !d.value.startsWith(exclude))
        : this.dirOptions
      if (!all.length) {
        cb([])
        return
      }
      const kw = (qs || '').trim()
      const segs = kw.split('/').map(s => s.trim().toLowerCase()).filter(Boolean)
      if (!segs.length) {
        cb(all.slice(0, PATH_SUGGEST_EMPTY))
        return
      }
      const scored = []
      for (const d of all) {
        const p = d.value.toLowerCase()
        if (!segs.every(seg => p.indexOf(seg) >= 0)) {
          continue
        }
        const parts = p.split('/')
        let score = 0
        for (const seg of segs) {
          if (parts.some(s => s === seg)) {
            score += 3
          } else if (parts.some(s => s.startsWith(seg))) {
            score += 2
          } else {
            score += 1
          }
        }
        scored.push({ d, score })
      }
      scored.sort((a, b) => b.score - a.score
        || a.d.value.length - b.d.value.length
        || a.d.value.localeCompare(b.d.value, 'zh-Hans-CN'))
      cb(scored.slice(0, PATH_SUGGEST_MAX).map(x => x.d))
    },
    /** 选中候选：统一补齐尾部斜杠 */
    onTargetPathPick(item) {
      if (item && item.value) {
        this.$set(this.moveForm, 'targetPath', item.value)
      }
    },
    submitMove() {
      const targetPath = (this.moveForm.targetPath || '').trim();
      if (!targetPath) {
        this.$message.error('请输入目标路径');
        return;
      }
      this.moveLoading = true;
      moveFile(this.moveForm.fileId, targetPath).then(res => {
        if (res.code === 200) {
          this.$message.success(res.msg || '修改路径成功');
          this.moveDialogVisible = false;
          this.getList();
        } else {
          this.$message.error(res.msg || '修改路径失败');
        }
      }).catch(() => {
        this.$message.error('修改路径失败');
      }).finally(() => {
        this.moveLoading = false;
      });
    },

    // 替换归档件已改为独立页面（/aux/replacereq），本页只负责跳转
    openReplacePage() {
      this.$router.push('/aux/replacereq');
    },
    // ===== 批量选择模式（批量下载/批量删除）=====
    enterBatchMode(action) {
      this.batchMode = true;
      this.batchAction = action;
      this.selectedIds = [];
    },
    exitBatchMode() {
      this.batchMode = false;
      this.batchAction = null;
      this.selectedIds = [];
    },
    toggleSelect(item) {
      const idx = this.selectedIds.indexOf(item.fileId);
      if (idx >= 0) {
        this.selectedIds.splice(idx, 1);
      } else {
        this.selectedIds.push(item.fileId);
      }
    },
    // 全选/取消全选当前目录下的所有文件与文件夹
    toggleSelectAll(val) {
      if (val) {
        this.selectedIds = this.fileList.map(item => item.fileId);
      } else {
        this.selectedIds = [];
      }
    },
    // 文件卡片/列表“更多”下拉
    handleFileMore(cmd, item) {
      if (cmd === 'timeline') {
        this.handleOpenTimeline(item);
      } else if (cmd === 'version') {
        this.handleVersion(item);
      } else if (cmd === 'move') {
        this.handleMovePath(item);
      } else if (cmd === 'tag') {
        this.handleSetTags(item);
      } else if (cmd === 'invalid') {
        this.handleInvalid(item);
      } else if (cmd === 'restore') {
        this.handleRestore(item);
      } else if (cmd === 'remove') {
        this.handleDelete(item);
      } else if (cmd === 'removeFolder') {
        this.handleDeleteFolder(item);
      }
    },
    confirmBatch() {
      if (!this.selectedIds.length) {
        this.$message.warning('请先选择要操作的文件');
        return;
      }
      if (this.batchAction === 'download') {
        this.batchDownload();
      } else if (this.batchAction === 'remove') {
        this.batchRemove();
      }
    },
    batchDownload() {
      if (!this.selectedIds.length) {
        this.$message.warning('请先选择要下载的文件');
        return;
      }
      const ids = this.selectedIds.slice();
      downloadBatchFiles(ids).then(res => {
        if (res instanceof Blob) {
          if (res.type === 'application/json') {
            const reader = new FileReader();
            reader.onload = (e) => {
              try {
                const json = JSON.parse(e.target.result);
                this.$message.error(json.msg || '批量下载失败');
              } catch (err) {
                this.$message.error('批量下载失败');
              }
            };
            reader.readAsText(res);
            return;
          }
          this.downloadBlob(res, '文件打包下载.zip');
        } else {
          this.$message.error('批量下载失败');
        }
      }).catch(() => {
        this.$message.error('批量下载失败');
      }).finally(() => {
        this.exitBatchMode();
      });
    },
    batchRemove() {
      if (this.removing) {
        this.$message.warning('正在删除中，请稍候，勿重复操作');
        return;
      }
      if (!this.selectedIds.length) {
        this.$message.warning('请先选择要删除的文件');
        return;
      }
      const ids = this.selectedIds.slice();
      this.$confirm(
        '确定删除选中的 ' + this.selectedIds.length + ' 个文件/文件夹（含所有版本与子内容）？此操作不可恢复！',
        '危险操作',
        { confirmButtonText: '确定删除', cancelButtonText: '取消', type: 'warning' }
      ).then(() => {
        this.removing = true;
        return batchRemoveFile(ids).then(() => {
          this.$message.success('批量删除成功');
        }).catch(() => {
          // 请求失败（如网络中断）：仍刷新列表，避免“后端已删、前端还显示”的幽灵数据
          this.$message.error('批量删除请求异常，已刷新列表，请核对结果');
        }).finally(() => {
          this.removing = false;
          this.getList();
          this.exitBatchMode();
        });
      }).catch(() => { });
    },
    handleSetTags(item) {
      this.tagForm = { fileId: item.fileId, versionId: null, tags: (item.tags || []).slice() };
      this.tagDialogVisible = true;
    },
    // 版本卡片：设置该版本自己的标签
    handleSetVersionTags(v) {
      this.tagForm = { fileId: v.fileId, versionId: v.versionId, tags: (v.tags || []).slice() };
      this.tagDialogVisible = true;
    },
    submitSetTags() {
      this.tagLoading = true;
      const req = this.tagForm.versionId
        ? setVersionTags(this.tagForm.versionId, this.tagForm.tags || [])
        : setFileTags(this.tagForm.fileId, this.tagForm.tags || []);
      req.then(res => {
        if (res.code === 200) {
          this.$message.success('设置标签成功');
          this.tagDialogVisible = false;
          if (this.tagForm.versionId) {
            this.getVersionList(this.currentFile.fileId);
          }
          this.getList();
        } else {
          this.$message.error(res.msg || '设置标签失败');
        }
      }).catch(() => {
        this.$message.error('设置标签失败');
      }).finally(() => {
        this.tagLoading = false;
      });
    },
    handleDeleteVersion(row) {
      this.$modal.confirm('确定删除版本？').then(() => delFileVersion(row.versionId)).then(() => {
        this.$message.success('删除成功');
        const fileId = this.currentFile.fileId;
        this.getList();
        getFileVersionList(fileId).then(res => {
          this.versionList = res.data || [];
          if (this.versionList.length === 0) {
            // 所有版本已删除：后端会一并删除文件条目，关闭版本弹窗并提示
            this.versionVisible = false;
            this.$message.info('该文件已无任何版本，文件条目已一并删除');
          }
        });
      })
    },
    handleInvalidVersion(row) {
      this.auditType = 'version';
      // console.log(this.currentFile)
      this.auditForm = {
        fileId: row.fileId,
        versionId: row.versionId,
        fileName: this.currentFile.fileName,
        projectName: this.currentFile.projectName || '-',
        versionNumber: row.versionNumber || '-',
        auditUserId: '',
        auditUserName: '',
        auditUserNickName: '',
        applyReason: ''
      };
      this.loadAuditUsers();
      this.auditDialogVisible = true;
    },
    handleRestoreVersion(row) {
      this.$modal.confirm('确定取消作废该版本？').then(() => {
        restoreFileVersion(row.versionId).then(() => {
          this.$message.success('取消作废成功');
          this.versionDialogDirty = true; // 当前版本可下载状态可能变化
          this.getVersionList(this.currentFile.fileId);
        });
      });
    },
    enterDirectory(row) {
      if (row.isFolder === '1') {
        // 进入子目录前，把当前目录的完整信息压入栈，便于返回上级时恢复自动填充
        if (this.currentDirId) {
          this.dirStack.push({
            fileId: this.currentDirId,
            tags: (this.currentFolderInfo.tags || []).slice(),
            projectName: this.currentFolderInfo.projectName
          });
        }
        this.currentDirId = row.fileId;
        this.currentFolderInfo = {
          tags: row.tags || [],
          projectName: row.projectName
        };
        this.currentPath = this.currentPath === '/' ? `/${row.fileName}` : `${this.currentPath}/${row.fileName}`;
        this.updateBreadcrumb();
        this.getList()
      }
    },
    goToDirectory(p) {
      this.currentPath = p;
      if (p === '/') {
        this.currentDirId = null;
        this.currentFolderInfo = {};
        this.dirStack = [];
      } else {
        const pathParts = p.split('/').filter(Boolean);
        const level = pathParts.length;
        // 优先从目录栈恢复目标目录的信息（上级目录不在当前列表中，需依赖栈）
        const stackItem = this.dirStack[level - 1];
        if (stackItem) {
          this.currentDirId = stackItem.fileId;
          this.currentFolderInfo = {
            tags: stackItem.tags || [],
            projectName: stackItem.projectName
          };
          this.dirStack = this.dirStack.slice(0, level - 1);
        } else {
          // 兜底：从当前列表查找（同层目录点击等场景）
          const lastFolderName = pathParts[pathParts.length - 1];
          const folderItem = this.fileList.find(item => item.isFolder === '1' && item.fileName === lastFolderName);
          if (folderItem) {
            this.currentDirId = folderItem.fileId;
            this.currentFolderInfo = {
              tags: folderItem.tags || [],
              projectName: folderItem.projectName
            };
          }
        }
      }
      this.updateBreadcrumb();
      this.getList()
    },
    goToRoot() {
      this.currentPath = '/';
      this.currentDirId = null;
      this.currentFolderInfo = {};
      this.dirStack = [];
      this.breadcrumb = [];
      this.getList()
    },
    goBack() {
      if (this.currentPath === '/') return;
      const pathParts = this.currentPath.split('/').filter(Boolean);
      pathParts.pop();
      this.currentPath = pathParts.length === 0 ? '/' : '/' + pathParts.join('/');
      // 弹出目录栈，恢复上级目录的自动填充信息
      if (this.dirStack.length > 0) {
        const prev = this.dirStack.pop();
        this.currentDirId = prev.fileId;
        this.currentFolderInfo = { tags: prev.tags || [], projectName: prev.projectName };
      } else {
        this.currentDirId = null;
        this.currentFolderInfo = {};
      }
      this.updateBreadcrumb();
      this.getList();
    },
    updateBreadcrumb() {
      if (this.currentPath === '/') {
        this.breadcrumb = [];
        return
      }
      const arr = this.currentPath.split('/').filter(Boolean);
      let p = '';
      this.breadcrumb = arr.map(v => {
        p += `/${v}`;
        return { name: v, path: p }
      })
    },
    loadAuditUsers() {
      getAuditUsers().then(res => {
        this.auditUsers = res.data.map(u => ({ userId: u.userId, userName: u.userName, nickName: u.nickName }));
      });
    },
    handleAuditUserChange(userId) {
      const user = this.auditUsers.find(u => u.userId === userId);
      console.log(user)
      if (user) {
        this.auditForm.auditUserId = user.userId;
        this.auditForm.auditUserName = user.userName;
        this.auditForm.auditUserNickName = user.nickName;
      }
    },
    submitAudit() {
      if (!this.auditForm.auditUserId) {
        this.$message.error('请选择审核人员');
        return;
      }
      addAudit(this.auditForm).then(res => {
        if (res.code === 200) {
          this.$message.success('审核申请已提交，请等待审核');
          this.auditDialogVisible = false;
          if (this.auditType === 'version') {
            this.versionDialogDirty = true; // 作废申请状态会展示在主列表上
            this.getVersionList(this.currentFile.fileId);
          } else {
            this.getList();
          }
        } else {
          this.$message.error(res.msg);
        }
      });
    },
    cancelAudit() {
      this.auditDialogVisible = false;
    }
  }
}
</script>

<style scoped>
.file-management {
  padding: 20px;
  background: var(--bg);
  min-height: calc(100vh - 40px);
}

/* 视图切换 */
/* 视图切换（.view-toggle / .toggle-btn 在全局） */

/* =========================================
   7. 对话框美化
   ========================================= */
.modern-dialog>>>.el-dialog {
  border-radius: var(--radius) !important;
  overflow: hidden;
}

.modern-dialog>>>.el-dialog__header {
  background: linear-gradient(135deg, var(--primary), var(--primary-light));
  padding: 16px 24px;
}

.modern-dialog>>>.el-dialog__title {
  color: #fff;
  font-weight: 600;
}

.modern-dialog>>>.el-dialog__headerbtn .el-dialog__close {
  color: rgba(255, 255, 255, 0.8);
}

.modern-dialog>>>.el-dialog__headerbtn .el-dialog__close:hover {
  color: #fff;
}

.modern-dialog>>>.el-dialog__body {
  padding: 24px;
}

.modern-dialog>>>.el-dialog__footer {
  padding: 16px 24px;
  border-top: 1px solid var(--border);
}


/* =========================================
   9. 标签美化
   ========================================= */
.el-tag {
  border-radius: 4px !important;
  border: none !important;
  font-weight: 500;
}

.el-tag--success {
  background: rgba(54, 179, 126, 0.1) !important;
  color: var(--success) !important;
}

.el-tag--danger {
  background: rgba(255, 86, 48, 0.1) !important;
  color: var(--danger) !important;
}

.el-tag--warning {
  background: rgba(255, 171, 0, 0.1) !important;
  color: var(--warning) !important;
}

.el-tag--primary {
  background: var(--primary-bg) !important;
  color: var(--primary) !important;
}

.el-tag--info {
  background: rgba(255, 171, 0, 0.1) !important;
  color: var(--warning) !important;
}

/* =========================================
   10. 分页美化
   ========================================= */
.pagination-container {
  margin-top: 16px;
  padding: 16px;
  background: var(--card-bg);
  border-radius: var(--radius);
  box-shadow: var(--shadow-sm);
}


/* 上传目录树重命名 */
.dir-tree {
  max-height: 180px;
  overflow: auto;
  width: 100%;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  padding: 6px;
}

.dir-tree-node {
  display: flex;
  align-items: center;
}

.dir-tree-input {
  width: 170px;
}

/* =========================================
   批量选择模式（批量下载/批量删除）
   ========================================= */
.batch-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 16px;
  margin-bottom: 12px;
  background: var(--primary-bg, #ecf5ff);
  border: 1px solid var(--primary-light, #b3d8ff);
  border-radius: var(--radius);
}

.batch-toolbar-text {
  flex: 1;
  font-size: 14px;
  font-weight: 600;
  color: var(--primary);
}

/*
    需求时间线弹窗（项目下载页）。
    与审核中心同名类视觉一致；本页独立 scoped 作用域。
  */
  .timeline-wrap {
    max-height: 420px;
    overflow-y: auto;
  }

  .timeline-empty {
    padding: 24px 0;
    color: #8993A4;
    font-size: 13px;
    text-align: center;
  }

  .timeline-title {
    color: #172B4D;
    font-weight: 500;
  }

  /* 备注可能很长，允许断行 */
  .timeline-detail {
    margin-top: 4px;
    color: #606266;
    word-break: break-all;
  }

  .timeline-operator {
    margin-top: 4px;
    color: #8993A4;
    font-size: 12px;
  }
</style>

<!--
  目标路径候选下拉：el-autocomplete 的下拉挂在 body 下，
  scoped 样式够不着，所以单独用非 scoped 块。
  长路径单行省略，完整值在输入框里即可看到。
-->
<style>
.path-autocomplete-popper .el-autocomplete-suggestion__list li {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
</style>
