<template>
    <div class="verify-section">
      <!-- 搜索：只查需求名称，只作用于当前 Tab -->
      <el-form :inline="true" size="small" class="tab-search">
        <el-form-item label="需求名称" label-width="70px">
          <el-input :value="keyword" @input="$emit('update:keyword', $event)" placeholder="输入需求名称" clearable style="width: 200px" />
        </el-form-item>
      </el-form>


      <div class="section-title">
        待我验收
        <!-- 数量与两块实际渲染的行数同源（displayCount） -->
        <el-tag v-if="displayCount" size="mini" type="success" effect="plain">
          {{ displayCount }} 个任务
        </el-tag>
      </div>

      <!-- 本站签并列两张表：系统组（按任务）、工业化组（按任务展开工序） -->
      <div v-if="systemTasks.length" class="verify-group-block">
        <el-table v-loading="upperVerifyLoading"
          :data="systemTasks" size="small" border style="margin-top:10px">
          <el-table-column label="任务编号" prop="taskNo" width="130" align="center" sortable>
            <template slot-scope="scope">{{ scope.row.taskNo || '--' }}</template>
          </el-table-column>
          <el-table-column label="项目"
            prop="projectName" min-width="200" show-overflow-tooltip sortable>
            <template slot-scope="scope">{{ scope.row.projectName || '--' }}</template>
          </el-table-column>
          <el-table-column label="支线" width="110" align="center">
            <template slot-scope="scope">
              <el-tag v-if="scope.row.lineType" size="mini" type="success" effect="plain">
                {{ lineLabel(scope.row.lineType) }}
              </el-tag>
              <span v-else>--</span>
            </template>
          </el-table-column>
          <el-table-column label="需求表数" prop="fileCount" width="100" align="center" sortable>
            <template slot-scope="scope">{{ scope.row.fileCount == null ? '--' : scope.row.fileCount }}</template>
          </el-table-column>
          <el-table-column label="开发人员" prop="devNames" width="150" align="center" show-overflow-tooltip sortable>
            <template slot-scope="scope">{{ scope.row.devNames || '--' }}</template>
          </el-table-column>
          <el-table-column label="状态" width="100" align="center">
            <template slot-scope="scope">
              <!-- 本表只收有工序待验收的任务，状态恒为待验收 -->
              <el-tag size="mini" type="warning">待验收</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="230" align="center" class-name="op-col">
            <template slot-scope="scope">
              <!-- 通过 / 退回作用在该任务这一批工序上。
                   任务结单已改为自动：全部工序验收通过时由后端置 40，不再提供手动关闭。 -->
              <el-button v-if="verifiableProcessOf(scope.row)" size="mini" type="primary"
                @click="$emit('verify-process', verifiableProcessOf(scope.row), true)">通过</el-button>
              <el-button v-if="verifiableProcessOf(scope.row)" size="mini"
                @click="$emit('verify-process', verifiableProcessOf(scope.row), false)">退回</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
      <!-- 工业化组：任务级表格，展开看工序（四道串行工序），不拆成工序平铺 -->
      <div v-if="industrialTasks.length" class="verify-group-block">
      <el-table v-loading="upperVerifyLoading" :data="industrialTasks"
        size="small" border style="margin-top:10px">
        <el-table-column label="任务编号" prop="taskNo" width="130" align="center" sortable>
          <template slot-scope="scope">{{ scope.row.taskNo || '--' }}</template>
        </el-table-column>
        <!-- 列头固定为「需求」：本块全是非系统线任务 -->
        <el-table-column label="需求"
          prop="projectName" min-width="180" show-overflow-tooltip sortable>
          <template slot-scope="scope">
            {{ scope.row.projectName || '--' }}
            <el-tag v-if="scope.row.lineType === 'system' && scope.row.projectId"
              size="mini" type="info" effect="plain" style="margin-left:6px">项目</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="支线" width="100" align="center">
          <template slot-scope="scope">
            <el-tag v-if="scope.row.lineType" size="mini" type="success" effect="plain">
              {{ lineLabel(scope.row.lineType) }}
            </el-tag>
            <span v-else>--</span>
          </template>
        </el-table-column>
        <el-table-column label="开发人员" prop="latestDevName" width="110" align="center"
          sortable :sort-method="sortByLatestDevName">
          <template slot-scope="scope">{{ latestDevName(scope.row) }}</template>
        </el-table-column>
        <!-- 待验收提交时间：取待验收工序的 dev_finish_time。
             工业化线任务的 real_finish_time 不写入（恒为空），不能用。 -->
        <el-table-column label="待验收提交时间" prop="pendingFinishTime" width="150" align="center"
          sortable :sort-method="sortByPendingFinishTime">
          <template slot-scope="scope">
            {{ parseTime(pendingProcessOf(scope.row).devFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
          </template>
        </el-table-column>
        <el-table-column label="操作" min-width="240" align="center" class-name="op-col">
          <template slot-scope="scope">
            <el-button size="mini" type="text" icon="el-icon-document"
              @click="$emit('open-report', scope.row)">汇总</el-button>
            <!--
              系统线只有一个工序，验收直接在这一列做，不必展开工序明细。
              判据用 verifiableProcessOf（该任务下 status='1' 的那道），
              与系统组平铺表格一致；复用同一个 handleVerifyProcess。
            -->
            <template v-if="scope.row.lineType === 'system'">
              <el-button v-if="verifiableProcessOf(scope.row)" size="mini" type="primary"
                @click="$emit('verify-process', verifiableProcessOf(scope.row), true)">通过</el-button>
              <el-button v-if="verifiableProcessOf(scope.row)" size="mini"
                @click="$emit('verify-process', verifiableProcessOf(scope.row), false)">退回</el-button>
            </template>
          </template>
        </el-table-column>
        <el-table-column type="expand" label="工序明细" width="90" align="center">
          <template slot-scope="scope">
            <div class="task-process-wrap">
              <el-table :data="mergedProcesses(scope.row)" size="mini" border>
                <el-table-column label="过程" min-width="180">
                  <template slot-scope="s">{{ s.row.seqNo }}. {{ s.row.processName }}</template>
                </el-table-column>
                <el-table-column label="支线" width="130" align="center">
                  <template slot-scope="s">
                    <el-tag v-if="s.row.lineType" size="mini" effect="plain">
                      {{ lineLabel(s.row.lineType) }}
                    </el-tag>
                    <span v-else>--</span>
                  </template>
                </el-table-column>
                <el-table-column label="表数" width="80" align="center">
                  <template slot-scope="s">{{ s.row.fileCount }}</template>
                </el-table-column>
                <el-table-column label="提交人" width="130" align="center">
                  <template slot-scope="s">{{ s.row.devName || '--' }}</template>
                </el-table-column>
                <!-- 开发人员点「完成」后写入的时间；未提交的工序为空 -->
                <el-table-column label="完成时间" width="150" align="center">
                  <template slot-scope="s">
                    {{ parseTime(s.row.devFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
                  </template>
                </el-table-column>
                <el-table-column label="开发说明" min-width="360" class-name="cell-remark">
                  <template slot-scope="s">{{ s.row.devRemark || '--' }}</template>
                </el-table-column>
                <!-- 组工业化包工序提交时填写的包名 -->
                <el-table-column label="包名" min-width="180" show-overflow-tooltip>
                  <template slot-scope="s">{{ s.row.packageName || '--' }}</template>
                </el-table-column>
                <!-- 备注或包名里有可访问地址时给一个入口 -->
                <el-table-column label="资源" width="90" align="center">
                  <template slot-scope="s">
                    <el-button v-if="hasResource(s.row)" size="mini" type="text"
                      @click="openSvn(s.row)">看资源</el-button>
                    <span v-else>--</span>
                  </template>
                </el-table-column>
                <el-table-column label="状态" width="100" align="center">
                  <template slot-scope="s">
                    <el-tag size="mini" :type="processStatusType(s.row.status, s.row)">{{ processStatusLabel(s.row.status, s.row) }}</el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="操作" width="170" align="center">
                  <template slot-scope="s">
                    <template v-if="s.row.status === '1'">
                      <el-button size="mini" type="primary"
                        @click="$emit('verify-process', s.row, true)">通过</el-button>
                      <el-button size="mini" @click="$emit('verify-process', s.row, false)">退回</el-button>
                    </template>
                    <span v-else>--</span>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </template>
        </el-table-column>
      </el-table>
      </div>

      <!-- 空提示判据同 displayCount，避免留下既无表格也无提示的空白面板 -->
      <div v-if="!verifyLoading && !upperVerifyLoading && !displayCount" class="empty-tip">
        当前没有待处理的任务
      </div>

      <!-- SVN 资源抽屉 -->
      <svn-resource-drawer :visible.sync="svnVisible" :remark="svnRemark"
        :package-name="svnPackageName"
        :remark-name="svnRemarkName" />
    </div>

    <!-- ① 过程清单：待完成 / 待验收 / 已完成 / 全部（开发人员） -->
</template>

<script>
import { lineLabel, processStatusLabel, processStatusType } from '@/utils/fileversion/dict'
import SvnResourceDrawer from '../../components/SvnResourceDrawer'

/**
 * 待我验收面板：系统组按任务平铺、工业化组按任务展开工序。
 */
export default {
  name: 'VerifyPanel',
  components: { SvnResourceDrawer },
  props: {
    verifyLoading: {
      type: Boolean,
      default: false
    },
    upperVerifyLoading: {
      type: Boolean,
      default: false
    },
    /** 待验收任务原始列表，组件内按 groupCode 分组并过滤出有工序待验收的 */
    tasks: {
      type: Array,
      default: () => []
    },
    keyword: {
      type: String,
      default: ''
    }
  },
  data() {
    return {
      // SVN 资源抽屉
      svnVisible: false,
      svnRemark: '',
      svnPackageName: '',
      svnRemarkName: ''
    }
  },
  computed: {
    /** 系统组：任务级平铺，附带全部开发人员名 */
    systemTasks() {
      return this.flt((this.tasks || [])
        .filter(t => (t.groupCode || '') === 'system')
        .filter(t => !!this.verifiableProcessOf(t))
        .map(t => {
          const ps = t.processes || []
          const names = []
          ps.forEach(p => {
            // 优先昵称：账号（D4746 之类）单独看不知道是谁
            const n = p.devUserNickName || p.devUserName
            if (n && names.indexOf(n) < 0) {
              names.push(n)
            }
          })
          return Object.assign({}, t, { devNames: names.join('、'), fileCount: t.fileCount })
        }))
    },
    /**
     * 工业化组：保留任务级视图，展开看工序。
     * 判据取 !== 'system'，避免 groupCode 为空的任务从两张表里同时消失。
     */
    industrialTasks() {
      return this.flt((this.tasks || [])
        .filter(t => (t.groupCode || '') !== 'system')
        .filter(t => !!this.verifiableProcessOf(t)))
    },
    /** 标题旁的数量：两块表格实际渲染的行数 */
    displayCount() {
      return this.systemTasks.length + this.industrialTasks.length
    }
  },
  methods: {
    lineLabel,
    processStatusLabel,
    processStatusType,
    /** 备注里是否含 SVN 地址：只做粗判，精确解析交给后端 */
    /** 备注或包名里有可访问内容时显示「看资源」 */
    hasResource(row) {
      if (!row) {
        return false
      }
      const rm = row.devRemark || ''
      if (rm.indexOf('/svn/') >= 0) {
        return true
      }
      const pkg = row.packageName || ''
      return pkg.length > 0
    },
    openSvn(row) {
      this.svnRemark = row.devRemark || ''
      this.svnPackageName = row.packageName || ''
      this.svnRemarkName = (row.seqNo ? row.seqNo + '. ' : '') + (row.processName || row.processCode || '')
      this.svnVisible = true
    },
    /**
     * 该任务下待验收（status='1'）的工序；没有则返回 null（按钮据此显隐）。
     * 按状态找出真正待验收的那道，而不是直接取 processes[0]。
     */
    verifiableProcessOf(task) {
      const ps = (task && task.processes) || []
      return ps.find(p => String(p.status) === '1') || null
    },
    /** 同 verifiableProcessOf，但恒返回对象，模板里可直接取字段不判空 */
    pendingProcessOf(task) {
      return this.verifiableProcessOf(task) || {}
    },
    /** 开发人员列排序：与展示取值一致 */
    sortByLatestDevName(a, b) {
      return String(this.latestDevName(a)).localeCompare(String(this.latestDevName(b)), 'zh-CN')
    },
    /** 待验收提交时间列排序：与展示取值一致 */
    sortByPendingFinishTime(a, b) {
      const ta = this.pendingProcessOf(a).devFinishTime || ''
      const tb = this.pendingProcessOf(b).devFinishTime || ''
      return String(ta).localeCompare(String(tb))
    },
    /**
     * 任务下最新的被派发人员（按工序阶段取，而非任务级的 developUser*）。
     * 任务级字段只在建任务时写一次，后续派新工序或换人不会同步。
     */
    latestDevName(task) {
      const ps = ((task && task.processes) || []).filter(p => String(p.status) !== '9')
      if (!ps.length) {
        return task.developUserNickName || task.developUserName || '--'
      }
      const maxSeq = Math.max.apply(null, ps.map(p => Number(p.seqNo || 0)))
      const names = []
      ps.filter(p => Number(p.seqNo || 0) === maxSeq).forEach(p => {
        const n = p.devUserNickName || p.devUserName
        if (n && names.indexOf(n) < 0) {
          names.push(n)
        }
      })
      return names.length ? names.join('、') : (task.developUserNickName || task.developUserName || '--')
    },
    /**
     * 工序明细按工序编码归并：一次派发为每张表各建一道同编码工序，
     * 后端验收也是按「任务 + 支线 + 编码」批量处理，
     * 平铺成多行会让人以为要逐行验收。
     */
    mergedProcesses(task) {
      const ps = (task && task.processes) || []
      const map = {}
      const order = []
      ps.forEach(p => {
        const key = p.processCode || p.processId
        if (!map[key]) {
          map[key] = Object.assign({}, p, {
            fileCount: 1,
            devName: p.devUserNickName || p.devUserName || '',
            status: String(p.status)
          })
          order.push(key)
          return
        }
        const row = map[key]
        row.fileCount += 1
        // 任一道待验收就可操作：该行展示为待验收，具体行由后端按编码批量处理
        if (String(p.status) === '1') {
          row.status = '1'
          row.processId = p.processId
        }
        const n = p.devUserNickName || p.devUserName
        if (n && row.devName.indexOf(n) < 0) {
          row.devName = row.devName ? row.devName + '、' + n : n
        }
      })
      return order.map(k => map[k])
    },
    /** 按需求名称关键词过滤，空关键词不过滤 */
    flt(rows) {
      const k = (this.keyword || '').trim().toLowerCase()
      if (!k || !rows) {
        return rows || []
      }
      return rows.filter(r => {
        const name = r.fileName || r.projectName || ''
        return String(name).toLowerCase().indexOf(k) >= 0
      })
    }
  }
}
</script>