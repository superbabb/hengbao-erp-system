<template>
  <div class="app-container ind-module-page">

    <el-form :inline="true" size="small" class="ind-search">
      <el-form-item label="模块型号">
        <el-input v-model="query.moduleCode" placeholder="型号片段" clearable style="width: 180px" />
      </el-form-item>
      <el-form-item label="名称">
        <el-input v-model="query.moduleName" placeholder="显示名" clearable style="width: 160px" />
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="query.status" placeholder="全部" clearable style="width: 110px">
          <el-option label="启用" value="0" />
          <el-option label="停用" value="1" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" @click="handleQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" @click="resetQuery">重置</el-button>
        <el-button v-hasPermi="['system:ind:module:add']" type="success"
          icon="el-icon-plus" @click="openAdd">新增模块</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="list" size="small" border @sort-change="onSortChange">
      <el-table-column label="模块型号" prop="moduleCode" min-width="240" show-overflow-tooltip sortable="custom" />
      <el-table-column label="名称" prop="moduleName" min-width="200" show-overflow-tooltip sortable="custom" />
      <el-table-column label="状态" prop="status" width="90" align="center" sortable="custom">
        <template slot-scope="scope">
          <el-tag v-if="scope.row.status === '0'" size="mini" type="success" effect="plain">启用</el-tag>
          <el-tag v-else size="mini" type="info" effect="plain">停用</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="排序" prop="sortNo" width="80" align="center" sortable="custom" />
      <el-table-column label="备注" prop="remark" min-width="180" show-overflow-tooltip />
      <el-table-column label="操作" width="140" align="center" fixed="right">
        <template slot-scope="scope">
          <el-button v-hasPermi="['system:ind:module:edit']" size="mini" type="text"
            @click="openEdit(scope.row)">编辑</el-button>
          <el-button v-hasPermi="['system:ind:module:remove']" size="mini" type="text"
            class="danger-text" @click="remove(scope.row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div v-if="!loading && !list.length" class="empty-tip">没有匹配的模块</div>

    <el-pagination background class="pager" :current-page.sync="query.pageNum"
      :page-size.sync="query.pageSize" :page-sizes="[20, 50, 100]"
      layout="total, sizes, prev, pager, next, jumper" :total="total"
      @current-change="getList" @size-change="getList" />

    <el-dialog custom-class="app-dialog" :title="form.moduleId ? '编辑模块' : '新增模块'"
      :visible.sync="formVisible" append-to-body :close-on-click-modal="false">
      <el-form :model="form" label-width="100px" size="small">
        <el-form-item label="模块型号" required>
          <el-input v-model="form.moduleCode" maxlength="100" placeholder="例 CIU9872B-01PLUS-V0293" />
        </el-form-item>
        <el-form-item label="名称">
          <el-input v-model="form.moduleName" maxlength="200" placeholder="留空则与型号相同" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio label="0">启用</el-radio>
            <el-radio label="1">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sortNo" :min="0" :max="99999" controls-position="right" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="saving" @click="save">确定</el-button>
        <el-button @click="formVisible = false">取消</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import {
  listIndModule, addIndModule, updateIndModule, deleteIndModule
} from '@/api/fileversion/indmodule'

import { applyTableSort } from '@/utils/fileversion/tableSort'

/** 可排序列：该 SQL 无表别名，直接写列名 */
const SORT_COLS = {
  moduleCode: 'module_code',
  moduleName: 'module_name',
  status: 'status',
  sortNo: 'sort_no'
}

export default {
  name: 'IndModule',
  data() {
    return {
      loading: false,
      list: [],
      total: 0,
      query: {
        pageNum: 1, pageSize: 20,
        moduleCode: null, moduleName: null, status: null
      },

      formVisible: false,
      saving: false,
      form: {}
    }
  },
  created() {
    this.getList()
  },
  methods: {
    getList() {
      this.loading = true
      listIndModule(this.query).then(res => {
        this.list = res.rows || []
        this.total = res.total || 0
        this.loading = false
      }).catch(() => {
        this.loading = false
      })
    },
    handleQuery() {
      this.query.pageNum = 1
      this.getList()
    },
    /** 表头排序：写进 query，取消时回落 sort_no asc */
    onSortChange(sort) {
      applyTableSort(this.query, sort, SORT_COLS)
      this.getList()
    },
    resetQuery() {
      this.query = {
        pageNum: 1, pageSize: 20,
        moduleCode: null, moduleName: null, status: null,
        /* 重置只清筛选，表头排序保持 —— 否则箭头指向与实际排序会脱节 */
        orderByColumn: this.query.orderByColumn,
        isAsc: this.query.isAsc
      }
      this.getList()
    },

    openAdd() {
      this.form = { moduleCode: '', moduleName: '', status: '0', sortNo: 0, remark: '' }
      this.formVisible = true
    },
    openEdit(row) {
      this.form = Object.assign({}, row)
      this.formVisible = true
    },
    save() {
      if (!this.form.moduleCode || !this.form.moduleCode.trim()) {
        this.$message.warning('请填写模块型号')
        return
      }
      const req = this.form.moduleId ? updateIndModule(this.form) : addIndModule(this.form)
      this.saving = true
      req.then(() => {
        this.saving = false
        this.formVisible = false
        this.$modal.msgSuccess('已保存')
        this.getList()
      }).catch(() => {
        this.saving = false
      })
    },
    remove(row) {
      this.$modal.confirm('删除模块「' + row.moduleCode + '」？').then(() => {
        return deleteIndModule(row.moduleId)
      }).then(() => {
        this.$modal.msgSuccess('已删除')
        this.getList()
      }).catch(() => {})
    }
  }
}
</script>

<style scoped>
.ind-module-page .ind-search {
  margin-bottom: 4px;
}
.ind-module-page .empty-tip {
  padding: 14px 0;
  color: #909399;
  font-size: 13px;
}
.ind-module-page .danger-text {
  color: #f56c6c;
}
.ind-module-page .pager {
  margin-top: 12px;
  text-align: right;
}
</style>
