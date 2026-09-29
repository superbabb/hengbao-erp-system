<template>
  <div class="app-container audit-center">
    <!--
      分池 Tab：前三个与首页快捷入口一一对应（待审核 / 待归档 / 待派发），
      后两个是审核的往来记录（我审核过的 / 我派发的）。
    -->
    <el-tabs v-model="activeTab" @tab-click="handleTabChange">
      <el-tab-pane label="待审核" name="pending" />
      <!-- 待归档页签已移除（S12，2026-09-23）：审核通过即自动归档，不再单独一步 -->
      <el-tab-pane label="待派发" name="toAssign" />
      <!-- 「我审核的」页签已移除（2026-09-23）：审核员无需回看自己审过的；往来记录只保留「已派发」 -->
      <el-tab-pane label="已派发" name="assigned" />
    </el-tabs>

    <!--
      查询区（S5 查询下沉；2026-09-28 从 Tag 上方移到这里）。
      表单绑的是**当前分池自己的**条件对象，切 Tab 不会带上一条查询，
      放 Tab 之下、表格之上后，搜索框在视觉上就归于当前那个 Tag。
    -->
    <el-form :model="curQuery" ref="queryForm" size="small" :inline="true" v-show="showSearch"
      label-width="80px" style="margin-top: 4px">
      <el-form-item label="需求名称" prop="fileName">
        <el-input v-model="curQuery.fileName" placeholder="输入需求名称" clearable style="width: 200px"
          @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item label="项目名称" prop="projectName">
        <el-input v-model="curQuery.projectName" placeholder="输入项目名称" clearable style="width: 200px"
          @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" size="mini" @click="handleQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" size="mini" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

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
      <el-table-column v-if="activeTab !== 'assigned'" label="状态" width="100" align="center">
        <template slot-scope="scope">
          <dict-tag :options="dict.type.req_status" :value="rowStatus(scope.row)" />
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
            每个按钮都要 key（2026-09-17 修）。
            这里是连续的 v-if 兄弟元素、又都是 el-button，不写 key 的话
            Vue 会把它们当同一个元素复用 —— 上一行状态是 10 时「归档」不渲染，
            切到待归档后该位置要换成「归档」，Vue 就把原来那个元素改个文字沿用。
            单看功能还能用，但一旦元素被自定义指令动过 DOM（旧的 v-hasPermi
            会 removeChild），复用就会错位；即使指令已修，显式 key 也更稳当。
          -->
          <!-- 已驳回的附件已被物理删除，不提供下载入口 -->
          <el-button v-if="rowStatus(scope.row) !== '20'" key="btn-download" size="mini" type="text"
            icon="el-icon-download"
            @click="handleDownload(scope.row)" v-hasPermi="['system:file:download']">下载</el-button>
          <!-- 过渡期：审核阶段的状态以**最新版本**为准；进入开发后由文件级接管（见 rowStatus） -->
          <el-button
            v-if="rowStatus(scope.row) === '10'"
            key="btn-check"
            size="mini" type="text" icon="el-icon-s-check"
            @click="handleOpenCheck(scope.row)" v-hasPermi="['system:file:check:audit']">审核</el-button>
          <!-- 仅「审核通过」可归档（30 → 40），归档后生成需求编号并对外可见 -->
          <el-button v-if="rowStatus(scope.row) === '30'" key="btn-archive" size="mini" type="text"
            icon="el-icon-folder-checked"
            @click="handleArchive(scope.row)" v-hasPermi="['system:file:check:audit']">归档</el-button>
          <!-- 仅「已归档」可派发到组（40 → 50）；派发后文件级转为 50，本按钮随之消失（追加派发走「我派发的」详情） -->
          <el-button v-if="rowStatus(scope.row) === '40'" key="btn-assign" size="mini" type="text"
            icon="el-icon-s-promotion"
            @click="handleOpenAssign(scope.row)" v-hasPermi="['system:file:check:audit']">派发</el-button>
          <!-- 时间线：审核记录 + 操作日志 -->
          <el-button key="btn-timeline" size="mini" type="text" icon="el-icon-time"
            @click="handleOpenTimeline(scope.row)">时间线</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-show="total > 0" :total="total" :page.sync="curQuery.pageNum"
      :limit.sync="curQuery.pageSize" @pagination="getList" />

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
                  <!-- S12（2026-09-23）：审核通过与归档已捆绑为一步，
               归档信息必须在审核弹窗里一次填完（需求文档：项目名称、
               业务类型、存放路径由审核在归档时补齐）。驳回时不需要。 -->
          <template v-if="checkForm.checkResult === '1'">
            <el-form-item label="存放路径" required>
              <!-- S12（2026-09-23）：复用本页归档弹窗那套目录树 ——
                   dirTreeData / loadDirTree / buildDirTree / filterDirNode / onDirPick
                   都已经在本文件里，不需要重写。ref 用独立名（dirTreeCheck），
                   否则两个弹窗的 el-tree 会同名冲突。 -->
              <el-popover v-model="dirPopoverVisible" placement="bottom-start" :width="420" trigger="click">
                <div class="dir-tree-panel">
                  <el-input v-model="dirFilter" size="mini" placeholder="搜索目录" clearable
                    prefix-icon="el-icon-search" />
                  <el-tree ref="dirTreeCheck" :data="dirTreeData" node-key="id"
                    :props="{ label: 'label', children: 'children' }" :filter-node-method="filterDirNode"
                    :expand-on-click-node="false" :default-expand-all="false" highlight-current
                    empty-text="暂无目录" @node-click="onDirPick" />
                </div>
                <el-input slot="reference" v-model="checkForm.targetPath"
                  placeholder="可直接输入路径，或点右侧图标从目录树选择">
                  <i slot="suffix" class="el-input__icon el-icon-folder-opened" />
                </el-input>
              </el-popover>
              <div class="tip-text">目录不存在时会自动创建；不支持根目录「/」。</div>
            </el-form-item>

            <!--
              2026-09-24：S12 把「审核通过」与「归档」并成一步时，漏搬了归档弹窗的「并入需求」。
              组件与归档弹窗完全共用（同一套 mergeTargets / mergeOptionLabel），
              只是绑定对象换成 checkForm、可用性判断换成 canMergeTargetCheck。
            -->
            <el-form-item label="并入需求">
              <el-select v-model="checkForm.mergeIntoFileId" filterable clearable
                :disabled="!canMergeTargetCheck" :loading="mergeLoading"
                :placeholder="canMergeTargetCheck ? '可选。留空则作为新需求归档' : '请先选择存放路径'"
                style="width:100%">
                <el-option v-for="r in mergeTargets" :key="r.fileId"
                  :label="mergeOptionLabel(r)" :value="r.fileId" />
              </el-select>
              <div class="tip-text">
                选中后文件并入其作为新版本。留空创建新的需求表。
              </div>
            </el-form-item>

            <!--
              前版本信息（2026-09-24）：自动检索到同系列旧文件时，
              让审核看清楚「接的是哪一份、本次会成为第几版」，不必自己数。
              没检索到就不显示，不影响正常归档。
            -->
            <el-alert v-if="matchInfo && matchInfo.matched" type="info" :closable="false"
              show-icon style="margin-bottom:16px">
              <div slot="title">
                检测到同系列文件：{{ matchInfo.fileName || '--' }}
              </div>
              <div>
                已有最新版本
                <b>{{ matchInfo.currentVersionNumber ? ('V' + matchInfo.currentVersionNumber) : '未知' }}</b>
                <template v-if="matchInfo.nextVersionNumber">
                  ，本次归档将成为 <b>V{{ matchInfo.nextVersionNumber }}</b>
                </template>
                <template v-if="matchInfo.reqCode">
                  ；所属需求编号 {{ matchInfo.reqCode }}
                </template>
              </div>
            </el-alert>
          </template>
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
          <div class="tip-text">
            目录不存在时会自动创建；不支持根目录「/」。
          </div>
        </el-form-item>

        <!-- 归属信息不再手填：跟随所选目录自动继承（2026-09-18） -->
        <el-form-item v-if= false label="继承归属">
          <span class="check-file-path">
            项目：{{ inheritPreview.projectName || '--' }}　业务类型：{{ inheritPreview.tagsText || '跟随目录' }}
          </span>
          <div class="tip-text">这两项跟随目标目录自动继承，不再手填。</div>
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
          <div class="tip-text">
            选中后文件并入其作为新版本。留空创建新的需求表。
          </div>
        </el-form-item>

        <!-- 归属信息已改为跟随目录继承，不再有项目名 / 业务类型输入项 -->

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
        <el-form-item label="派发去向">
          <!-- 2026-09-29：三个**平级**组，审核直接派到具体组（开发组那一层已去掉） -->
          <el-checkbox-group v-model="assignForm.groupCodes">
            <el-checkbox label="data">数据组</el-checkbox>
            <el-checkbox label="system">系统组</el-checkbox>
            <el-checkbox label="industrial">工业化组</el-checkbox>
          </el-checkbox-group>
          <div class="tip-text">
            可多选；同一个组、同一个版本不可重复派发。<br>
            数据组：派到即开工，组内任一人完成即结束。<br>
            系统组 / 工业化组：由该组的派发人员派人到具体开发者。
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
import { listAuditCenter, checkReq, assignReqGroup, getReqTimeline, archiveReq, matchReqByName, listMergeTargets } from '@/api/fileversion/reqcenter'
import { operTypeLabel } from '@/utils/fileversion/operType'
import { downloadFile, listDirTree } from '@/api/fileversion/file'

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
      // S5 查询下沉（2026-09-22）：五个分池各持一份「条件 + 页码」。
      // key = 分池名（pending / toArchive / toAssign / checked / assigned），由 ensureQuery() 懒创建。
      queryMap: {},
      // 审核弹窗
      checkVisible: false,
      checkLoading: false,
      checkForm: {
        fileId: null, fileName: '', currentPath: '', checkResult: '1', remark: '',
        // S12：审核通过即自动归档，归档信息随审核一起提交
        targetPath: '',
        // 2026-09-24：与归档弹窗对齐 —— 目标目录ID（查并入候选用）与并入目标
        targetDirId: null,
        mergeIntoFileId: null
      },
      checkRules: {
        checkResult: [{ required: true, message: '请选择审核结果', trigger: 'change' }],
        remark: [{ required: true, message: '审核意见不能为空', trigger: 'blur' }]
      },
      // 派发弹窗
      assignVisible: false,
      assignSubmitting: false,
      assignForm: { fileId: null, fileName: '', groupCodes: [], remark: '' },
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
        // 项目名与业务类型不在这里 —— 2026-09-18 起改为从目标目录继承
        mergeIntoFileId: null,
        remark: ''
      },
      // 目标路径的树形下拉
      dirPopoverVisible: false,
      dirTreeData: [],
      dirFilter: '',
      /*
       * “同名匹配自动填充”写进去的那个路径值。
       *
       * 作用：打开下拉时判断——路径还是自动填的那个，就**不**把它当搜索词。
       * 因为用户打开下拉通常是想看看还有哪些别的目录可选，
       * 而自动填的是完整路径，拿它的末段去过滤，整个树就只剩当前那一个，
       * 连展开都是空的（子节点也被 filter 滤掉了）。
       *
       * 用户一旦手动改过路径或选过目录，就置空，恢复正常搜索。
       */
      autoFilledPath: '',
      // 同名匹配结果（打开弹窗时自动查一次，用于预填目标路径）
      matchInfo: { matched: false, prefix: '', fileName: '', projectName: '', tags: [] },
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
    const valid = ['pending', 'toAssign', 'assigned']
    if (q.tab && valid.indexOf(q.tab) !== -1) {
      this.activeTab = q.tab
    }
    // S5：先把这个分池的条件建好，再查（否则模板读不到 curQuery）
    this.ensureQuery(this.activeTab)
    this.getList()
  },
  computed: {
    /**
     * 当前分池的查询条件（S5 查询下沉）。
     * <p>
     * 返回的是 queryMap 里那个**对象本身**，模板 v-model 写进去的就是它。
     * created 里已建好首个分池的条件，正常不会走到兵底分支。
     */
    curQuery() {
      return this.queryMap[this.activeTab] || { pageNum: 1, pageSize: 10, fileName: null, projectName: null }
    },
    /**
     * 能否填「并入需求」：目标路径已选定且不是根目录。
     * 根目录下不归属任何项目，把需求并入根目录下的某张表没有语义。
     */
    canMergeTarget() {
      const p = (this.archiveForm.targetPath || '').trim()
      return !!p && p !== '/'
    },
    /**
     * 审核弹窗里「并入需求」的可用性 —— 规则和 canMergeTarget 一样，
     * 只是判的是 checkForm（两个弹窗各管各的表单，所以分成两个计算属性）。
     */
    canMergeTargetCheck() {
      const p = (this.checkForm.targetPath || '').trim()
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
    }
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
      /*
       * 路径还是自动填充的那个 → 不当搜索词，展示完整目录树。
       *
       * 自动填的是完整路径（如 /金融/借记卡-上海农商行/），拿末段去过滤，
       * 树里就只剩当前那一个节点，展开也是空的 —— 用户根本没得选。
       * 他打开下拉就是想看别的选项，这时过滤是反向作用。
       *
       * 手动敲字 / 选过目录后 autoFilledPath 已置空，下面照常搜索：
       * 取路径最后一段作为搜索词（输入的通常是「/项目A/业务」，搜「业务」最有用）。
       */
      const seg = (cur && cur === this.autoFilledPath)
              ? ''
              : (cur.split('/').filter(Boolean).pop() || '')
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
     * 列表行的「状态」口径（2026-09-20 修）。
     * <p>
     * 过渡期口径原本一律看最新版本级状态，但**开发阶段的状态由文件级承载** ——
     * 派发只把文件级 40→50，版本级仍是 40。只看版本级的话，
     * 派发完的需求在列表里仍显示「已归档」、派发按钮也还在（用户报的 bug）。
     * <p>
     * 口径：开发中 / 已完成（50/60）看文件级；其余（审核流转 10/20/30/40）看最新版本级。
     */
    rowStatus(row) {
      if (!row) {
        return ''
      }
      const fileStatus = row.auditStatus
      if (fileStatus === '50' || fileStatus === '60') {
        return fileStatus
      }
      return row.latestVersionAuditStatus
    },
    /** 查询列表 */
    getList() {
      const q = this.ensureQuery(this.activeTab)
      this.loading = true
      // 分池永远以当前 Tab 为准（S5）
      q.auditTab = this.activeTab
      listAuditCenter(q).then(res => {
        this.list = res.rows || []
        this.total = Number(res.total) || 0
      }).catch(() => {
        this.list = []
        this.total = 0
      }).finally(() => {
        this.loading = false
      })
    },
    /**
     * 取（必要时创建）某个分池的查询条件。
     * <p>
     * 必须用 $set：Vue2 监听不到新增的 key，否则第一次切到该分池时模板读到 undefined。
     */
    ensureQuery(tab) {
      if (!this.queryMap[tab]) {
        this.$set(this.queryMap, tab, {
          pageNum: 1,
          pageSize: 10,
          auditTab: tab,
          fileName: null,
          projectName: null
        })
      }
      return this.queryMap[tab]
    },
    /**
     * 切换分池（S5 查询下沉）。
     * <p>
     * 不再重置页码：待审核翻到第 3 页、又去「我审核的」看一眼，切回来还在第 3 页。
     */
    handleTabChange() {
      this.ensureQuery(this.activeTab)
      this.getList()
    },
    /** 搜索：只作用于当前分池 */
    handleQuery() {
      this.curQuery.pageNum = 1
      this.getList()
    },
    /** 重置：只清当前分池的条件，别的分池不动 */
    resetQuery() {
      const q = this.curQuery
      q.fileName = null
      q.projectName = null
      q.pageNum = 1
      this.getList()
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
        remark: '',
        // S12：审核通过即自动归档，归档路径随审核一起提交
        targetPath: '',
        // 2026-09-24：并入目标与目录ID，与归档弹窗口径一致
        targetDirId: null,
        mergeIntoFileId: null
      }
      // 并入候选与匹配结果都是弹窗级状态，打开前先清掉上一次的残留
      this.mergeTargets = []
      this.matchInfo = { matched: false, prefix: '', fileName: '', projectName: '', tags: [] }
      // S12：审核弹窗也要选归档路径，先把目录树加载好（与归档弹窗共用同一份数据）
      this.loadDirTree()
      this.checkVisible = true
      // 2026-09-24：与归档弹窗一致 —— 打开就自动检索同系列旧文件，
      // 命中则预填路径、预选并入目标，让审核少点几下。
      this.autoMatchByName(row.fileId, this.checkForm, 'dirTreeCheck')
      this.$nextTick(() => {
        this.$refs.checkForm && this.$refs.checkForm.clearValidate()
      })
    },
    /** 提交审核 */
    submitCheck() {
      this.$refs.checkForm.validate(valid => {
        if (!valid) return
        this.checkLoading = true
        // S12（2026-09-23）：审核通过与归档已捆绑为一步（后端一次完成），
        // 所以点「通过」时必须先填好归档信息，否者归档没位置可去。
        const passed = this.checkForm.checkResult === '1'
        // 2026-09-24：选了并入目标时路径可留空（落到目标需求所在目录），否则必须指定
        const merging = passed && !!this.checkForm.mergeIntoFileId
        if (passed && !merging && !this.checkForm.targetPath)
        {
          this.$modal.msgError('请选择归档存放路径')
          this.checkLoading = false
          return
        }
        checkReq({
          fileId: this.checkForm.fileId,
          checkResult: this.checkForm.checkResult,
          remark: this.checkForm.remark,
          // 驳回时后端不会用到
          targetPath: passed ? this.checkForm.targetPath : null,
          // 2026-09-24：并入目标随审核一起提交（后端 /check 会透传给归档服务）
          mergeIntoFileId: merging ? this.checkForm.mergeIntoFileId : null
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
        mergeIntoFileId: null,
        remark: ''
      }
      this.mergeTargets = []
      this.dirFilter = ''
      this.autoFilledPath = ''
      this.matchInfo = { matched: false, prefix: '', fileName: '', projectName: '', tags: [] }
      this.archiveVisible = true
      this.loadDirTree()
      this.autoMatchByName(row.fileId)
    },
    /**
     * 按文件名前缀（截断 V 之前）找同系列文档，命中就预填目标路径。
     * <p>
     * 只是「预填」—— 审核仍可改。查不到不算错，手动选目录即可。
     */
    autoMatchByName(fileId, form, treeRefName) {
      /*
       * 2026-09-24：改为收参数 —— 与 loadMergeTargets 同理，这方法也被两个弹窗共用了。
       *   form       ：往哪张表单写（归档传 archiveForm / 审核传 checkForm；不传则维持旧行为）
       *   treeRefName：高亮哪棵树（归档 dirTree / 审核 dirTreeCheck）
       */
      const target = form || this.archiveForm
      const treeRef = treeRefName || 'dirTree'
      if (!fileId) return
      matchReqByName(fileId).then(res => {
        const info = (res && res.data) || { matched: false }
        this.matchInfo = info
        if (!info.matched || !info.targetPath) return
        target.targetPath = this.normalizePath(info.targetPath)
        // 记下这个值：下次打开下拉时不把它当搜索词（理由见 data 里的注释）
        this.autoFilledPath = target.targetPath
        // 目录ID直接取匹配结果里的 —— 不必等目录树加载完（那两件事是并行的，
        // 靠 $nextTick 去树里找节点在树数据未到时拿不到）
        if (info.targetDirId) {
          target.targetDirId = info.targetDirId
        }
        /*
         * 命中同系列文档时，顺手把它设为**并入目标** ——
         * 归档会变成「作为它的新版本」而不是新建一个编号。
         * ⚠ 只是预选，审核可以清掉；弹窗里保留了「并入需求」下拉并显示选中的是哪一条。
         */
        if (info.fileId) {
          target.mergeIntoFileId = info.fileId
        }
        this.loadMergeTargets(target.targetDirId)
        this.$nextTick(() => {
          // 同步高亮/展开到该节点，免得审核看不出选中的是哪一层
          const tree = this.$refs[treeRef]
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
      // 2026-09-24：带上「当前最新版本」—— 选中后本次归档就是它的下一个版本，
      // 审核据此判断会不会把重复版本并进去。
      const ver = r.currentVersionNumber ? '，当前 V' + r.currentVersionNumber : ''
      return name + '（' + (r.reqCode || '---') + ver + '）'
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
     * <b>2026-09-20 修</b>：**自身命中，或任一祖先命中，都保留**。
     *
     * 原实现只比节点自己的 label，于是搜「归档测试」时：
     * 它自己留下了，但子文件夹「子文件夹1」不匹配，被 el-tree 整个隐藏 ——
     * 展开箭头还在，点开却是空的（用户报的就是这个现象）。
     * 而对目录搜索来说，「命中某个目录」的真实意图往往就是「想看它下面的结构」。
     *
     * 另一方向（子节点命中、父链保留）本来由 el-tree 自己保证，不需要在这里写。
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
     * <p>
     * 光靠 filterDirNode 保留子树还不够 —— 节点默认是收起的，
     * 用户仍要点一下才能看到子文件夹（他描述的就是「点了没反应」）。
     */
    expandFilteredNodes() {
      // 2026-09-24：两棵树都要展开 —— 审核弹窗用的是 dirTreeCheck，
      // 以前只翻 dirTree，于是在审核弹窗里搜索会出现「搜到了却看不到」。
      this.expandTreeNodes(this.$refs.dirTree)
      this.expandTreeNodes(this.$refs.dirTreeCheck)
    },
    /** 把过滤后仍可见的节点展开（抽出来供两棵树共用） */
    expandTreeNodes(tree) {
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
     * 只覆盖路径、不关闭下拉 —— 用户可能选错了要马上重选，
     * 每次都要重新点开面板太碎。点面板外才收起。
     */
    onDirPick(node) {
      if (!node || !node.id) return
      /*
       * S12（2026-09-23）：这棵目录树现在被**两个弹窗共用** —— 归档弹窗和审核弹窗。
       * 审核弹窗没有「并入需求」，选完路径就够；归档弹窗还要连带处理并入目标。
       * 用「哪个弹窗开着」分流，避开把路径写错对象。
       */
      const toCheck = this.checkVisible && !this.archiveVisible
      const pickedPath = this.normalizePath(node.path)
      if (toCheck)
      {
        /*
         * 2026-09-24：补齐审核侧的三件事 —— 此前只写了路径，导致
         *   ① targetDirId 始终为空 → 「并入需求」候选永远查不出来；
         *   ② 换了目录后旧的并入目标还挂着 → 会带着失效选择提交。
         */
        this.checkForm.targetPath = pickedPath
        this.checkForm.targetDirId = node.id
        this.autoFilledPath = ''
        this.checkForm.mergeIntoFileId = null
        this.loadMergeTargets(node.id)
      }
      else
      {
        this.archiveForm.targetPath = pickedPath
        this.archiveForm.targetDirId = node.id
        // 用户主动选过了，自动填充的“一次性”状态解除，以后打开下拉恢复正常搜索
        this.autoFilledPath = ''
        // 路径变了，原先选中的并入目标很可能不在新目录下 —— 清掉，避免带着失效选择提交
        this.archiveForm.mergeIntoFileId = null
        this.loadMergeTargets()
      }
      // 展开该节点，展示其所有子文件夹（有子节点才有箭头，没子节点则展开为空）
      const tree = toCheck ? this.$refs.dirTreeCheck : this.$refs.dirTree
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
    loadMergeTargets(targetDirId) {
      /*
       * 2026-09-24：改为收参数 —— 这方法现在被两个弹窗共用（归档 / 审核）。
       * 以前写死读 archiveForm.targetDirId，审核弹窗一调就会拿错对象；
       * 不传参时退回归档弹窗的旧行为，确保既有调用点不受影响。
       */
      const dirId = targetDirId === undefined ? this.archiveForm.targetDirId : targetDirId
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
     * 提交归档（30 审核通过 → 40 已归档）。
     * 二次确认后才动数据 —— 归档会生成唯一编号（或并入既有编号），是不可逆的节点。
     * 项目名与业务类型不再由前端提交，改由后端从目标目录继承。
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
        groupCodes: [],
        remark: ''
      }
      this.assignVisible = true
    },
    /** 提交派发（可多选） */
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
      /*
       * 2026-09-23（甲方案）：派发节点（审核 → 组）。
       * 去向不在 sys_file_oper_log 里（该表无目标组字段），
       * 由后端从 sys_file_assign 单独下发，且只含第 1 层（group）。
       */
      const assigns = data.assigns || []
      assigns.forEach(a => {
        items.push({
          time: a.assignTime ? this.parseTime(a.assignTime, '{y}-{m}-{d} {h}:{i}') : '',
          sortKey: a.assignTime ? new Date(a.assignTime).getTime() : 0,
          type: 'info',
          title: '派发到' + this.groupLabel(a.groupCode),
          detail: a.assignRemark || '',
          operator: a.assignByName || a.assignBy || ''
        })
      })
      items.sort((a, b) => b.sortKey - a.sortKey)
      return items
    },
    /**
     * 组编码 → 中文名。
     * 与 mytask 页的 GROUP_LABELS 同一口径（那处是页面局部常量、未导出，所以这里内联一份）。
     * 保留 develop 一项是为了历史数据仍能显示中文名。
     */
    groupLabel(code) {
      const map = { data: '数据组', develop: '开发组', system: '系统组', industrial: '工业化组' }
      return map[code] || code || ''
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
