<template>
  <div class="app-container task-detail-page">
    <el-page-header class="detail-header" @back="goBack">
      <div slot="content" class="header-content">
        <span class="header-title">任务详情</span>
        <el-tag v-if="task.taskNo" size="mini" effect="plain">{{ task.taskNo }}</el-tag>
      </div>
    </el-page-header>

    <div v-loading="loading" class="detail-body">
      <el-empty v-if="!loading && notFound" description="任务不存在或已被删除" />

      <template v-else>
        <!-- 基本信息 -->
        <div class="card">
          <div class="card-head">
            <h3>基本信息</h3>
            <el-tag v-if="task.taskStatus" size="mini" :type="taskStatusType(task.taskStatus)">
              {{ taskStatusLabel(task.taskStatus) }}
            </el-tag>
          </div>
          <el-descriptions :column="3" size="small" border>
            <el-descriptions-item label="任务编号">{{ task.taskNo || '--' }}</el-descriptions-item>
            <el-descriptions-item label="线路">
              <el-tag size="mini" effect="plain">{{ lineLabel(task.lineType) }}</el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="项目">{{ task.projectName || '--' }}</el-descriptions-item>
            <el-descriptions-item label="下达时间">
              {{ parseTime(task.orderTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
            </el-descriptions-item>
            <el-descriptions-item label="期望完成时间">
              {{ parseTime(task.expectFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
            </el-descriptions-item>
            <el-descriptions-item label="需求表">
              {{ (task.files || []).length }} 张
            </el-descriptions-item>
          </el-descriptions>
        </div>

        <!-- 关联需求表 -->
        <div class="card">
          <div class="card-head">
            <h3>关联需求表</h3>
            <span class="count">{{ (task.files || []).length }} 张</span>
          </div>
          <el-table :data="task.files || []" size="small" border>
            <el-table-column label="需求表" min-width="320" show-overflow-tooltip>
              <template slot-scope="s">
                <el-link v-if="s.row.fileId" type="primary" :underline="false"
                  @click="downloadReqFile(s.row)">{{ s.row.fileName || '--' }}</el-link>
                <span v-else>{{ s.row.fileName || '--' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="需求编号" width="190" align="center">
              <template slot-scope="s">{{ s.row.reqCode || '--' }}</template>
            </el-table-column>
          </el-table>
        </div>

        <!-- 工序 -->
        <div class="card">
          <div class="card-head">
            <h3>工序</h3>
            <span class="count">{{ (task.processes || []).length }} 道</span>
          </div>
          <el-table v-if="isIndustrial" :data="task.processes || []" size="small" border>
            <el-table-column label="工序名称" width="220">
              <template slot-scope="s">
                {{ (s.row.seqNo ? s.row.seqNo + '. ' : '') + (s.row.processName || s.row.processCode || '--') }}
              </template>
            </el-table-column>
            <el-table-column label="承接人" width="160" align="center">
              <template slot-scope="s">{{ devLabel(s.row.devUserName, s.row.devUserNickName) }}</template>
            </el-table-column>
            <el-table-column label="备注" min-width="360">
              <template slot-scope="s">
                <div v-if="s.row.devRemark" class="remark-cell">{{ s.row.devRemark }}</div>
                <span v-else class="none-text">--</span>
              </template>
            </el-table-column>
            <el-table-column label="附件" width="220">
              <template slot-scope="s">
                <el-link v-if="s.row.attachPath || s.row.attachName" type="primary" :underline="false"
                  @click="downloadAttach(s.row)">{{ s.row.attachName || '下载附件' }}</el-link>
                <span v-else class="none-text">
                  {{ s.row.needAttach === '1' ? '（要求附件，尚未上传）' : '--' }}
                </span>
              </template>
            </el-table-column>
          </el-table>
          <el-table v-else :data="task.processes || []" size="small" border>
            <el-table-column label="过程" width="220">
              <template slot-scope="s">{{ s.row.seqNo }}. {{ s.row.processName }}</template>
            </el-table-column>
            <el-table-column label="提交人" width="160" align="center">
              <template slot-scope="s">{{ devLabel(s.row.devUserName, s.row.devUserNickName) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="110" align="center">
              <template slot-scope="s">
                <el-tag size="mini" :type="processStatusType(s.row.status, s.row)">
                  {{ processStatusLabel(s.row.status, s.row) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="开发完成时间" width="180" align="center">
              <template slot-scope="s">{{ parseTime(s.row.devFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}</template>
            </el-table-column>
            <el-table-column label="备注" min-width="280">
              <template slot-scope="s">
                <div v-if="s.row.devRemark" class="remark-cell">{{ s.row.devRemark }}</div>
                <span v-else class="none-text">--</span>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <!-- 历史轮次（返工前）：懒加载，从未返工不显示 -->
        <div v-if="historyCount" class="card">
          <div class="card-head">
            <h3>历史轮次</h3>
            <span class="count">{{ historyCount }} 条</span>
            <el-button type="text" size="mini" style="margin-left:auto"
              :loading="historyLoading" @click="toggleHistory">
              {{ historyOpen ? '收起' : '展开' }}
            </el-button>
          </div>
          <div v-if="historyOpen">
            <div v-for="g in historyGroups" :key="g.round" class="history-group">
              <div class="history-round">
                第 {{ g.round }} 轮 · {{ g.timeText }}
              </div>
              <el-table :data="g.rows" size="mini" border>
                <el-table-column label="工序" width="200">
                  <template slot-scope="s">
                    {{ (s.row.seqNo ? s.row.seqNo + '. ' : '') + (s.row.processName || s.row.processCode || '--') }}
                  </template>
                </el-table-column>
                <el-table-column label="状态" width="100" align="center">
                  <template slot-scope="s">
                    <el-tag size="mini" :type="processStatusType(s.row.status, s.row)">
                      {{ processStatusLabel(s.row.status, s.row) }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="承接人" width="150" align="center">
                  <template slot-scope="s">{{ devLabel(s.row.devUserName, s.row.devUserNickName) }}</template>
                </el-table-column>
                <el-table-column label="完成时间" width="150" align="center">
                  <template slot-scope="s">{{ parseTime(s.row.devFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}</template>
                </el-table-column>
                <el-table-column label="验收" width="130" align="center">
                  <template slot-scope="s">{{ s.row.verifyName || '--' }}</template>
                </el-table-column>
                <el-table-column label="附件" min-width="180">
                  <template slot-scope="s">
                    <el-link v-if="s.row.attachPath || s.row.attachName" type="primary" :underline="false"
                      @click="downloadAttach(s.row)">{{ s.row.attachName || '下载附件' }}</el-link>
                    <span v-else class="none-text">--</span>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </div>
        </div>

        <!-- 下载区 -->
        <div class="card actions">
          <el-button v-if="isSystemLine && task.taskNo" :loading="docLoading"
            @click="downloadTaskDoc('instruction')">任务指示书</el-button>
          <el-button v-if="isSystemLine && task.taskNo" :loading="docLoading"
            @click="downloadTaskDoc('requirements')">需求列表</el-button>
          <el-button type="primary" :loading="zipLoading" @click="downloadAllAttach">下载所有附件</el-button>
        </div>
      </template>
    </div>
  </div>
</template>

<script>
import { taskFiles, downloadTaskAllAttachZip, downloadSoftwareTaskDoc, taskProcessHistory } from '@/api/fileversion/devtask'
import { downloadFile } from '@/api/fileversion/file'
import { downloadProcessAttachBlob } from '@/api/fileversion/mytask'

const LINE_LABELS = {
  system: '系统线',
  data: '数据组线',
  industrial_dev: '工业化·开发',
  industrial_test: '工业化·测试'
}

export default {
  name: 'TaskDetail',
  data() {
    return {
      loading: false,
      notFound: false,
      task: {
        taskId: null, taskNo: '', lineType: '', groupCode: '', taskStatus: '',
        projectName: '', orderTime: null, expectFinishTime: null,
        files: [], processes: []
      },
      docLoading: false,
      zipLoading: false,
      /* 历史轮次：懒加载，展开时才拉 */
      historyRows: [],
      historyOpen: false,
      historyLoading: false
    }
  },
  computed: {
    /** 历史条数（用于决定整个折叠区是否显示）；首次进页不拉数据时为 0 */
    historyCount() {
      return this.historyRows.length
    },
    /** 按返工轮次分组，组内按工序序号 */
    historyGroups() {
      const map = {}
      const order = []
      this.historyRows.forEach(r => {
        const round = r.reworkRound == null ? 0 : Number(r.reworkRound)
        if (!map[round]) {
          map[round] = { round: round, timeText: '', rows: [] }
          order.push(round)
        }
        map[round].rows.push(r)
        // 同一批归档的 archivedTime 相同，取首条即可（不做字符串/数字混比）
        if (!map[round].timeText && r.archivedTime) {
          map[round].timeText = this.parseTime(r.archivedTime, '{y}-{m}-{d} {h}:{i}')
        }
      })
      return order.sort((a, b) => a - b).map(k => map[k])
    },
    isSystemLine() {
      return (this.task.lineType || '') === 'system'
    },
    isIndustrial() {
      if ((this.task.groupCode || '') === 'industrial') {
        return true
      }
      return String(this.task.lineType || '').indexOf('industrial') === 0
    }
  },
  created() {
    this.load()
  },
  methods: {
    load() {
      const taskId = this.$route.query.taskId
      if (!taskId) {
        this.notFound = true
        return
      }
      this.loading = true
      this.notFound = false
      /* 一次请求拿全：基本信息 + 需求表 + 工序（含附件名与备注），无二次拉取 */
      taskFiles(taskId).then(res => {
        const d = (res && res.data) || null
        if (!d) {
          this.notFound = true
          return
        }
        this.task = {
          taskId: d.taskId || taskId,
          taskNo: d.taskNo || '',
          lineType: d.lineType || '',
          groupCode: d.groupCode || '',
          taskStatus: d.taskStatus || '',
          projectName: d.projectName || '',
          orderTime: d.orderTime || null,
          expectFinishTime: d.expectFinishTime || null,
          files: d.files || [],
          processes: d.processes || []
        }
        // 历史轮次：先拉一次才知道要不要显示折叠区
        this.loadHistory()
      }).catch(() => {
        this.notFound = true
      }).finally(() => {
        this.loading = false
      })
    },
    goBack() {
      // 有历史就退回上一页（保留列表 tab 与滚动位置由浏览器处理），否则回我的任务
      if (window.history.length > 1) {
        this.$router.back()
      } else {
        this.$router.push('/mytask?tab=adminAll').catch(() => {})
      }
    },
    lineLabel(code) {
      return LINE_LABELS[code] || code || '--'
    },
    taskStatusLabel(s) {
      return { '10': '待派发', '20': '进行中', '30': '待结单', '40': '已结单' }[s] || s || '--'
    },
    taskStatusType(s) {
      return { '10': 'info', '20': 'primary', '30': 'warning', '40': 'success' }[s] || 'info'
    },
    processStatusLabel(s, row) {
      // '9' 有两种来源：派发人员结束本线跳过的（不适用）与历史强行关闭的（已作废）
      if (s === '9') {
        return (row && /^【不适用】/.test(row.devRemark || '')) ? '不适用' : '已作废'
      }
      return { '0': '待完成', '1': '待验收', '2': '已完成' }[s] || s || '--'
    },
    processStatusType(s, row) {
      if (s === '9') {
        return (row && /^【不适用】/.test(row.devRemark || '')) ? 'info' : 'danger'
      }
      return { '0': 'warning', '1': 'primary', '2': 'success' }[s] || 'info'
    },
    devLabel(account, nick) {
      const a = (account || '').trim()
      const n = (nick || '').trim()
      if (!a && !n) {
        return '--'
      }
      if (!n || n === a) {
        return a || n
      }
      return n + (a ? '（' + a + '）' : '')
    },
    downloadReqFile(row) {
      if (!row || !row.fileId) {
        return
      }
      downloadFile(row.fileId).then(res => {
        this.saveBlob(res instanceof Blob ? res : new Blob([res]),
          row.fileName || (row.fileId + '.bin'))
      }).catch(() => {
        this.$modal.msgError('需求表下载失败')
      })
    },
    downloadAttach(row) {
      if (!row || !row.processId) {
        return
      }
      /*
       * 历史行同样有 processId；主表查不到时后端会回落历史表，
       * 所以此处不必区分当前轮还是历史轮。
       */
      downloadProcessAttachBlob(row.processId).then(blob => {
        this.saveBlob(blob instanceof Blob ? blob : new Blob([blob]),
          row.attachName || 'attachment')
      }).catch(() => {
        this.$modal.msgError('附件下载失败')
      })
    },
    /**
     * 历史轮次：进页时先拉一次。
     * <p>
     * 必须先拉才知道有没有历史 —— 否则无法决定折叠区要不要显示。
     * 数据量小（一个任务最多几轮×几道），不必真懒加载。
     */
    loadHistory() {
      if (!this.task.taskId) {
        return
      }
      this.historyLoading = true
      taskProcessHistory(this.task.taskId).then(res => {
        this.historyRows = res.data || []
      }).catch(() => {
        this.historyRows = []
      }).finally(() => {
        this.historyLoading = false
      })
    },
    /** 展开 / 收起历史轮次 */
    toggleHistory() {
      this.historyOpen = !this.historyOpen
    },
    downloadTaskDoc(kind) {
      if (!this.task.taskId) {
        return
      }
      this.docLoading = true
      downloadSoftwareTaskDoc(this.task.taskId, kind).then(res => {
        const blob = res instanceof Blob ? res : new Blob([res])
        const label = kind === 'instruction' ? '软件开发任务指示书' : '软件开发任务需求列表'
        this.saveBlob(blob, (this.task.taskNo || this.task.taskId) + '-' + label + '.docx')
      }).catch(() => {
        this.$modal.msgError('该任务尚未生成任务书')
      }).finally(() => {
        this.docLoading = false
      })
    },
    downloadAllAttach() {
      if (!this.task.taskId) {
        return
      }
      this.zipLoading = true
      downloadTaskAllAttachZip(this.task.taskId).then(res => {
        const blob = res instanceof Blob ? res : new Blob([res])
        this.saveBlob(blob, '任务附件-' + (this.task.taskNo || this.task.taskId) + '.zip')
      }).catch(() => {
        this.$modal.msgError('打包下载失败')
      }).finally(() => {
        this.zipLoading = false
      })
    },
    saveBlob(blob, fileName) {
      if (blob && blob.type && blob.type.indexOf('application/json') >= 0) {
        const reader = new FileReader()
        reader.onload = () => {
          this.$modal.msgError('下载失败：' + reader.result)
        }
        reader.readAsText(blob)
        return
      }
      const url = window.URL.createObjectURL(blob)
      const a = document.createElement('a')
      a.href = url
      a.download = fileName
      document.body.appendChild(a)
      a.click()
      document.body.removeChild(a)
      window.URL.revokeObjectURL(url)
    }
  }
}
</script>

<style scoped>
.task-detail-page .detail-header {
  margin-bottom: 16px;
}

.task-detail-page .header-content {
  display: flex;
  align-items: center;
  gap: 10px;
}

.task-detail-page .header-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary, #172b4d);
}

.task-detail-page .card {
  background: var(--card-bg, #fff);
  border-radius: var(--radius, 10px);
  box-shadow: var(--shadow-sm, 0 1px 3px rgba(23, 43, 77, 0.06));
  padding: 16px 20px 20px;
  margin-bottom: 16px;
}

.task-detail-page .card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.task-detail-page .card-head h3 {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary, #172b4d);
}

.task-detail-page .count {
  font-size: 12px;
  color: var(--text-secondary, #5e6c84);
}

/* 备注可能有十来行，按原文换行展示，不截断、不设行高上限 */
.task-detail-page .remark-cell {
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.6;
  color: var(--text-primary, #172b4d);
}

.task-detail-page .none-text {
  color: var(--text-light, #8993a4);
}

/* 历史轮次：每轮一个分组，轮次标题与当前轮在视觉上区分开 */
.task-detail-page .history-group + .history-group {
  margin-top: 14px;
}

.task-detail-page .history-round {
  font-size: 12px;
  color: var(--text-secondary, #5e6c84);
  margin-bottom: 6px;
}

.task-detail-page .actions {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}
</style>
