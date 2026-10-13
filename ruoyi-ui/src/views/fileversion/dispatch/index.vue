<template>
  <div class="dispatch-page">
    <!--
      逐工序派发工作台（2026-10-09，B 阶段）。

      从「待分派」列表点进来，替代了原来那个 780px 的弹窗。
      形态照需求人员给的样品：顶部项目条 + 左侧工序步骤条 + 右侧当前工序工作台
      + 工序明细表 + 操作日志。

      与样品的差异（样品是 AI 造的，有些字段我们没有）：
        · 不做：设备/工位、派发数量、计划开始/结束、角色切换、项目编号
        · 保留我们的：工序名称、承接人、期望完成时间、备注
        · 系统线额外有：项目类型 / 分类 / 施工单号 / 任务编号预览

      与旧弹窗的差异（有意为之）：
        · **一次只派一道工序** —— 点左侧步骤条选中，右侧填人，点「派发本工序」。
          串行语义下本来一次就只能派一道。
        · 工业化线两条支线各列一组工序（二选一，只派要做的那个）。
    -->
    <div class="page-head">
      <el-button size="small" icon="el-icon-back" @click="goBack">返回</el-button>
      <span class="page-title">逐工序派发</span>
      <span v-if="fileName" class="page-sub">{{ fileName }}</span>
    </div>

    <!-- 项目条 -->
    <div class="project-bar">
      <div class="pb-item">
        <label>需求</label>
        <strong>{{ fileName || '（无需求表）' }}</strong>
      </div>
      <div class="pb-item">
        <label>需求编号</label>
        <strong>{{ reqCode || '--' }}</strong>
      </div>
      <div class="pb-item">
        <label>组</label>
        <strong>{{ groupLabel }}</strong>
      </div>
      <div class="pb-item">
        <label>支线</label>
        <strong>{{ lineSummary }}</strong>
      </div>
    </div>

    <div class="layout">
      <!-- 左侧：工序步骤条 -->
      <aside class="sidebar">
        <!--
          2026-10-13：工业化线的「开发 / 测试」开关，放在工序进度**上方**。
          切到哪条支线，下面的进度与步骤条就跟着换（开发 /4、测试 /1）。
          其他组只有一条支线，不显示开关。
        -->
        <div v-if="switchableLines.length" class="line-switch">
          <!--
            工业化线二选一（2026-10-13）：一条被派发过，另一条就锁住、不可选。
            已选的那条仍可点（回去继续派后续工序）。
          -->
          <button v-for="l in switchableLines" :key="l.lineType"
            class="ls-item" :class="{ 'ls-active': l.lineType === activeLine }"
            :disabled="isLineLocked(l)"
            @click="switchLine(l)">{{ l.label }}</button>
        </div>

        <!-- 2026-10-14：非工业化线不显示「工序进度」（见 showLineProgress） -->
        <template v-if="showLineProgress">
          <div class="sidebar-head">
            <h2>工序进度</h2>
            <span class="progress-text">{{ doneCount }} / {{ totalCount }}</span>
          </div>
          <div class="progress-track"><div class="progress-fill" :style="{ width: pct + '%' }"></div></div>
        </template>

        <div v-if="loading" class="sidebar-tip">加载中…</div>
        <template v-else>
          <ol class="steplist">
            <!-- 只有一条支线时仍标出线名；多条时已由上方开关表达，不再重复 -->
            <li v-if="!switchableLines.length && activeLineObj" class="steplist-head">{{ activeLineObj.label }}</li>
            <li v-for="p in activeProcesses" :key="p.processCode"
              class="step" :class="stepClass(p)" @click="pick(p)">
              <span class="step-dot"></span>
              <div class="step-main">
                <div class="step-name">{{ p.processName }}</div>
                <div class="step-meta">{{ processStateText(p) }}</div>
              </div>
            </li>
          </ol>
        </template>

        <div class="sidebar-tip">
          <div class="tip-title">操作提示</div>
          <ul>
            <li>工序必须<b>按顺序串行</b>推进</li>
            <li>仅<b>当前可派</b>的工序能选人</li>
            <li>前置未完成时按钮锁定</li>
            <li>返工请走「临时派单」</li>
          </ul>
        </div>
      </aside>

      <section class="content">
        <!-- 系统线的派发参数 -->
        <div v-if="isSystemLine" class="card">
          <div class="card-head">
            <h3>派发信息</h3>
            <span class="card-sub">编号为预览值</span>
          </div>
          <div class="form-grid">
            <div class="field">
              <label>项目类型 <i class="req">*</i></label>
              <el-radio-group v-model="form.projectType" size="mini" @change="refreshNextNo">
                <el-radio v-for="d in PROJECT_TYPES" :key="d.value" :label="d.value">{{ d.label }}</el-radio>
              </el-radio-group>
            </div>
            <div class="field">
              <label>分类 <i class="req">*</i></label>
              <el-radio-group v-model="form.category" size="mini" @change="refreshNextNo">
                <el-radio v-for="d in TASK_CATEGORIES" :key="d.value" :label="d.value">{{ d.label }}</el-radio>
              </el-radio-group>
            </div>
            <!--
              项目名称（C-b / 2026-10-13）：
                可模糊检索已有项目；命中则归入，未命中则新建（后端按有无 projectId 判断）。
                允许重名，候选里带旁证（已挂表数 / 最近派发）供区分。
            -->
            <div class="field">
              <label>项目名称</label>
              <el-autocomplete
                v-model="form.projectName"
                size="small"
                style="width: 100%"
                :fetch-suggestions="fetchProjects"
                placeholder="输入以检索已有项目，或直接新建"
                clearable
                @select="onProjectPick">
                <template slot-scope="{ item }">
                  <div class="proj-opt">
                    <span>{{ item.projectName }}</span>
                    <span class="proj-meta">已挂 {{ item.fileCount }} 张 · {{ item.lastDate }}</span>
                  </div>
                </template>
              </el-autocomplete>
            </div>
            <!--
              C-d（2026-10-13）：项目下还有别的未派表时，可勾选一起派 ——
              它们共用一个任务编号（「一次派发覆盖项目下全部表」）。
              已派过的不会出现在这里（C-e 幂等）。
            -->
            <div v-if="otherFiles.length" class="field field-full">
              <label>同时派发项目下的其他需求表</label>
              <el-checkbox-group v-model="checkedFileIds">
                <el-checkbox v-for="f in otherFiles" :key="f.fileId" :label="f.fileId">
                  {{ f.fileName }} <span class="proj-meta">{{ f.reqCode }}</span>
                </el-checkbox>
              </el-checkbox-group>
            </div>
            <div class="field">
              <label>施工单号</label>
              <el-input v-model="form.orderNo" size="small" placeholder="可选" maxlength="64" />
            </div>
            <div class="field">
              <label>任务编号</label>
              <span class="next-no">{{ nextNoPreview || '--' }}</span>
            </div>
          </div>
        </div>

        <!-- 当前工序工作台 -->
        <div class="card workbench">
          <div class="card-head">
            <h3>当前工序工作台</h3>
            <span v-if="current" class="badge badge-running">{{ current.lineLabel }} · {{ current.processName }}</span>
            <span v-else class="badge">—</span>
          </div>

          <div v-if="!current" class="lock-notice">
            <span class="lock-icon">⊘</span>
            <span>{{ lockText }}</span>
          </div>

          <div v-else class="wb-body">
            <!--
              2026-10-13：不再展示「工序名称 / 支线」两个只读输入框。
              它们不可改，对系统线（只有一条支线、一道工序）尤其无意义，
              徒占表单空间。两项由前端自动填好（见 submitCurrent 的 lineType / processCode）。
              当前在派哪一道由左侧步骤条高亮 + 卡片头标识给出。
            -->
            <div class="form-grid">
              <div class="field">
                <label>承接人 <i class="req">*</i></label>
                <el-select v-model="form.devUserId" size="small" filterable
                  style="width:100%">
                  <el-option v-for="u in devUsers" :key="u.userId"
                    :label="u.nickName ? (u.nickName + '（' + u.userName + '）') : u.userName" :value="u.userId" />
                </el-select>
              </div>
              <div class="field">
                <label>期望完成时间</label>
                <el-date-picker v-model="form.expectFinishTime" type="datetime" size="small"
                  value-format="yyyy-MM-dd HH:mm:ss" placeholder="可选" style="width:100%" />
              </div>
              <div class="field field-full">
                <label>备注</label>
                <textarea v-model="form.remark" rows="2" maxlength="500"
                  placeholder="可选。"></textarea>
              </div>
            </div>
          </div>

          <div class="wb-foot">
            <div class="foot-left">{{ footHint }}</div>
            <div class="foot-right">
              <el-button size="small" @click="goBack">返回</el-button>
              <el-button v-if="current" size="small" type="primary" :loading="submitting"
                @click="submitCurrent">派发本工序</el-button>
            </div>
          </div>
        </div>

        <!-- 工序明细表 -->
        <div class="card">
          <div class="card-head">
            <h3>工序明细表</h3>
          </div>
          <!--
            2026-10-13：只展示**当前支线**的工序（原来会把两条线的工序一起列出来）。
            「支线」列随之删掉 —— 既是单一支线，每行都一样，留着只是冗余。
            左上的开关已表明当前在看哪条线。
          -->
          <el-table :data="activeProcesses" size="mini" border style="width:100%">
            <el-table-column label="序" width="52" align="center">
              <template slot-scope="s">{{ s.row.seqNo || '--' }}</template>
            </el-table-column>
            <el-table-column label="工序" min-width="150">
              <template slot-scope="s">{{ s.row.processName }}</template>
            </el-table-column>
            <el-table-column label="状态" width="110" align="center">
              <template slot-scope="s">
                <span class="state-chip" :class="'state-' + s.row.rawState">{{ processStateText(s.row) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="承接人" width="140" align="center">
              <template slot-scope="s">{{ s.row.devUserName || '--' }}</template>
            </el-table-column>
            <!--
              列名是「完成时间」不是「期望完成时间」—— 工序表里只有 dev_finish_time
              （期望完成时间存在任务上，工序级拿不到）。
            -->
            <el-table-column label="完成时间" width="150" align="center">
              <template slot-scope="s">{{ s.row.devFinishTime || '--' }}</template>
            </el-table-column>
            <el-table-column label="备注" min-width="140" show-overflow-tooltip>
              <template slot-scope="s">{{ s.row.devRemark || '--' }}</template>
            </el-table-column>
          </el-table>
        </div>

        <!-- 操作日志 -->
        <div class="card">
          <div class="card-head">
            <h3>操作日志</h3>
          </div>
          <ul v-if="logs.length" class="timeline">
            <li v-for="(l, i) in logs" :key="i">
              <span class="tl-dot"></span>
              <div class="tl-main">
                <div class="tl-title">{{ operTypeLabel(l.operType) }}
                  <span class="tl-user">{{ l.operUserNickName || l.operUserName || '' }}</span>
                </div>
                <div class="tl-time">{{ l.createTime || l.create_time || '' }}</div>
              </div>
            </li>
          </ul>
          <div v-else class="empty-tip">暂无操作日志</div>
        </div>
      </section>
    </div>
  </div>
</template>

<script>
/*
 * 逐工序派发工作台（2026-10-09）。
 *
 * 独立页面，从「待分派」列表点「逐工序派人」进来，参数走 query：
 *   fileId / assignId / groupCode / fileName / reqCode
 * 其中 fileId 可为空 —— 「无需求表建任务」那条路会传空，
 * 此时后端不做工序串行校验，整条线的工序可以一次全建出来。
 */
import { processDefs, dispatchTasks, nextTaskNo } from '@/api/fileversion/devtask'
import { listDevUsers } from '@/api/fileversion/reqcenter'
import { listFileOperLog } from '@/api/fileversion/fileOperLog'
import { operTypeLabel as operTypeLabelOf } from '@/utils/fileversion/operType'
import { searchProjects, listProjectFiles } from '@/api/fileversion/project'

// 与后端 DevLineEnum / DevGroupEnum 保持一致。
// ⚠ 这是前端第二份副本（后端各有一份枚举）—— 已在 doc/代码清理方案.md 的 P2 记着，
//   将来应改成由后端下发定义。此处先跟随现状。
const LINE_LABELS = {
  system: '系统线',
  data: '数据组线',
  industrial_dev: '工业化·开发',
  industrial_test: '工业化·测试'
}
const GROUP_LINES = {
  system: [{ lineType: 'system', label: '系统线' }],
  industrial: [
    { lineType: 'industrial_dev', label: '工业化·开发' },
    { lineType: 'industrial_test', label: '工业化·测试' }
  ],
  data: [{ lineType: 'data', label: '数据组线' }]
}
const GROUP_LABELS = {
  data: '数据组',
  system: '系统组',
  industrial: '工业化组'
}
// 2026-10-13：本页不展示的操作类型。
// 下载是旁支操作（下载最新版本 / 下载指定版本），与逐工序派发无关，
// 混在时间线里只是噪声，所以在这里排除。
const HIDDEN_OPER_TYPES = ['download', 'download_version']
const PROJECT_TYPES = [
  { value: 'A', label: 'A 类项目' },
  { value: 'B', label: 'B 类项目' },
  { value: 'C', label: 'C 类项目' },
  { value: 'D', label: 'D 类项目' }
]
const TASK_CATEGORIES = [
  { value: 'COMM', label: '通讯项目' },
  { value: 'SOCIAL', label: '社保项目' },
  { value: 'FINANCE', label: '金融项目' },
  { value: 'BOXLABEL', label: '箱盒贴' },
  { value: 'OTHER', label: '其它' }
]

export default {
  name: 'DispatchWorkbench',
  data() {
    return {
      // 入参（从 query 拿）
      fileId: null,
      assignId: null,
      groupCode: 'system',
      fileName: '',
      reqCode: '',

      loading: false,
      submitting: false,
      // 所有支线及其工序
      lines: [],
      // 当前选中/可派的工序
      current: null,
      devUsers: [],
      logs: [],
      nextNoPreview: '',
      // 项目（C-b / 2026-10-13）：只在系统线用。候选带旁证，供重名时区分。
      projectCandidates: [],
      // 通过候选选中的项目（{projectId, projectName}）；未经选中则为 null
      selectedProject: null,
      // C-d：选中项目后拉取的项目下需求表清单（含 dispatched 标记）
      projectFiles: [],
      // C-d：勾选一起派发的其他表（当前表恒派，不在此列）
      checkedFileIds: [],
      // 2026-10-13：工业化线用开关在「开发 / 测试」间切换，
      // 左侧只展示当前支线的工序。其他组只有一条支线，恒指向它。
      activeLine: null,
      form: {
        devUserId: null,
        expectFinishTime: '',
        remark: '',
        projectType: '',
        category: '',
        orderNo: '',
        // 项目名称 / 选中的已有项目 ID（仅系统线提交）
        projectName: '',
        projectId: null
      }
    }
  },
  computed: {
    PROJECT_TYPES() { return PROJECT_TYPES },
    TASK_CATEGORIES() { return TASK_CATEGORIES },
    isSystemLine() {
      return this.groupCode === 'system'
    },
    /**
     * C-d：项目下可「一起派」的其他需求表。
     * <p>
     * 排除两类：当前正在派的这张（它恒会被派），以及本组**已经派过**的
     * （dispatched=1）—— 后者就是 C-e 幂等，不重复派。
     */
    otherFiles() {
      if (!this.isSystemLine || !this.projectFiles.length) {
        return []
      }
      return this.projectFiles.filter(
        f => f.fileId !== this.fileId && !Number(f.dispatched))
    },
    groupLabel() {
      return GROUP_LABELS[this.groupCode] || this.groupCode || '--'
    },
    /** 本次要派的支线（按组固定，工业化组两条都列出来，由用户选一条） */
    lineSummary() {
      return (this.lines || []).map(l => l.label).join(' / ') || '--'
    },
    /** 当前展示的支线对象（activeLine 对应的那条） */
    activeLineObj() {
      return (this.lines || []).find(l => l.lineType === this.activeLine) || null
    },
    /** 当前支线下的工序（左侧步骤条与进度都基于它） */
    activeProcesses() {
      const l = this.activeLineObj
      return l ? (l.processes || []) : []
    },
    /**
     * 可切换的支线（2026-10-13）：只有工业化组两条支线需要开关。
     * 系统线 / 数据组线各自只有一条，不显示开关。
     */
    switchableLines() {
      return (this.lines || []).length > 1 ? this.lines : []
    },
    /**
     * 是否显示左侧的「工序进度」（标题 + x/y + 进度条）。
     * <p>
     * 2026-10-14：只有工业化线显示。系统线与数据组线各自只有一条支线，
     * 进度没有对照意义（系统线更是只有一道工序），x/y 与进度条只是噪声。
     */
    showLineProgress() {
      return this.groupCode === 'industrial'
    },
    /** 已完结的工序数（'2' 验收通过 / '9' 已作废，作废是终态）
     *  2026-10-13：改为**仅统计当前支线** —— 开关调到开发时是 /4，调到测试时是 /1 */
    doneCount() {
      return this.activeProcesses.filter(p => p.finished).length
    },
    totalCount() {
      return this.activeProcesses.length
    },
    pct() {
      return this.totalCount ? Math.round(this.doneCount * 100 / this.totalCount) : 0
    },
    footHint() {
      if (!this.current) {
        return '没有可派发的工序'
      }
      return '将派发「' + this.current.processName + '」'
    },
    lockText() {
      if (this.loading) {
        return '正在读取工序定义…'
      }
      if (!this.totalCount) {
        return '这条线没有工序定义'
      }
      const waiting = this.activeProcesses.find(p => p.status === '0' || p.dispatched)
      if (waiting) {
        return '「' + waiting.processName + '」已派发，等它完结后下一道才能派'
      }
      return '本组暂无可派发的工序'
    }
  },
  watch: {
    /*
     * 同一路由换 query（例如从一个需求切到另一个）时，Vue Router 会**复用**组件实例，
     * created 不再执行 —— 那样 groupCode / fileId 会停在旧值上，
     * 工业化线页面就可能残留系统线的「项目名称」输入。这里补一次同步，
     * 保证页面与地址栏一致（也是「非系统线不出现项目」这条硬约束的保障）。
     */
    '$route.query'(q) {
      this.applyQuery(q || {})
    }
  },
  created() {
    this.applyQuery(this.$route.query || {})
  },
  methods: {
    /** 把 query 同步到组件状态并重新初始化 */
    applyQuery(q) {
      this.fileId = q.fileId || null
      this.assignId = q.assignId || null
      this.groupCode = q.groupCode || 'system'
      this.fileName = q.fileName || ''
      this.reqCode = q.reqCode || ''
      this.init()
    },
    init() {
      const defs = GROUP_LINES[this.groupCode] || []
      this.lines = defs.map(l => ({ lineType: l.lineType, label: l.label, processes: [] }))
      this.loading = true
      this.loadDevUsers()
      this.loadLogs()
      // 每条支线的工序定义并发拉，全部回来后再定位「当前可派的那一道」
      Promise.all(this.lines.map(line => this.loadProcessDefs(line))).then(() => {
        this.loading = false
        this.pickDefault()
      }).catch(() => {
        this.loading = false
      })
      this.refreshNextNo()
    },
    /**
     * 取某条支线的工序定义。
     * 后端的 dispatchable 已经把「串行顺序 + 支线是否已结单」都算好了，前端不再自己推。
     */
    loadProcessDefs(line) {
      return processDefs(line.lineType, this.fileId).then(res => {
        const defs = res.data || []
        line.processes = defs.map(d => ({
          processId: d.processId || null,
          processCode: d.processCode,
          processName: d.processName,
          /*
           * 2026-10-13 真修：lineType / lineLabel 必须落在**工序对象本身**上。
           *
           * 之前只在「跨支线汇总」的那份副本里补了 lineType，但左侧步骤条渲染的是
           * line.processes 里的**原始对象**，pick(p) 拿到的就是它 ——
           * 于是手动点步骤条选工序后提交，lineType 仍是 undefined，
           * 后端报「支线不能为空」。而默认选中走的正是那份副本，恰恰不报，
           * 两路的差异就在这。
           */
          lineType: line.lineType,
          lineLabel: line.label,
          seqNo: d.seqNo || null,
          needAttach: d.needAttach,
          dispatched: !!d.dispatched,
          finished: !!d.finished,
          dispatchable: !!d.dispatchable,
          // 下面几个是工序记录里的（没派过时后端返回 null）
          status: d.status == null ? null : String(d.status),
          devUserName: d.devUserName || '',
          devFinishTime: d.devFinishTime || '',
          devRemark: d.devRemark || ''
        }))
      }).catch(() => {
        line.processes = []
      })
    },
    loadDevUsers() {
      listDevUsers(this.groupCode).then(res => {
        this.devUsers = (res.data || []).filter(u => u && u.userId)
      }).catch(() => {
        this.devUsers = []
      })
    },
    /**
     * 项目名称远程检索（C-b / 2026-10-13）。
     * <p>
     * el-autocomplete 约定：回调入参是候选数组，每项必须有 {@code value} 字段。
     * 这里把接口字段铺成它需要的形状，并保留旁证供展示。
     */
    fetchProjects(qs, cb) {
      searchProjects(qs).then(res => {
        const rows = res.data || []
        this.projectCandidates = rows.map(p => ({
          projectId: p.projectId,
          projectName: p.projectName,
          fileCount: (p.fileCount === null || p.fileCount === undefined) ? 0 : p.fileCount,
          // 日期统一走 parseTime（全局 mixin）：后端可能返回时间戳或字符串，
          // 直接 String().substring() 在时间戳下会得到乱码
          lastDate: p.lastAssignTime ? this.parseTime(p.lastAssignTime, '{y}-{m}-{d}') : '--',
          value: p.projectName
        }))
        cb(this.projectCandidates)
      }).catch(() => {
        this.projectCandidates = []
        cb([])
      })
    },
    /** 选中已有项目 → 记下 projectId，派发时归入它 */
    onProjectPick(item) {
      this.$set(this.form, 'projectName', item.projectName)
      this.$set(this.form, 'projectId', item.projectId)
      // 独立记一份「选中的项目」：不依赖 projectCandidates 的瞬时状态
      // （候选列表会随输入被刷新，用它做判断会在刷新后丢失选中信息）
      this.selectedProject = { projectId: item.projectId, projectName: item.projectName }
      // C-d：拉该项目下的需求表清单，供勾选一起派发
      this.loadProjectFiles(item.projectId)
    },
    /** 拉取项目下的需求表清单（含「本组是否已派」标记） */
    loadProjectFiles(projectId) {
      this.checkedFileIds = []
      if (!projectId) {
        this.projectFiles = []
        return
      }
      listProjectFiles(projectId, this.groupCode).then(res => {
        this.projectFiles = res.data || []
      }).catch(() => {
        this.projectFiles = []
      })
    },
    /**
     * 提交时确定要归入的项目 ID。
     * <p>
     * 只有当当前输入与**选中的那个项目**名称完全一致时，才认作「归入已有项目」；
     * 否则视为新建（不带 projectId）—— 即使用户选了候选后又改了文字，
     * 也不会误归入旧项目（改名字就是要新建）。非系统线恒返回 null。
     */
    effectiveProjectId() {
      if (!this.isSystemLine) {
        return null
      }
      const sp = this.selectedProject
      if (sp && this.form.projectName === sp.projectName) {
        return sp.projectId
      }
      return null
    },
    /**
     * C-d：提交时要派发的**一组**需求表 ID。
     * <p>
     * 当前表恒在首位（主文件）；勾选的其他表依次跟在后面。
     * 只有一张时不传 —— 与改动前的单表行为完全一致（其他线恒如此）。
     */
    effectiveFileIds() {
      if (!this.isSystemLine || !this.fileId) {
        return null
      }
      const ids = [this.fileId]
      this.checkedFileIds.forEach(id => {
        if (id && ids.indexOf(id) === -1) {
          ids.push(id)
        }
      })
      return ids.length > 1 ? ids : null
    },
    loadLogs() {
      if (!this.fileId) {
        this.logs = []
        return
      }
      listFileOperLog({ fileId: this.fileId, pageNum: 1, pageSize: 30 }).then(res => {
        const rows = res.rows || res.data || []
        // 下载类日志不在此页展示（见 HIDDEN_OPER_TYPES）
        this.logs = rows.filter(l => HIDDEN_OPER_TYPES.indexOf(l.operType) === -1)
      }).catch(() => {
        this.logs = []
      })
    },
    /**
     * 操作类型中文名。
     * <p>
     * `sys_file_oper_log.oper_type` 存的是英文标识（`assign` / `check_pass`），
     * 直接渲染会把英文暴露给用户，这里统一翻成中文。
     * 未登记的类型回退成「其他操作」—— 同样不暴露英文。
     */
    operTypeLabel(operType) {
      return operTypeLabelOf(operType)
    },
    /**
     * 定位默认展示的支线与工序（2026-10-13 改造）。
     *
     * 口径（项目方要求）：
     *   1. 若某条支线已有**已派发但未完结**的工序 → 默认展示那条支线
     *      （即「最新的进行中页面」），右侧工作台会显示等它完结的锁提示；
     *   2. 都没有时 → 展示第一条**有可派工序**的支线（即「未派发的页面」）。
     *
     * 单支线的组（系统线 / 数据组线）行为与改动前等价。
     */
    pickDefault() {
      const lines = this.lines || []
      // 1) 优先：「有已派发但未完结工序」的支线（即最新进行中页面）
      let target = lines.find(
        l => (l.processes || []).some(p => p.dispatched && !p.finished))
      // 2) 其次：已被选过的支线（二选一后另一条会被锁，应停在已选的那条）
      if (!target) {
        target = lines.find(l => this.lineHasTask(l))
      }
      // 3) 再次：未被锁且第一条有可派工序的
      if (!target) {
        target = lines.find(
          l => !this.isLineLocked(l) && (l.processes || []).some(p => p.dispatchable))
      }
      // 4) 兼底：第一条未被锁的
      if (!target) {
        target = lines.find(l => !this.isLineLocked(l))
      }
      // 5) 最后：第一条
      if (!target) {
        target = lines[0] || null
      }
      this.activeLine = target ? target.lineType : null
      // current 只在当前支线里找 —— 没有可派的就置空，右侧显示锁提示
      this.current = this.activeProcesses.find(p => p.dispatchable) || null
      this.resetForm()
    },
    /**
     * 某条支线是否已被「选过」（2026-10-13）。
     * <p>
     * 判据：该线任一道工序已有记录（已派 / 已完成 / 有状态）。
     * 派发即建任务，所以「有工序记录」等价于「这条线被选过了」。
     */
    lineHasTask(line) {
      return (line && line.processes || []).some(
        p => p.dispatched || p.finished || p.status != null)
    },
    /**
     * 工业化二选一：这条支线是否**被锁**（不可选）。
     * <p>
     * 规则：我没被选过、但另一条已被选过 → 锁。
     * 已选的那条永远可看（可以回到它继续派后续工序）。
     * 两条都选过（历史数据）时都不锁，避免把老数据卡死。
     */
    isLineLocked(line) {
      if (!line || this.lineHasTask(line)) {
        return false
      }
      return (this.lines || []).some(
        x => x.lineType !== line.lineType && this.lineHasTask(x))
    },
    /** 切到另一条支线（工业化线的「开发 / 测试」开关）。 */
    switchLine(line) {
      if (!line || line.lineType === this.activeLine || this.isLineLocked(line)) {
        return
      }
      this.activeLine = line.lineType
      this.current = this.activeProcesses.find(p => p.dispatchable) || null
      this.resetForm()
    },
    /** 点左侧步骤条切换当前工序（只允许切到可派的） */
    pick(p) {
      if (!p.dispatchable) {
        return
      }
      this.current = p
      this.resetForm()
    },
    resetForm() {
      this.$set(this.form, 'devUserId', null)
      this.$set(this.form, 'expectFinishTime', '')
      this.$set(this.form, 'remark', '')
      // C-d：一道工序派完即重置勾选，避免误带到下一次
      this.checkedFileIds = []
    },
    /**
     * 工序状态文案。
     * status 以工序记录为准；没派过（记录不存在）时回退到 dispatchable 推导。
     */
    processStateText(p) {
      const st = p.status
      if (st === '2') return '已完成'
      if (st === '9') return '已作废'
      if (st === '1') return '待验收'
      if (st === '0') return '进行中'
      if (p.dispatched) return '已派'
      if (!p.dispatchable) return '待前置完成'
      return '待派发'
    },
    stepClass(p) {
      return {
        'step-done': p.finished || p.status === '2' || p.status === '9',
        'step-active': this.current && this.current.processCode === p.processCode,
        'step-locked': !p.dispatchable
      }
    },
    goBack() {
      this.$router.push({ path: '/mytask', query: { tab: 'pendingAssign' } })
    },
    refreshNextNo() {
      const line = (this.lines && this.lines.length) ? this.lines[0].lineType : null
      if (!line) {
        this.nextNoPreview = ''
        return
      }
      nextTaskNo(this.form.category || null, line).then(res => {
        this.nextNoPreview = (res && res.taskNo) || ''
      }).catch(() => {
        this.nextNoPreview = ''
      })
    },
    submitCurrent() {
      const p = this.current
      if (!p) {
        return
      }
      if (this.isSystemLine) {
        if (!this.form.projectType) {
          this.$message.warning('请选择项目类型（A/B/C/D 类）')
          return
        }
        if (!this.form.category) {
          this.$message.warning('请选择分类（通讯/社保/金融/箱盒贴/其它）')
          return
        }
      }
      if (!this.form.devUserId) {
        this.$message.warning('请选择承接人')
        return
      }
      this.submitting = true
      dispatchTasks({
        fileId: this.fileId,
        assignId: this.assignId,
        lineType: p.lineType,
        projectType: this.form.projectType || null,
        category: this.form.category || null,
        orderNo: this.form.orderNo || null,
        // 项目（C-b）：非系统线恒为 null —— 对它们完全透明，不出现「项目」概念
        projectName: this.isSystemLine ? (this.form.projectName || null) : null,
        projectId: this.effectiveProjectId(),
        // C-d：勾选了其他表时传一组；只一张时为 null（旧行为）
        fileIds: this.effectiveFileIds(),
        remark: this.form.remark,
        items: [{
          processCode: p.processCode,
          devUserId: this.form.devUserId,
          expectFinishTime: this.form.expectFinishTime || null
        }]
      }).then(() => {
        this.submitting = false
        this.$modal.msgSuccess('已派发「' + p.processName + '」')
        // 重新拉一遍：下一道工序可能因此变为可派
        return this.reload()
      }).catch(() => {
        this.submitting = false
      })
    },
    /** 派发成功后重载工序状态（保留当前选中项，若已不可派则自动后移） */
    reload() {
      this.loading = true
      return Promise.all(this.lines.map(line => this.loadProcessDefs(line))).then(() => {
        this.loading = false
        /*
         * 2026-10-13：只在**当前支线**内找后继工序。
         * 之前用「跨支线汇总」的清单找，派完一道会跳到另一条支线上去，
         * 把开关效果冲掉。
         */
        const stillOpen = this.activeProcesses.find(
          q => q.processCode === (this.current && this.current.processCode) && q.dispatchable)
        this.current = stillOpen || this.activeProcesses.find(q => q.dispatchable) || null
        this.resetForm()
      }).catch(() => {
        this.loading = false
      })
    }
  }
}
</script>

<style scoped>
/* 配色与样品一致：主色 #2563eb + Tailwind gray 灰阶。
   注意与现有浅色主题（doc/UI改造记录-浅色主题与主色.md）对齐。 */
.dispatch-page {
  --brand: #2563eb;
  --brand-light: #eff6ff;
  --success: #16a34a;
  --warning: #d97706;
  --danger: #dc2626;
  padding: 16px 20px 40px;
  background: #f3f4f6;
  min-height: calc(100vh - 84px);
  font-size: 14px;
  color: #1f2937;
}

.page-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}
.page-title { font-size: 16px; font-weight: 600; }
.page-sub { color: #6b7280; font-size: 13px; }

/* ---------- 项目条 ---------- */
.project-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 28px;
  background: #fff;
  border-radius: 8px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, .08);
  padding: 14px 20px;
  margin-bottom: 14px;
}
.pb-item label {
  display: block;
  font-size: 12px;
  color: #6b7280;
  margin-bottom: 4px;
}
.pb-item strong { font-size: 14px; font-weight: 600; }
.badge {
  display: inline-block;
  padding: 2px 10px;
  border-radius: 10px;
  font-size: 12px;
  background: #f3f4f6;
  color: #4b5563;
}
.badge-running { background: var(--brand-light); color: var(--brand); }

/* ---------- 布局 ---------- */
.layout { display: flex; gap: 14px; align-items: flex-start; }
.sidebar {
  width: 250px;
  flex: 0 0 250px;
  background: #fff;
  border-radius: 8px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, .08);
  padding: 14px 16px;
}
/* 2026-10-13：工业化线的「开发 / 测试」开关（工序进度上方）
   做成胶囊式分段控件：当前支线白底加粗，未选中的隐入灰底。 */
.line-switch {
  display: flex;
  gap: 4px;
  padding: 3px;
  margin-bottom: 12px;
  background: #f3f4f6;
  border-radius: 8px;
}
.ls-item {
  flex: 1;
  border: 0;
  background: transparent;
  padding: 6px 8px;
  font-size: 13px;
  line-height: 1.2;
  color: #6b7280;
  border-radius: 6px;
  cursor: pointer;
  transition: color .15s, background .15s;
}
.ls-item:hover { color: #374151; }
/* 二选一：另一条线已派时该按钮锁定 */
.ls-item:disabled {
  cursor: not-allowed;
  opacity: .45;
}
.ls-item:disabled:hover { color: #6b7280; }
.ls-active {
  background: #fff;
  color: var(--brand);
  font-weight: 600;
  box-shadow: 0 1px 2px rgba(0, 0, 0, .06);
}
.sidebar-head {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-bottom: 8px;
}
.sidebar-head h2 { font-size: 14px; font-weight: 600; }
.progress-text { font-size: 12px; color: #6b7280; }
.progress-track {
  height: 6px;
  border-radius: 3px;
  background: #e5e7eb;
  overflow: hidden;
  margin-bottom: 12px;
}
.progress-fill { height: 100%; background: var(--brand); transition: width .3s; }

.steplist { list-style: none; padding: 0; margin: 0 0 10px; }
.steplist-head {
  font-size: 12px;
  color: #9ca3af;
  padding: 6px 0 4px;
}
.step {
  display: flex;
  gap: 8px;
  padding: 6px 6px;
  border-radius: 6px;
  cursor: pointer;
  align-items: flex-start;
}
.step:hover { background: #f9fafb; }
.step-dot {
  width: 8px; height: 8px;
  border-radius: 50%;
  background: #d1d5db;
  margin-top: 6px;
  flex: 0 0 8px;
}
.step-done .step-dot { background: var(--success); }
.step-active { background: var(--brand-light); }
.step-active .step-dot { background: var(--brand); }
.step-locked { cursor: not-allowed; opacity: .55; }
.step-name { font-size: 13px; }
.step-meta { font-size: 11px; color: #9ca3af; }

.sidebar-tip {
  margin-top: 14px;
  padding-top: 10px;
  border-top: 1px solid #f3f4f6;
  font-size: 12px;
  color: #6b7280;
}
.tip-title { font-weight: 600; margin-bottom: 4px; color: #4b5563; }
.sidebar-tip ul { padding-left: 16px; margin: 0; }
.sidebar-tip li { line-height: 1.8; }

/* ---------- 右侧卡片 ---------- */
.content { flex: 1 1 auto; min-width: 0; }
.card {
  background: #fff;
  border-radius: 8px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, .08);
  padding: 14px 18px;
  margin-bottom: 14px;
}
.card-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  padding-bottom: 10px;
  margin-bottom: 12px;
  border-bottom: 1px solid #f3f4f6;
}
.card-head h3 { font-size: 14px; font-weight: 600; }
.card-sub { font-size: 12px; color: #9ca3af; }

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px 20px;
}
.field label {
  display: block;
  font-size: 12px;
  color: #6b7280;
  margin-bottom: 4px;
}
.field-full { grid-column: 1 / -1; }
.field input[type=text],
.field textarea {
  width: 100%;
  border: 1px solid #d1d5db;
  border-radius: 6px;
  padding: 6px 8px;
  font-size: 13px;
  font-family: inherit;
  color: #1f2937;
  background: #fff;
}
.field input[readonly] { background: #f9fafb; color: #4b5563; }
.req { color: var(--danger); font-style: normal; }
.next-no {
  display: inline-block;
  padding: 6px 10px;
  background: var(--brand-light);
  color: var(--brand);
  border-radius: 6px;
  font-family: Consolas, Monaco, monospace;
  font-size: 13px;
}

.lock-notice {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 14px 16px;
  background: #fffbeb;
  border: 1px solid #fde68a;
  border-radius: 6px;
  color: var(--warning);
  font-size: 13px;
}
.lock-icon { font-size: 16px; }

.wb-foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px solid #f3f4f6;
}
.foot-left { font-size: 12px; color: #6b7280; }

.state-chip {
  display: inline-block;
  padding: 1px 8px;
  border-radius: 10px;
  font-size: 11px;
  background: #f3f4f6;
  color: #4b5563;
}
.state-2 { background: #f0fdf4; color: var(--success); }
.state-1 { background: var(--brand-light); color: var(--brand); }
.state-9 { background: #fef2f2; color: var(--danger); }
.state-0 { background: #fffbeb; color: var(--warning); }

/* ---------- 项目候选（C-b / 2026-10-13） ---------- */
/* 候选行右对齐的旁证：已挂表数 / 最近派发 —— 供重名时区分 */
.proj-opt { display: flex; justify-content: space-between; gap: 12px; }
.proj-meta { color: #909399; font-size: 12px; }

/* ---------- 日志时间线 ---------- */
.timeline { list-style: none; padding: 0; margin: 0; }
.timeline li { display: flex; gap: 10px; padding: 6px 0; }
.tl-dot {
  width: 8px; height: 8px;
  border-radius: 50%;
  background: var(--brand);
  margin-top: 6px;
  flex: 0 0 8px;
}
.tl-title { font-size: 13px; }
.tl-user { color: #9ca3af; font-size: 12px; margin-left: 6px; }
.tl-time { font-size: 12px; color: #9ca3af; }
.empty-tip { color: #9ca3af; font-size: 13px; padding: 8px 0; }
</style>
