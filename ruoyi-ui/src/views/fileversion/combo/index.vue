<template>
  <div class="app-container combo-page">

    <!-- 要素配置 -->
    <div class="block-head">
      <span class="block-title">组合要素</span>
      <el-button v-hasPermi="['system:file:combo:edit']" size="mini" type="primary"
        icon="el-icon-plus" @click="openElem">新增要素</el-button>
    </div>
    <el-table v-loading="elemLoading" :data="elems" size="small" border>
      <el-table-column label="顺序" prop="elemSeq" width="70" align="center" />
      <el-table-column label="要素名称" prop="elemName" min-width="180" show-overflow-tooltip />
      <el-table-column label="必选" width="80" align="center">
        <template slot-scope="scope">{{ scope.row.required === '1' ? '是' : '否' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="80" align="center">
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

    <!-- 按要素选表 -->
    <div class="block-head">
      <span class="block-title">按要素选表</span>
      <el-button v-hasPermi="['system:file:combo:edit']" size="mini" type="primary"
        :loading="generating" @click="generate">组合</el-button>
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

    <!-- 历史组合 -->
    <div class="block-head">
      <span class="block-title">历史组合</span>
    </div>
    <el-form :inline="true" size="small" class="combo-search">
      <el-form-item label="组合">
        <el-input v-model="query.comboLabel" placeholder="成员名称片段" clearable style="width: 180px" />
      </el-form-item>
      <el-form-item label="工业化编号">
        <el-input v-model="query.industrialCode" placeholder="编号片段" clearable style="width: 150px" />
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="query.status" placeholder="全部" clearable style="width: 110px">
          <el-option label="未派发" value="0" />
          <el-option label="已派发" value="1" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" size="small" @click="getList">搜索</el-button>
        <el-button size="small" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="listLoading" :data="list" size="small" border>
      <el-table-column label="组合成员" min-width="320">
        <template slot-scope="scope">
          <div v-for="it in (scope.row.items || [])" :key="it.itemId" class="member-line">
            <span class="member-seq">{{ it.elemSeq }}</span>{{ it.fileName }}
          </div>
        </template>
      </el-table-column>
      <el-table-column label="成员数" width="80" align="center" prop="elemCount" />
      <el-table-column label="工业化编号" width="150" align="center">
        <template slot-scope="scope">{{ scope.row.industrialCode || '--' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="90" align="center">
        <template slot-scope="scope">
          <el-tag :type="scope.row.status === '1' ? 'success' : 'warning'" size="mini" effect="plain">
            {{ scope.row.status === '1' ? '已派发' : '未派发' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="创建人" width="110" align="center">
        <template slot-scope="scope">{{ scope.row.createBy || '--' }}</template>
      </el-table-column>
      <el-table-column label="创建时间" width="150" align="center">
        <template slot-scope="scope">{{ scope.row.createTime || '--' }}</template>
      </el-table-column>
      <el-table-column label="操作" width="110" align="center">
        <template slot-scope="scope">
          <el-button v-hasPermi="['system:file:combo:edit']" size="mini" type="text"
            :disabled="scope.row.status === '1'" @click="remove(scope.row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div v-if="!listLoading && !list.length" class="empty-tip">还没有组合</div>

    <el-pagination background class="pager" :current-page.sync="query.pageNum"
      :page-size.sync="query.pageSize" :page-sizes="[10, 20, 50]"
      layout="total, sizes, prev, pager, next" :total="total"
      @current-change="getList" @size-change="getList" />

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
  listComboCandidates, generateCombo, listCombo, deleteCombo
} from '@/api/fileversion/combo'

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
      total: 0,
      query: { pageNum: 1, pageSize: 10, comboLabel: null, industrialCode: null, status: null }
    }
  },
  computed: {
    activeElems() {
      return this.elems.filter(e => e.status === '0')
    }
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
      listCombo(this.query).then(res => {
        this.list = res.rows || []
        this.total = res.total || 0
        this.listLoading = false
      }).catch(() => {
        this.listLoading = false
      })
    },
    resetQuery() {
      this.query = { pageNum: 1, pageSize: 10, comboLabel: null, industrialCode: null, status: null }
      this.getList()
    },
    remove(row) {
      this.$modal.confirm('删除这个组合？').then(() => {
        return deleteCombo(row.comboId)
      }).then(() => {
        this.$modal.msgSuccess('已删除')
        this.getList()
      }).catch(() => {})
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
