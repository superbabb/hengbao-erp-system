<template>
  <div>
    <!-- 临时派单入口 -->
    <div style="margin-bottom:10px">
      <el-button type="warning" plain size="small" icon="el-icon-plus"
        @click="$emit('open-temp')">临时派单</el-button>
      <!-- 无需求表建任务：仅系统组派发人员使用 -->
      <el-button v-if="!isIndustrialDispatcher" type="info" plain size="small" icon="el-icon-document-add"
        @click="$emit('open-no-req')">无需求表建任务</el-button>
    </div>

    <!-- 系统组：一行 = 一个任务 -->
    <el-table v-if="systemRows.length" v-loading="loading" :data="systemRows" size="small" border
      :key="'rework-sys'">
      <el-table-column label="任务名称" prop="projectName" min-width="260" show-overflow-tooltip
        sortable :sort-method="sortByTaskName">
        <template slot-scope="scope">
          {{ scope.row.projectName || scope.row.fileName || scope.row.taskNo || '--' }}
        </template>
      </el-table-column>
      <el-table-column label="任务编号" prop="taskNo" width="150" align="center" sortable>
        <template slot-scope="scope">{{ scope.row.taskNo || '--' }}</template>
      </el-table-column>
      <el-table-column label="需求表数" prop="taskFileCount" width="100" align="center" sortable>
        <template slot-scope="scope">
          {{ scope.row.taskFileCount == null ? '--' : scope.row.taskFileCount }}
        </template>
      </el-table-column>
      <el-table-column label="当前开发人员" prop="devUserName" width="160" align="center" sortable>
        <template slot-scope="scope">
          {{ scope.row.devUserNickName || scope.row.devUserName || '--' }}
        </template>
      </el-table-column>
      <el-table-column label="操作" width="110" align="center" fixed="right">
        <template slot-scope="scope">
          <el-button size="mini" type="danger" plain
            @click="$emit('rework', scope.row)">返工</el-button>
        </template>
      </el-table-column>
    </el-table>

    <!-- 工业化组：拆成「工单任务」与「需求表任务」两段 -->
    <template v-if="isIndustrialDispatcher || industrialRows.length">
      <div class="rework-toolbar">
        <el-input v-model="keyword" size="small" clearable
          placeholder="搜索工业化编号 / 芯片型号 / 需求表 / 任务编号"
          prefix-icon="el-icon-search" style="width:320px" />
        <span class="rework-stat">
          工单 {{ filteredOrderRows.length }} 条 · 需求表 {{ filteredFileRows.length }} 条
        </span>
      </div>

      <!-- 上：工单的任务（已绑工业化单，三要素齐全） -->
      <div class="rework-section-title">工单的任务</div>
      <el-table ref="orderTable" v-loading="loading" :data="visibleOrderRows" size="small" border
        :key="'rework-ind-order'" max-height="300"
        @sort-change="onOrderSortChange">
        <el-table-column label="工业化编号" prop="industrialCode" width="150" align="center"
          show-overflow-tooltip sortable="custom">
          <template slot-scope="scope">{{ scope.row.industrialCode || '--' }}</template>
        </el-table-column>
        <el-table-column label="需求表" prop="fileNames" min-width="240" show-overflow-tooltip
          sortable="custom">
          <template slot-scope="scope">
            {{ scope.row.fileNames || scope.row.fileName || '--' }}
          </template>
        </el-table-column>
        <el-table-column label="芯片类型" prop="chipModel" width="170" show-overflow-tooltip
          sortable="custom">
          <template slot-scope="scope">{{ scope.row.chipModel || '--' }}</template>
        </el-table-column>
        <el-table-column label="数据类型" prop="dataType" width="110" align="center"
          sortable="custom">
          <template slot-scope="scope">
            <el-tag v-if="scope.row.dataType" size="mini" effect="plain">{{ scope.row.dataType }}</el-tag>
            <span v-else class="empty-text">--</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" align="center" fixed="right">
          <template slot-scope="scope">
            <el-button size="mini" type="danger" plain
              @click="$emit('rework', scope.row)">返工</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="!filteredOrderRows.length" class="empty-tip">没有匹配的工单任务</div>
      <div v-else-if="visibleOrderRows.length < filteredOrderRows.length" class="load-more-tip"
        @click="loadMoreOrder">下拉或点击加载更多（{{ visibleOrderRows.length }} / {{ filteredOrderRows.length }}）</div>

      <!-- 下：需求表的任务（旧方式直挂，无工业化单） -->
      <div class="rework-section-title">需求表的任务</div>
      <el-table ref="fileTable" v-loading="loading" :data="visibleFileRows" size="small" border
        :key="'rework-ind-file'" max-height="300"
        @sort-change="onFileSortChange">
        <el-table-column label="需求表" prop="fileNames" min-width="300" show-overflow-tooltip
          sortable="custom">
          <template slot-scope="scope">
            {{ scope.row.fileNames || scope.row.fileName || '--' }}
          </template>
        </el-table-column>
        <el-table-column label="任务编号" prop="taskNo" width="150" align="center"
          sortable="custom">
          <template slot-scope="scope">{{ scope.row.taskNo || '--' }}</template>
        </el-table-column>
        <el-table-column label="当前开发人员" prop="devUserName" width="150" align="center"
          sortable="custom">
          <template slot-scope="scope">
            {{ scope.row.devUserNickName || scope.row.devUserName || '--' }}
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" align="center" fixed="right">
          <template slot-scope="scope">
            <el-button size="mini" type="danger" plain
              @click="$emit('rework', scope.row)">返工</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="!filteredFileRows.length" class="empty-tip">没有匹配的需求表任务</div>
      <div v-else-if="visibleFileRows.length < filteredFileRows.length" class="load-more-tip"
        @click="loadMoreFile">下拉或点击加载更多（{{ visibleFileRows.length }} / {{ filteredFileRows.length }}）</div>
    </template>

    <div v-if="!loading && !systemRows.length && !industrialRows.length" class="empty-tip">
      当前没有可返工的任务
    </div>
  </div>
</template>

<script>
/**
 * 返工（临时派单）面板。
 * 系统组按任务列出；工业化组拆成「工单的任务」与「需求表的任务」两段，
 * 前者展示工业化编号 / 需求表 / 芯片类型 / 数据类型。
 */
const PAGE_SIZE = 20

export default {
  name: 'ReworkPanel',
  props: {
    loading: {
      type: Boolean,
      default: false
    },
    systemRows: {
      type: Array,
      default: () => []
    },
    industrialRows: {
      type: Array,
      default: () => []
    },
    /** 工业化组派发人员不显示「无需求表建任务」 */
    isIndustrialDispatcher: {
      type: Boolean,
      default: false
    }
  },
  data() {
    return {
      keyword: '',
      orderLimit: PAGE_SIZE,
      fileLimit: PAGE_SIZE,
      orderSort: { prop: null, order: null },
      fileSort: { prop: null, order: null }
    }
  },
  computed: {
    /** 有工业化单号的是工单任务，其余是旧方式直挂需求表 */
    orderRows() {
      return this.industrialRows.filter(r => !!r.industrialCode)
    },
    fileRows() {
      return this.industrialRows.filter(r => !r.industrialCode)
    },
    filteredOrderRows() {
      return this.applyFilter(this.orderRows)
    },
    filteredFileRows() {
      return this.applyFilter(this.fileRows)
    },
    visibleOrderRows() {
      return this.sortRows(this.filteredOrderRows, this.orderSort).slice(0, this.orderLimit)
    },
    visibleFileRows() {
      return this.sortRows(this.filteredFileRows, this.fileSort).slice(0, this.fileLimit)
    }
  },
  watch: {
    keyword() {
      // 换关键词后从头展示，避免残留旧的展开深度
      this.orderLimit = PAGE_SIZE
      this.fileLimit = PAGE_SIZE
    },
    visibleOrderRows() {
      this.bindScroll()
    },
    visibleFileRows() {
      this.bindScroll()
    }
  },
  mounted() {
    this.bindScroll()
  },
  beforeDestroy() {
    this.unbindScroll()
  },
  methods: {
    /** 表格体滚动到底部时继续加载；重复绑定前先解绑 */
    bindScroll() {
      this.$nextTick(() => {
        const pairs = [
          [this.$refs.orderTable, this.onOrderScroll],
          [this.$refs.fileTable, this.onFileScroll]
        ]
        for (const [t, fn] of pairs) {
          const w = t && t.bodyWrapper
          if (!w || w.__bound === fn) {
            continue
          }
          if (w.__bound) {
            w.removeEventListener('scroll', w.__bound)
          }
          w.addEventListener('scroll', fn)
          w.__bound = fn
        }
      })
    },
    unbindScroll() {
      for (const ref of ['orderTable', 'fileTable']) {
        const t = this.$refs[ref]
        const w = t && t.bodyWrapper
        if (w && w.__bound) {
          w.removeEventListener('scroll', w.__bound)
          w.__bound = null
        }
      }
    },
    /** 滚动到底附近（24px）就接着加载 */
    nearBottom(e) {
      const el = e.target
      return el.scrollHeight - el.scrollTop - el.clientHeight < 24
    },
    onOrderScroll(e) {
      if (this.nearBottom(e) && this.visibleOrderRows.length < this.filteredOrderRows.length) {
        this.loadMoreOrder()
      }
    },
    onFileScroll(e) {
      if (this.nearBottom(e) && this.visibleFileRows.length < this.filteredFileRows.length) {
        this.loadMoreFile()
      }
    },
    applyFilter(rows) {
      const k = (this.keyword || '').trim().toLowerCase()
      if (!k) {
        return rows
      }
      return rows.filter(r => {
        const text = [
          r.industrialCode, r.chipModel, r.dataType,
          r.fileNames, r.fileName, r.taskNo,
          r.devUserNickName, r.devUserName
        ].filter(Boolean).join(' ').toLowerCase()
        return text.indexOf(k) >= 0
      })
    },
    /** 只处理本组件认得的列，其余列保持原顺序 */
    sortRows(rows, sort) {
      const prop = sort && sort.prop
      const order = sort && sort.order
      if (!prop || !order) {
        return rows
      }
      const dir = order === 'ascending' ? 1 : -1
      return rows.slice().sort((a, b) => {
        const va = a[prop] || ''
        const vb = b[prop] || ''
        return String(va).localeCompare(String(vb), 'zh-CN') * dir
      })
    },
    onOrderSortChange(sort) {
      this.orderSort = sort || { prop: null, order: null }
      this.orderLimit = PAGE_SIZE
    },
    onFileSortChange(sort) {
      this.fileSort = sort || { prop: null, order: null }
      this.fileLimit = PAGE_SIZE
    },
    loadMoreOrder() {
      this.orderLimit += PAGE_SIZE
    },
    loadMoreFile() {
      this.fileLimit += PAGE_SIZE
    },
    /** 任务名称按 projectName / fileName / taskNo 取值排序 */
    sortByTaskName(a, b) {
      const va = a.projectName || a.fileName || a.taskNo || ''
      const vb = b.projectName || b.fileName || b.taskNo || ''
      return String(va).localeCompare(String(vb), 'zh-CN')
    }
  }
}
</script>

<style scoped>
.rework-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 14px 0 10px;
}

.rework-stat {
  color: #909399;
  font-size: 12px;
}

.rework-section-title {
  margin: 12px 0 6px;
  font-size: 13px;
  font-weight: 600;
  color: #172b4d;
}

.load-more-tip {
  padding: 8px 0;
  text-align: center;
  font-size: 12px;
  color: #409eff;
  cursor: pointer;
  user-select: none;
}

.load-more-tip:hover {
  color: #66b1ff;
}

.empty-text {
  color: #c0c4cc;
}

.empty-tip {
  padding: 12px 0;
  color: #909399;
  font-size: 13px;
}
</style>
