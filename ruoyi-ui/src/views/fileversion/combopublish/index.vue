<template>
  <div class="app-container combo-publish">
    <!-- 工业化组按组合派发：数据组/系统组置灰且不勾选，工业化组固定勾选 -->
    <el-form size="small" :inline="true" label-width="80px">
      <el-form-item label="派发去向">
        <!-- 本页只做组合派发：固定只能选工业化组，另两组置灰且不选 -->
        <el-checkbox-group v-model="displayGroups" disabled>
          <el-checkbox label="data">数据组</el-checkbox>
          <el-checkbox label="system">系统组</el-checkbox>
          <el-checkbox label="industrial">工业化组</el-checkbox>
        </el-checkbox-group>
      </el-form-item>
      <el-form-item label="组合">
        <el-input v-model="keyword" placeholder="组合名称 / 成员文件名 / 工业化编号"
          clearable style="width: 300px" @keyup.enter.native="loadList" @clear="loadList" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" size="mini" @click="loadList">搜索</el-button>
        <el-button icon="el-icon-check" size="mini" :disabled="!selectableCount"
          @click="selectAllFiltered">全选当前结果</el-button>
        <el-button icon="el-icon-refresh" size="mini" @click="clearSelection">清空选择</el-button>
      </el-form-item>
    </el-form>

    <el-form size="small" label-width="80px">
      <el-form-item label="派发说明">
        <el-input v-model="remark" type="textarea" :rows="2" maxlength="1000" placeholder="可选"
          style="width: 480px" />
      </el-form-item>
    </el-form>

    <el-table ref="table" v-loading="loading" :data="list" size="small" border
      @selection-change="onSelectionChange">
      <el-table-column type="selection" width="45" :selectable="isSelectable" />
      <el-table-column label="组合名称" prop="comboLabel" min-width="260" show-overflow-tooltip />
      <el-table-column label="成员数" prop="elemCount" width="80" align="center" />
      <el-table-column label="工业化编号" prop="industrialCode" width="130" show-overflow-tooltip>
        <template slot-scope="scope">{{ scope.row.industrialCode || '--' }}</template>
      </el-table-column>
      <el-table-column label="是否可派" width="110" align="center">
        <template slot-scope="scope">
          <el-tag v-if="scope.row.dispatchable" type="success" size="mini">可派</el-tag>
          <el-tag v-else type="danger" size="mini">不可派</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="说明" prop="blockedReason" min-width="200" show-overflow-tooltip>
        <template slot-scope="scope">{{ scope.row.blockedReason || '--' }}</template>
      </el-table-column>
    </el-table>

    <div class="publish-footer">
      <span class="selected-tip">已选 {{ selected.length }} 个组合</span>
      <el-button type="primary" size="small" :loading="submitting" :disabled="!selected.length"
        @click="submit">派发到工业化组</el-button>
      <el-button size="small" @click="goBack">返回</el-button>
    </div>
  </div>
</template>

<script>
import { listDispatchableCombo, assignComboBatch } from '@/api/fileversion/combo'

export default {
  name: 'ComboPublish',
  data() {
    return {
      loading: false,
      submitting: false,
      // 本页固定只派工业化组，另两组置灰不选
      displayGroups: ['industrial'],
      keyword: '',
      remark: '',
      list: [],
      selected: []
    }
  },
  computed: {
    selectableCount() {
      return (this.list || []).filter(r => r.dispatchable).length
    }
  },
  created() {
    this.loadList()
  },
  methods: {
    loadList() {
      this.loading = true
      listDispatchableCombo(this.keyword).then(res => {
        this.list = Array.isArray(res.data) ? res.data : []
        this.selected = []
      }).catch(() => {
        this.list = []
      }).finally(() => {
        this.loading = false
      })
    },
    isSelectable(row) {
      return !!row.dispatchable
    },
    onSelectionChange(rows) {
      this.selected = rows || []
    },
    /** 只勾当前筛选结果里可派的，不可派的不进选择 */
    selectAllFiltered() {
      const table = this.$refs.table
      if (!table) {
        return
      }
      table.clearSelection()
      this.list.filter(r => r.dispatchable).forEach(r => table.toggleRowSelection(r, true))
    },
    clearSelection() {
      const table = this.$refs.table
      if (table) {
        table.clearSelection()
      }
      this.selected = []
    },
    submit() {
      const ids = this.selected.map(r => r.comboId)
      if (!ids.length) {
        this.$message.warning('请先选择组合')
        return
      }
      this.submitting = true
      assignComboBatch(ids, this.remark).then(res => {
        const data = (res && res.data) || {}
        const total = data.total || ids.length
        const ok = data.successCount || 0
        if (ok === total) {
          this.$modal.msgSuccess(`已派发 ${ok} 个组合`)
        } else {
          this.$message.warning(`已派发 ${ok} 个，${total - ok} 个失败`)
        }
        this.loadList()
      }).catch(() => {}).finally(() => {
        this.submitting = false
      })
    },
    goBack() {
      this.$router.back()
    }
  }
}
</script>

<style scoped>
.combo-publish .publish-footer {
  margin-top: 16px;
  display: flex;
  align-items: center;
  gap: 12px;
}

.combo-publish .selected-tip {
  color: #606266;
  font-size: 13px;
}
</style>
