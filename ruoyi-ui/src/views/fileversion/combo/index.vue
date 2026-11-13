<template>
  <div class="app-container combo-page">

    <!-- 要素配置 -->
    <div class="block-head">
      <span class="block-title">组合要素</span>
      <el-button v-hasPermi="['system:file:combo:edit']" size="mini" type="primary"
        icon="el-icon-plus" @click="openElem">新增要素</el-button>
    </div>
    <el-table v-loading="elemLoading" :data="elems" size="small" border
      :default-sort="{ prop: 'elemSeq', order: 'ascending' }">
      <el-table-column label="顺序" prop="elemSeq" width="70" align="center" sortable />
      <el-table-column label="要素名称" prop="elemName" min-width="180" show-overflow-tooltip sortable />
      <el-table-column label="必选" prop="required" width="80" align="center" sortable
        :sort-method="elemRequiredSort">
        <template slot-scope="scope">{{ scope.row.required === '1' ? '是' : '否' }}</template>
      </el-table-column>
      <el-table-column label="状态" prop="status" width="80" align="center" sortable
        :sort-method="elemStatusSort">
        <template slot-scope="scope">
          <el-tag :type="scope.row.status === '0' ? 'success' : 'info'" size="mini" effect="plain">
            {{ scope.row.status === '0' ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="190" align="center">
        <template slot-scope="scope">
          <el-button v-hasPermi="['system:file:combo:edit']" size="mini" type="text"
            @click="openElem(scope.row)">编辑</el-button>
          <el-button v-if="scope.row.status === '0'" v-hasPermi="['system:file:combo:edit']"
            size="mini" type="text" @click="toggleElem(scope.row, 'disable')">停用</el-button>
          <el-button v-else v-hasPermi="['system:file:combo:edit']"
            size="mini" type="text" @click="toggleElem(scope.row, 'enable')">启用</el-button>
          <el-button v-hasPermi="['system:file:combo:edit']" size="mini" type="text"
            class="danger-text" @click="removeElem(scope.row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div v-if="!elemLoading && !elems.length" class="empty-tip">还没有配置要素</div>

    <!-- 按要素选表：「组合」紧跟标题右侧，尺寸放大，作为本页主操作 -->
    <div class="block-head block-head-left">
      <span class="block-title">按要素选表</span>
      <el-button v-hasPermi="['system:file:combo:edit']" type="primary"
        class="generate-btn" :loading="generating" @click="generate">组合</el-button>
    </div>
    <div v-if="!activeElems.length" class="empty-tip">启用中的要素不足 2 个，无法生成组合</div>
    <div v-for="e in activeElems" :key="e.elemId" class="seat-row">
      <span class="seat-name">{{ e.elemName }}<i v-if="e.required === '1'" class="req">*</i></span>
      <el-select v-model="seatSel[e.elemSeq]" multiple filterable remote clearable
        :remote-method="searchCand" :loading="candLoading" placeholder="选择需求表" class="seat-select">
        <el-option v-for="f in candList" :key="f.fileId" :label="f.fileName" :value="f.fileId">
          <span class="opt-name">{{ f.fileName }}</span>
          <span class="opt-code">{{ f.reqCode }}</span>
        </el-option>
      </el-select>
      <span class="seat-count">已选 {{ (seatSel[e.elemSeq] || []).length }}</span>
    </div>

    <!-- 历史组合：按「批次」展示，一次生成动作为一行 -->
    <div class="block-head">
      <span class="block-title">历史组合</span>
    </div>
    <el-form :inline="true" size="small" class="combo-search">
      <el-form-item label="要素">
        <el-input v-model="query.keyword" placeholder="要素名 / 成员名片段" clearable
          style="width: 220px" @keyup.enter.native="getList" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" size="small" @click="getList">搜索</el-button>
        <el-button size="small" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <el-table ref="historyTable" v-loading="listLoading" :data="list" size="small" border
      :height="historyTableH">
      <el-table-column label="组合成员" min-width="420">
        <template slot-scope="scope">
          <!-- 一次生成时各要素各选了哪些表，一行一个要素 -->
          <div v-for="(ln, idx) in splitSnapshot(scope.row.elemSnapshot)" :key="idx" class="member-line">
            {{ ln }}
          </div>
          <span v-if="!scope.row.elemSnapshot">--</span>
        </template>
      </el-table-column>
      <el-table-column label="组合数" width="90" align="center">
        <template slot-scope="scope">{{ scope.row.comboCount || 0 }}</template>
      </el-table-column>
      <el-table-column label="创建人" width="110" align="center">
        <template slot-scope="scope">{{ scope.row.createBy || '--' }}</template>
      </el-table-column>
      <el-table-column label="创建时间" width="160" align="center">
        <template slot-scope="scope">
          {{ parseTime(scope.row.createTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
        </template>
      </el-table-column>
      <el-table-column label="操作" width="110" align="center">
        <template slot-scope="scope">
          <el-button size="mini" type="text" icon="el-icon-view"
            @click="openBatch(scope.row)">查看详情</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div v-if="!listLoading && !list.length" class="empty-tip">还没有组合</div>
    <div v-else-if="loadingMore" class="empty-tip">加载中…</div>

    <!-- 要素编辑 -->
    <el-dialog custom-class="app-dialog" :title="elemForm.elemId ? '编辑要素' : '新增要素'"
      :visible.sync="elemVisible" append-to-body :close-on-click-modal="false">
      <el-form label-width="90px">
        <el-form-item label="要素名称" required>
          <el-input v-model="elemForm.elemName" maxlength="64" placeholder="如 项目需求表 / 生产规范" />
        </el-form-item>
        <el-form-item label="必选">
          <el-switch v-model="elemForm.required" active-value="1" inactive-value="0" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="elemSaving" @click="saveElem">确定</el-button>
        <el-button @click="elemVisible = false">取消</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import {
  listComboElem, saveComboElem, disableComboElem, enableComboElem, deleteComboElem,
  listComboCandidates, generateCombo, listComboBatch
} from '@/api/fileversion/combo'

/* 历史组合表：表头 48px + 10 行数据（行高与当前一致，约 65px），超出部分表体滚 */
const HISTORY_ROW_H = 65
const HISTORY_TABLE_H = 48 + HISTORY_ROW_H * 10

export default {
  name: 'ReqCombo',
  data() {
    return {
      elems: [],
      elemLoading: false,
      elemVisible: false,
      elemSaving: false,
      elemForm: { elemId: null, elemName: '', required: '1' },

      seatSel: {},
      candList: [],
      candLoading: false,
      generating: false,

      list: [],
      listLoading: false,
      loadingMore: false,
      // 滚动加载到末页后置 true，不再继续请求
      noMore: false,
      total: 0,
      historyTableH: HISTORY_TABLE_H,
      // 历史表改按批次展示：一次「生成组合」一行
      query: { pageNum: 1, pageSize: 10, keyword: null }
    }
  },
  computed: {
    activeElems() {
      return this.elems.filter(e => e.status === '0')
    }
  },
  mounted() {
    this.bindHistoryScroll()
  },
  beforeDestroy() {
    this.unbindHistoryScroll()
  },
  created() {
    this.getElems()
    this.getList()
    this.searchCand('')
  },
  methods: {
    getElems() {
      this.elemLoading = true
      listComboElem({}).then(res => {
        this.elems = res.data || []
        this.elemLoading = false
      }).catch(() => {
        this.elemLoading = false
      })
    },
    /** 码值比较：空值排末尾，其余按数值升序 */
    compareCode(va, vb) {
      const blank = v => v === null || v === undefined || v === ''
      if (blank(va) && blank(vb)) {
        return 0
      }
      if (blank(va)) {
        return 1
      }
      if (blank(vb)) {
        return -1
      }
      return Number(va) - Number(vb)
    },
    /** 必选按字典码值排（1=是，0=否） */
    elemRequiredSort(a, b) {
      return this.compareCode(a && a.required, b && b.required)
    },
    /** 状态按字典码值排（0=启用，1=停用） */
    elemStatusSort(a, b) {
      return this.compareCode(a && a.status, b && b.status)
    },
    openElem(row) {
      this.elemForm = row
        ? { elemId: row.elemId, elemName: row.elemName, required: row.required || '1' }
        : { elemId: null, elemName: '', required: '1' }
      this.elemVisible = true
    },
    saveElem() {
      if (!this.elemForm.elemName || !this.elemForm.elemName.trim()) {
        this.$message.warning('请填写要素名称')
        return
      }
      this.elemSaving = true
      saveComboElem(this.elemForm).then(() => {
        this.elemSaving = false
        this.elemVisible = false
        this.$modal.msgSuccess('已保存')
        this.getElems()
      }).catch(() => {
        this.elemSaving = false
      })
    },
    /** 启用 / 停用：只改状态，不动槽位与已有组合 */
    toggleElem(row, action) {
      const verb = action === 'enable' ? '启用' : '停用'
      this.$modal.confirm(verb + '要素「' + row.elemName + '」？').then(() => {
        return action === 'enable' ? enableComboElem(row.elemId) : disableComboElem(row.elemId)
      }).then(() => {
        this.$modal.msgSuccess('已' + verb)
        this.getElems()
      }).catch(() => {})
    },
    /** 删除要素；已被组合使用的槽位会被后端拒绝 */
    removeElem(row) {
      this.$modal.confirm('删除要素「' + row.elemName + '」？删除后不可恢复').then(() => {
        return deleteComboElem(row.elemId)
      }).then(() => {
        this.$modal.msgSuccess('已删除')
        this.getElems()
      }).catch(() => {})
    },
    searchCand(keyword) {
      this.candLoading = true
      listComboCandidates(keyword || '').then(res => {
        this.candList = res.data || []
        this.candLoading = false
      }).catch(() => {
        this.candLoading = false
      })
    },
    generate() {
      const seats = []
      for (const e of this.activeElems) {
        const fileIds = this.seatSel[e.elemSeq] || []
        if (!fileIds.length && e.required === '1') {
          this.$message.warning('要素「' + e.elemName + '」未选表')
          return
        }
        if (fileIds.length) {
          seats.push({ elemSeq: e.elemSeq, fileIds: fileIds })
        }
      }
      if (seats.length < 2) {
        this.$message.warning('至少两个要素要选表')
        return
      }
      this.generating = true
      generateCombo({ seats: seats }).then(res => {
        this.generating = false
        this.$modal.msgSuccess('新增 ' + (res.created || 0) + ' 个，跳过 ' + (res.skipped || 0) + ' 个')
        this.getList()
        this.searchCand('')
      }).catch(() => {
        this.generating = false
      })
    },
    getList() {
      this.listLoading = true
      this.query.pageNum = 1
      this.noMore = false
      listComboBatch(this.query).then(res => {
        this.list = res.rows || []
        this.total = res.total || 0
        this.noMore = this.list.length >= this.total
        this.listLoading = false
      }).catch(() => {
        this.listLoading = false
      })
    },
    /** 滚到底自动拼接下一页；失败就停，避免反复报错 */
    loadMoreList() {
      this.loadingMore = true
      this.query.pageNum += 1
      listComboBatch(this.query).then(res => {
        const rows = res.rows || []
        // 翻页期间有新批次插入时，同一行可能出现在两页，按 batchId 去重
        const seen = {}
        this.list.forEach(r => { seen[r.batchId] = true })
        rows.forEach(r => { if (!seen[r.batchId]) { this.list.push(r) } })
        this.total = res.total || 0
        this.noMore = rows.length === 0 || this.list.length >= this.total
      }).catch(() => {
        this.noMore = true
      }).finally(() => {
        this.loadingMore = false
      })
    },
    /** el-table 不会抛滚动事件，直接给表体容器挂监听 */
    bindHistoryScroll() {
      const el = this.$refs.historyTable && this.$refs.historyTable.bodyWrapper
      if (!el) {
        return
      }
      this.onHistoryScroll = () => {
        if (this.listLoading || this.loadingMore || this.noMore) {
          return
        }
        // 距底不足两行时取下一页
        if (el.scrollHeight - el.scrollTop - el.clientHeight < HISTORY_ROW_H * 2) {
          this.loadMoreList()
        }
      }
      el.addEventListener('scroll', this.onHistoryScroll)
    },
    unbindHistoryScroll() {
      const el = this.$refs.historyTable && this.$refs.historyTable.bodyWrapper
      if (el && this.onHistoryScroll) {
        el.removeEventListener('scroll', this.onHistoryScroll)
      }
    },
    /** 要素快照按换行拆开：一行一个要素，直接逐行渲染 */
    splitSnapshot(text) {
      if (!text) {
        return []
      }
      return String(text).split('\n').filter(s => s && s.trim())
    },
    /** 跳批次详情页：该批次下全部具体组合 */
    openBatch(row) {
      this.$router.push({ path: '/combobatch', query: { batchId: row.batchId } })
    },
    resetQuery() {
      this.query = { pageNum: 1, pageSize: 10, keyword: null }
      this.getList()
    }
  }
}
</script>

<style scoped>
.combo-page .block-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 18px 0 10px;
}
.combo-page .block-head:first-child {
  margin-top: 0;
}
/* 「按要素选表」行：标题与按钮靠左相邻，不用 space-between 拉到两端 */
.combo-page .block-head.block-head-left {
  justify-content: flex-start;
  gap: 12px;
}
.combo-page .generate-btn {
  padding: 10px 28px;
  font-size: 14px;
  font-weight: 600;
}
.combo-page .block-title {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
}
.combo-page .empty-tip {
  padding: 10px 0;
  color: #909399;
  font-size: 13px;
}
.combo-page .seat-row {
  display: flex;
  align-items: center;
  margin-bottom: 10px;
}
.combo-page .seat-name {
  width: 160px;
  flex: 0 0 160px;
  font-size: 13px;
  color: #606266;
}
.combo-page .seat-name .req {
  color: #f56c6c;
  font-style: normal;
  margin-left: 2px;
}
.combo-page .seat-select {
  width: 520px;
}
.combo-page .seat-count {
  margin-left: 10px;
  font-size: 12px;
  color: #909399;
}
.combo-page .opt-name {
  float: left;
  max-width: 380px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.combo-page .opt-code {
  float: right;
  color: #909399;
  font-size: 12px;
  margin-left: 12px;
}
.combo-page .combo-search {
  margin-bottom: 4px;
}
.combo-page .member-line {
  line-height: 20px;
  font-size: 13px;
}
.combo-page .member-seq {
  display: inline-block;
  width: 18px;
  height: 18px;
  line-height: 18px;
  text-align: center;
  border-radius: 9px;
  background: #f0f2f5;
  color: #606266;
  font-size: 11px;
  margin-right: 6px;
}
.combo-page .pager {
  margin-top: 12px;
  text-align: right;
}
.combo-page .danger-text {
  color: #f56c6c;
}
</style>
