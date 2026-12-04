<template>
  <div class="app-container combo-batch-page">
    <div class="page-head">
      <span class="page-title">组合批次详情</span>
      <el-button size="small" icon="el-icon-back" @click="$router.back()">返回</el-button>
    </div>

    <!-- 批次概要：本次各要素选了哪些表 -->
    <div v-loading="loading" class="batch-summary">
      <div class="summary-label">本次组合要素</div>
      <div v-for="(ln, idx) in snapshotLines" :key="idx" class="summary-line">{{ ln }}</div>
      <div v-if="!snapshotLines.length" class="summary-line muted">--</div>
      <div class="summary-meta">
        共 {{ combos.length }} 个组合
        <span v-if="batch && batch.createBy">· 创建人 {{ batch.createBy }}</span>
        <span v-if="batch && batch.createTime">
          · {{ parseTime(batch.createTime, '{y}-{m}-{d} {h}:{i}') }}
        </span>
      </div>
    </div>

    <el-table v-loading="loading" :data="combos" size="small" border>
      <el-table-column label="序号" type="index" width="60" align="center" />
      <el-table-column label="组合成员" min-width="420">
        <template slot-scope="scope">
          <div v-for="(it, idx) in (scope.row.items || [])" :key="it.itemId || idx" class="member-line">
            <span class="member-seq">{{ it.elemSeq }}</span>{{ it.fileName || it.fileId }}
          </div>
        </template>
      </el-table-column>
      <el-table-column label="状态" prop="status" width="100" align="center" sortable
        :sort-method="stateSort">
        <template slot-scope="scope">
          <el-tooltip v-if="scope.row.closeFlag === '1'" :content="closeTip(scope.row)" placement="top">
            <el-tag :type="stateType(scope.row)" size="mini" effect="plain">
              {{ stateLabel(scope.row) }}
            </el-tag>
          </el-tooltip>
          <el-tag v-else :type="stateType(scope.row)" size="mini" effect="plain">
            {{ stateLabel(scope.row) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="110" align="center">
        <template slot-scope="scope">
          <el-button v-hasPermi="['system:file:combo:edit']" size="mini" type="text"
            :disabled="scope.row.status !== '0'" @click="remove(scope.row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div v-if="!loading && !combos.length" class="empty-tip">该批次下没有组合</div>
  </div>
</template>

<script>
import { getComboBatchDetail, deleteCombo } from '@/api/fileversion/combo'

/**
 * 组合批次详情：一次「生成组合」产出的全部具体组合。
 * 组合管理页点「查看详情」进来，batchId 由 query 传入。
 */
export default {
  name: 'ComboBatchDetail',
  data() {
    return {
      loading: false,
      batch: null,
      combos: []
    }
  },
  computed: {
    /** 要素快照按换行拆开：一行一个要素 */
    snapshotLines() {
      const text = this.batch && this.batch.elemSnapshot
      if (!text) {
        return []
      }
      return String(text).split('\n').filter(s => s && s.trim())
    }
  },
  created() {
    this.load()
  },
  methods: {
    load() {
      const batchId = this.$route.query.batchId
      if (!batchId) {
        this.$message.warning('缺少批次信息')
        return
      }
      this.loading = true
      getComboBatchDetail(batchId).then(res => {
        const d = res.data || {}
        this.batch = d.batch || null
        this.combos = d.combos || []
        this.loading = false
      }).catch(() => {
        this.loading = false
      })
    },
    /** 已终止优先：终止后 status 仍是 1（已派发未完成） */
    stateLabel(row) {
      if (row.status === '0') {
        return '未派发'
      }
      if (row.closeFlag === '1') {
        return '已终止'
      }
      return row.status === '2' ? '已完成' : '已派发'
    },
    /** 状态排序码：与 stateLabel 三态一致，已终止排最后 */
    stateSortCode(row) {
      if (!row) {
        return null
      }
      if (row.status === '0') {
        return 0
      }
      if (row.closeFlag === '1') {
        return 3
      }
      return row.status === '2' ? 2 : 1
    },
    /** 状态列排序：按与展示一致的三态码值 */
    stateSort(a, b) {
      const va = this.stateSortCode(a)
      const vb = this.stateSortCode(b)
      if (va === null && vb === null) {
        return 0
      }
      if (va === null) {
        return 1
      }
      if (vb === null) {
        return -1
      }
      return va - vb
    },
    stateType(row) {
      if (row.status === '0') {
        return 'warning'
      }
      if (row.closeFlag === '1') {
        return 'danger'
      }
      return row.status === '2' ? 'info' : 'success'
    },
    /** 终止信息：人 + 时间 + 原因 */
    closeTip(row) {
      const who = row.closeByName || row.closeBy || ''
      const t = row.closeTime ? this.parseTime(row.closeTime, '{y}-{m}-{d} {h}:{i}') : ''
      const why = row.closeRemark ? '；原因：' + row.closeRemark : ''
      return '已终止' + (who ? '，' + who : '') + (t ? ' 于 ' + t : '') + why
    },
    /** 删除组合；已派发的后端会拒绝，按钮已置灰 */
    remove(row) {
      this.$modal.confirm('删除这个组合？').then(() => {
        return deleteCombo(row.comboId)
      }).then(() => {
        this.$modal.msgSuccess('已删除')
        this.load()
      }).catch(() => {})
    }
  }
}
</script>

<style scoped>
.combo-batch-page .page-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.combo-batch-page .page-title {
  font-size: 16px;
  font-weight: 600;
  color: #172B4D;
}

/* 批次概要：浅底，与下方表格区分 */
.combo-batch-page .batch-summary {
  padding: 10px 14px;
  margin-bottom: 12px;
  background: var(--table-expanded-bg, #eef2f8);
  border-radius: 6px;
}

.combo-batch-page .summary-label {
  font-size: 12px;
  color: #5E6C84;
  margin-bottom: 4px;
}

.combo-batch-page .summary-line {
  font-size: 13px;
  line-height: 20px;
  color: #172B4D;
  word-break: break-all;
}

.combo-batch-page .summary-meta {
  margin-top: 8px;
  font-size: 12px;
  color: #5E6C84;
}

.combo-batch-page .muted {
  color: #909399;
}

.combo-batch-page .member-line {
  font-size: 12px;
  line-height: 20px;
  color: #172B4D;
  word-break: break-all;
}

.combo-batch-page .member-seq {
  display: inline-block;
  width: 18px;
  height: 18px;
  line-height: 18px;
  margin-right: 6px;
  text-align: center;
  font-size: 11px;
  color: #fff;
  background: #b88230;
  border-radius: 50%;
}

.combo-batch-page .empty-tip {
  padding: 12px 0;
  color: #909399;
  font-size: 13px;
}
</style>
