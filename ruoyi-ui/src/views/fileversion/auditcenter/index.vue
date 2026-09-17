<template>
  <div class="app-container audit-center">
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
      分池 Tab：前三个与首页快捷入口一一对应（待审核 / 待归档 / 待派发），
      后两个是审核的往来记录（我审核过的 / 我派发的）。
    -->
    <el-tabs v-model="activeTab" @tab-click="handleTabChange">
      <el-tab-pane label="待审核" name="pending" />
      <el-tab-pane label="待归档" name="toArchive" />
      <el-tab-pane label="待派发" name="toAssign" />
      <el-tab-pane label="我审核的" name="checked" />
      <el-tab-pane label="我派发的" name="assigned" />
    </el-tabs>

    <el-table v-loading="loading" :data="list" size="small" border>
      <el-table-column label="需求编号" prop="reqCode" width="150" align="center">
        <template slot-scope="scope">
          <span v-if="scope.row.reqCode">{{ scope.row.reqCode }}</span>
          <span v-else>--</span>
        </template>
      </el-table-column>
      <el-table-column label="需求名称" prop="fileName" min-width="170" show-overflow-tooltip class-name="req-name-col">
        <template slot-scope="scope">
          <span class="req-name">{{ scope.row.currentVersionOriginalName || scope.row.fileName }}</span>
        </template>
      </el-table-column>
      <el-table-column label="项目名称" prop="projectName" min-width="110" show-overflow-tooltip>
        <template slot-scope="scope">{{ scope.row.projectName || '--' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100" align="center">
        <template slot-scope="scope">
          <dict-tag :options="dict.type.req_status" :value="scope.row.latestVersionAuditStatus" />
        </template>
      </el-table-column>
      <el-table-column label="上传人" width="130" show-overflow-tooltip>
        <template slot-scope="scope">
          <span>{{ scope.row.createByNickName || scope.row.createBy || '--' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="更新时间" prop="updateTime" width="160" align="center">
        <template slot-scope="scope">
          <span>{{ parseTime(scope.row.updateTime || scope.row.createTime, '{y}-{m}-{d} {h}:{i}') }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="240" align="center" fixed="right">
        <template slot-scope="scope">
          <!--
            ⚠ 每个按钮都要 key（2026-09-17 修）。
            这里是连续的 v-if 兄弟元素、又都是 el-button，不写 key 的话
            Vue 会把它们当同一个元素复用 —— 上一行状态是 10 时「归档」不渲染，
            切到待归档后该位置要换成「归档」，Vue 就把原来那个元素改个文字沿用。
            单看功能还能用，但一旦元素被自定义指令动过 DOM（旧的 v-hasPermi
            会 removeChild），复用就会错位；即使指令已修，显式 key 也更稳当。
          -->
          <!-- 已驳回的附件已被物理删除，不提供下载入口 -->
          <el-button v-if="scope.row.latestVersionAuditStatus !== '20'" key="btn-download" size="mini" type="text"
            icon="el-icon-download"
            @click="handleDownload(scope.row)" v-hasPermi="['system:file:download']">下载</el-button>
          <!-- 过渡期：状态以**最新版本**为准；待审的新版本即最新版本，不再需要 hasPendingVersion -->
          <el-button
            v-if="scope.row.latestVersionAuditStatus === '10'"
            key="btn-check"
            size="mini" type="text" icon="el-icon-s-check"
            @click="handleOpenCheck(scope.row)" v-hasPermi="['system:file:check:audit']">审核</el-button>
          <!-- 仅「审核通过」可归档（30 → 40），归档后生成需求编号并对外可见 -->
          <el-button v-if="scope.row.latestVersionAuditStatus === '30'" key="btn-archive" size="mini" type="text"
            icon="el-icon-folder-checked"
            @click="handleArchive(scope.row)" v-hasPermi="['system:file:archive']">归档</el-button>
          <!-- 仅「已归档」可派发到组（40 → 50） -->
          <el-button v-if="scope.row.latestVersionAuditStatus === '40'" key="btn-assign" size="mini" type="text"
            icon="el-icon-s-promotion"
            @click="handleOpenAssign(scope.row)" v-hasPermi="['system:file:assign:group']">派发</el-button>
          <!-- 时间线：审核记录 + 操作日志 -->
          <el-button key="btn-timeline" size="mini" type="text" icon="el-icon-time"
            @click="handleOpenTimeline(scope.row)">时间线</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-show="total > 0" :total="total" :page.sync="queryParams.pageNum"
      :limit.sync="queryParams.pageSize" @pagination="getList" />

    <!-- 审核弹窗 -->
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
            <el-input slot="reference" v-model="archiveForm.targetPath" readonly
              placeholder="点击选择存放目录（不可选根目录）">
              <i slot="suffix" class="el-input__icon el-icon-folder-opened" />
            </el-input>
          </el-popover>
          <div class="tip-text">必须选定具体目录；不支持根目录「/」。选定后可在其下选择要并入的需求。</div>
        </el-form-item>

        <!-- 并入需求：只列目标路径下的已归档需求 -->
        <el-form-item label="并入需求">
          <el-select v-model="archiveForm.mergeIntoFileId" filterable clearable :disabled="!canMergeTarget"
            :loading="mergeLoading" :placeholder="canMergeTarget ? '可选。留空则作为新需求归档' : '请先选择目标路径'"
            style="width:100%">
            <el-option v-for="r in mergeTargets" :key="r.fileId"
              :label="(r.reqCode || '未归档') + ' · ' + (r.currentVersionOriginalName || r.fileName)"
              :value="r.fileId" />
          </el-select>
          <div class="tip-text">
            只列出目标路径下已归档的需求。选中后文件并入其作为新版本，不生成新编号；路径与归属沿用目标需求。
          </div>
        </el-form-item>

        <!-- 作为新需求归档时的必填项：提交人上传时只填了文件名，这里由审核补 -->
        <template v-if="!archiveForm.mergeIntoFileId">
          <el-form-item label="项目名称" required>
            <el-input v-model="archiveForm.projectName" placeholder="请输入项目名称" maxlength="200" />
          </el-form-item>
          <el-form-item label="业务类型" required>
            <el-select v-model="archiveForm.tags" multiple collapse-tags clearable placeholder="请选择业务类型"
              style="width:100%">
              <el-option v-for="d in (dict.type.sys_business_type || [])" :key="d.value" :label="d.label"
                :value="d.value" />
            </el-select>
          </el-form-item>
        </template>

        <el-form-item label="归档说明">
          <el-input v-model="archiveForm.remark" type="textarea" :rows="3" maxlength="500" show-word-limit
            placeholder="可选。会记入需求时间线" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="archiveSubmitting" @click="submitArchive">确定归档</el-button>
        <el-button @click="archiveVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- 派发到组弹窗 -->
    <el-dialog title="派发到组" :visible.sync="assignVisible" width="460px" append-to-body
      :close-on-click-modal="false">
      <el-form label-width="90px">
        <el-form-item label="需求名称">
          <span class="check-file-name">{{ assignForm.fileName }}</span>
        </el-form-item>
        <el-form-item label="开发线路">
          <!-- V1.4：可一次多选。工业化线已拆为「开发」与「测试」两条支线 -->
          <el-checkbox-group v-model="assignForm.lineTypes">
            <el-checkbox label="system">系统线</el-checkbox>
            <el-checkbox label="data">数据组</el-checkbox>
            <el-checkbox label="industrial_dev">工业化线·开发</el-checkbox>
            <el-checkbox label="industrial_test">工业化线·测试</el-checkbox>
          </el-checkbox-group>
          <div class="tip-text">可多选；同一条线不可重复派发，但可补开另一条。</div>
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

    <!-- 时间线弹窗 -->
    <el-dialog title="需求时间线" :visible.sync="timelineVisible" width="720px" append-to-body>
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
import { listAuditCenter, checkReq, assignReqGroup, getReqTimeline, archiveReq } from '@/api/fileversion/reqcenter'
import { operTypeLabel } from '@/utils/fileversion/operType'
import { downloadFile, listDirTree, listFile } from '@/api/fileversion/file'

export default {
  name: 'AuditCenter',
  dicts: ['req_status', 'sys_business_type'],
  data() {
    return {
      loading: true,
      showSearch: true,
      total: 0,
      list: [],
      // 当前分池：pending 待我审核 / checked 我审核的 / assigned 我派发的
      activeTab: 'pending',
      queryParams: {
        pageNum: 1,
        pageSize: 10,
        auditTab: 'pending',
        fileName: null,
        projectName: null
      },
      // 审核弹窗
      checkVisible: false,
      checkLoading: false,
      checkForm: { fileId: null, fileName: '', currentPath: '', checkResult: '1', remark: '' },
      checkRules: {
        checkResult: [{ required: true, message: '请选择审核结果', trigger: 'change' }],
        remark: [{ required: true, message: '审核意见不能为空', trigger: 'blur' }]
      },
      // 派发弹窗
      assignVisible: false,
      assignSubmitting: false,
      assignForm: { fileId: null, fileName: '', lineTypes: [], remark: '' },
      // 归档弹窗
      archiveVisible: false,
      archiveSubmitting: false,
      // 目标路径（targetPath 为展示用路径，targetDirId 为对应目录ID）
      // projectName / tags 在「作为新需求归档」时必填；
      // 选了 mergeIntoFileId（并入已有需求）时它们被隐藏且忽略。
      archiveForm: {
        fileId: null,
        fileName: '',
        currentPath: '',
        targetPath: '',
        targetDirId: null,
        projectName: '',
        tags: [],
        mergeIntoFileId: null,
        remark: ''
      },
      // 目标路径的树形下拉
      dirPopoverVisible: false,
      dirTreeData: [],
      dirFilter: '',
      // 并入目标：只列目标路径下的已归档需求
      mergeTargets: [],
      mergeLoading: false,
      // 时间线弹窗
      timelineVisible: false,
      timelineLoading: false,
      timelineItems: []
    }
  },
  created() {
    // 支持从首页快捷入口带 tab 参数直达对应分池（如 tab=toArchive）
    const q = this.$route.query || {}
    const valid = ['pending', 'toArchive', 'toAssign', 'checked', 'assigned']
    if (q.tab && valid.indexOf(q.tab) !== -1) {
      this.activeTab = q.tab
      this.queryParams.auditTab = q.tab
    }
    this.getList()
  },
  computed: {
    /**
     * 能否填「并入需求」：目标路径已选定且不是根目录。
     * 根目录下不归属任何项目，把需求并入根目录下的某张表没有语义。
     */
    canMergeTarget() {
      const p = (this.archiveForm.targetPath || '').trim()
      return !!p && p !== '/'
    }
  },
  watch: {
    /** 目录搜索框 → 过滤树（el-tree 会保留命中节点的父链） */
    dirFilter(val) {
      this.$nextTick(() => {
        if (this.$refs.dirTree) this.$refs.dirTree.filter(val)
      })
    }
  },
  methods: {
    /** 查询列表 */
    getList() {
      this.loading = true
      listAuditCenter(this.queryParams).then(res => {
        this.list = res.rows || []
        this.total = res.total || 0
      }).catch(() => {
        this.list = []
        this.total = 0
      }).finally(() => {
        this.loading = false
      })
    },
    /** 切换分池 */
    handleTabChange() {
      this.queryParams.auditTab = this.activeTab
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
    /** 下载当前版本 */
    handleDownload(row) {
      downloadFile(row.fileId).catch(() => {
        this.$message.error('下载失败')
      })
    },
    /** 打开审核弹窗 */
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
    /** 提交审核 */
    submitCheck() {
      this.$refs.checkForm.validate(valid => {
        if (!valid) return
        this.checkLoading = true
        checkReq({
          fileId: this.checkForm.fileId,
          checkResult: this.checkForm.checkResult,
          remark: this.checkForm.remark
        }).then(() => {
          this.$modal.msgSuccess('审核完成')
          this.checkVisible = false
          this.getList()
        }).catch(() => {}).finally(() => {
          this.checkLoading = false
        })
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
        // 预填已有值：审核不必重复输入，改不改自己决定
        projectName: row.projectName || '',
        tags: (row.tags || []).slice(),
        mergeIntoFileId: null,
        remark: ''
      }
      this.mergeTargets = []
      this.dirFilter = ''
      this.archiveVisible = true
      this.loadDirTree()
    },
    /**
     * 加载全部目录并组装成树。
     * <p>
     * 每次都重拉而不是缓存：归档前往往刚建完目录，用旧快照会让新目录选不到。
     * 目录数量不大，这次开销可以接受。
     */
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
     * 无子节点的节点**不设 children**（而不是设为空数组）—— el-tree 对空数组
     * 也会画展开箭头，而这棵树上“有箭头”应当严格等价于“真的有子文件夹”。
     */
    buildDirTree(list) {
      const byId = {}
      list.forEach(d => {
        byId[d.fileId] = {
          id: d.fileId,
          label: d.fileName,
          path: d.currentPath || '/',
          parentId: d.parentId,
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
    /** 目录树模糊过滤：自身名字命中，或其子孙命中（el-tree 会保留命中节点的父链） */
    filterDirNode(value, data) {
      if (!value) return true
      return (data.label || '').toLowerCase().indexOf(value.toLowerCase()) >= 0
    },
    /**
     * 选中目录。
     * <p>
     * 只覆盖路径、不关闭下拉 —— 用户可能选错了要马上重选，
     * 每次都要重新点开面板太碎。点面板外才收起。
     */
    onDirPick(node) {
      if (!node || !node.id) return
      this.archiveForm.targetPath = node.path
      this.archiveForm.targetDirId = node.id
      // 路径变了，原先选中的并入目标很可能不在新目录下 —— 清掉，避免带着失效选择提交
      this.archiveForm.mergeIntoFileId = null
      this.loadMergeTargets()
      // 展开该节点，展示其所有子文件夹（有子节点才有箭头，没子节点则展开为空）
      const tree = this.$refs.dirTree
      const stored = tree && tree.store && tree.store.nodesMap ? tree.store.nodesMap[node.id] : null
      if (stored && stored.childNodes && stored.childNodes.length) {
        stored.expanded = true
      }
    },
    /** 列出目标路径下的已归档需求（并入候选） */
    loadMergeTargets() {
      const dirId = this.archiveForm.targetDirId
      if (!dirId) {
        this.mergeTargets = []
        return
      }
      this.mergeLoading = true
      listFile({ parentId: dirId, pageNum: 1, pageSize: 200 }).then(res => {
        // /list 已强制只公示 >= 40；这里再留一道“必须有编号”的兜底 ——
        // 没有编号就没有可共享的版本线，不能作为并入目标
        this.mergeTargets = (res.rows || []).filter(r => r.isFolder !== '1' && r.reqCode)
      }).catch(() => {
        this.mergeTargets = []
      }).finally(() => {
        this.mergeLoading = false
      })
    },
    /**
     * 提交归档（30 审核通过 → 40 已归档）。
     * 二次确认后才动数据 —— 归档会生成唯一编号（或并入既有编号），是不可逆的节点。
     */
    submitArchive() {
      const merging = !!this.archiveForm.mergeIntoFileId
      const target = (this.archiveForm.targetPath || '').trim()
      const projectName = (this.archiveForm.projectName || '').trim()
      const tags = this.archiveForm.tags || []

      // 前端先拦一道，避免白跑一趟后端；真正的把关在后端（归档接口会再校验一次）
      if (!merging) {
        if (!projectName) {
          this.$message.warning('请填写项目名称')
          return
        }
        if (!tags.length) {
          this.$message.warning('请至少选择一个业务类型')
          return
        }
        if (!target) {
          this.$message.warning('请指定存放路径')
          return
        }
      }

      const tip = merging
        ? '确认归档？该文件将作为所选需求的新版本并入，不生成新编号。'
        : '确认归档？归档后将生成需求编号，并把文件移动到「' + target + '」。'

      this.$modal.confirm(tip).then(() => {
        this.archiveSubmitting = true
        return archiveReq({
          fileId: this.archiveForm.fileId,
          remark: this.archiveForm.remark,
          projectName: projectName,
          tags: tags,
          targetPath: target || null,
          mergeIntoFileId: this.archiveForm.mergeIntoFileId || null
        })
      }).then(res => {
        this.$modal.msgSuccess((res && res.msg) || '归档成功')
        this.archiveVisible = false
        this.getList()
      }).catch(() => {}).finally(() => {
        this.archiveSubmitting = false
      })
    },
    /** 打开派发弹窗 */
    handleOpenAssign(row) {
      this.assignForm = {
        fileId: row.fileId,
        fileName: row.currentVersionOriginalName || row.fileName,
        lineTypes: [],
        remark: ''
      }
      this.assignVisible = true
    },
    /** 提交派发（可多选） */
    submitAssign() {
      if (!this.assignForm.lineTypes || !this.assignForm.lineTypes.length) {
        this.$message.warning('请至少选择一条开发线路')
        return
      }
      this.assignSubmitting = true
      assignReqGroup(this.assignForm.fileId, this.assignForm.lineTypes, this.assignForm.remark)
        .then(() => {
          this.$modal.msgSuccess('派发成功')
          this.assignVisible = false
          this.getList()
        }).catch(() => {}).finally(() => {
          this.assignSubmitting = false
        })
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
     * 合并两个来源为时间线。
     * checks 是结构化审核记录（含意见），logs 是通用操作流水；
     * 按时间倒序展示（最新的在最上面，与 el-timeline 的阅读习惯一致）。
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
.audit-center>>>.el-table .req-name-col .cell {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.audit-center .req-name {
  color: #172B4D;
  font-weight: 500;
}

.audit-center .check-file-name {
  color: #172B4D;
  font-weight: 500;
}

/* 文件路径：可能很长，允许断行，否则会撑破弹窗 */
.audit-center .check-file-path {
  color: #606266;
  word-break: break-all;
}

.audit-center .tip-text {
  margin-top: 6px;
  color: #8993A4;
  font-size: 12px;
  line-height: 1.5;
}

.audit-center .timeline-wrap {
  min-height: 120px;
  max-height: 480px;
  overflow-y: auto;
}

.audit-center .timeline-empty {
  color: #8993A4;
  text-align: center;
  padding: 40px 0;
}

.audit-center .timeline-title {
  font-weight: 600;
  color: #172B4D;
}

.audit-center .timeline-detail {
  margin-top: 4px;
  color: #5E6C84;
  font-size: 13px;
  line-height: 1.6;
  word-break: break-word;
}

.audit-center .timeline-operator {
  margin-top: 4px;
  color: #8993A4;
  font-size: 12px;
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
