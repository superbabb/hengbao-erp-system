<template>
  <div class="app-container ind-param-page">

    <!-- 搜索区：只保留 5 个业务列相关的条件 -->
    <el-form :inline="true" size="small" class="ind-search">
      <el-form-item label="工业化编号">
        <el-input v-model="query.industrialCode" placeholder="编号片段" clearable style="width: 150px" />
      </el-form-item>
      <el-form-item label="芯片型号">
        <el-input v-model="query.chipModel" placeholder="芯片型号" clearable style="width: 140px" />
      </el-form-item>
      <el-form-item label="需求表">
        <el-input v-model="query.reqFileName" placeholder="需求表名称" clearable style="width: 160px" />
      </el-form-item>
      <el-form-item label="数据类型">
        <el-select v-model="query.dataType" placeholder="全部" clearable style="width: 110px">
          <el-option label="正式数据" value="正式数据" />
          <el-option label="测试数据" value="测试数据" />
          <el-option label="无数据" value="无数据" />
        </el-select>
      </el-form-item>
      <el-form-item label="匹配状态">
        <el-select v-model="matchState" placeholder="全部" clearable style="width: 110px">
          <el-option label="未匹配" value="unmatched" />
          <el-option label="已匹配" value="matched" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-checkbox v-model="onlyWarn">仅有告警</el-checkbox>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" @click="handleQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" @click="resetQuery">重置</el-button>
        <el-button v-hasPermi="['system:ind:param:import']" type="success"
          icon="el-icon-upload2" @click="openImport">导入参数总表</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="list" size="small" border @sort-change="onSortChange">
      <el-table-column label="工业化编号" prop="industrialCode" width="150" align="center" sortable="custom">
        <template slot-scope="scope">{{ scope.row.industrialCode || '--' }}</template>
      </el-table-column>
      <el-table-column label="芯片型号" prop="chipModel" min-width="160" show-overflow-tooltip sortable="custom" />
      <el-table-column label="数据类型" prop="dataType" width="100" align="center" sortable="custom" />
      <el-table-column label="项目需求表名称" prop="reqFileName" min-width="260" show-overflow-tooltip sortable="custom">
        <template slot-scope="scope">{{ scope.row.reqFileName || '--' }}</template>
      </el-table-column>
      <el-table-column label="生产规范名称" prop="specName" min-width="220" show-overflow-tooltip sortable="custom">
        <template slot-scope="scope">
          <span v-if="scope.row.specName">{{ scope.row.specName }}</span>
          <span v-else class="muted">--</span>
        </template>
      </el-table-column>
      <el-table-column label="匹配状态" width="100" align="center">
        <template slot-scope="scope">
          <el-tag v-if="scope.row.specName" size="mini" type="success" effect="plain">已匹配</el-tag>
          <el-tag v-else size="mini" type="info" effect="plain">未匹配</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="告警" width="80" align="center">
        <template slot-scope="scope">
          <el-tooltip v-if="scope.row.importWarn" :content="scope.row.importWarn" placement="top">
            <el-tag size="mini" type="warning" effect="plain">有</el-tag>
          </el-tooltip>
          <span v-else class="muted">--</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="150" align="center" fixed="right">
        <template slot-scope="scope">
          <el-button v-hasPermi="['system:ind:param:edit']" size="mini" type="text"
            @click="openEdit(scope.row)">编辑</el-button>
          <el-button size="mini" type="text" @click="openLogs(scope.row)">历史</el-button>
          <el-button v-hasPermi="['system:ind:param:edit']" size="mini" type="text"
            class="danger-text" @click="remove(scope.row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div v-if="!loading && !list.length" class="empty-tip">没有匹配的参数</div>

    <el-pagination background class="pager" :current-page.sync="query.pageNum"
      :page-size.sync="query.pageSize" :page-sizes="[20, 50, 100]"
      layout="total, sizes, prev, pager, next, jumper" :total="total"
      @current-change="getList" @size-change="getList" />

    <!-- 导入弹窗 -->
    <el-dialog custom-class="app-dialog" title="导入参数总表" :visible.sync="importVisible"
      append-to-body :close-on-click-modal="false">
      <div class="import-step">
        <el-upload ref="upload" :auto-upload="false" :limit="1" accept=".xlsx,.xls"
          :on-change="onFileChange" :on-remove="onFileRemove" :file-list="fileList" drag>
          <i class="el-icon-upload"></i>
          <div class="el-upload__text">把 Excel 拖到这里，或<em>点击选择</em></div>
          <div class="el-upload__tip" slot="tip">
            只读取 5 列（芯片型号 / 数据类型 / 项目需求表名 / 生产规范名称 / 工业化编号），
            其余列忽略；缺少「工业化编号」列会拒绝导入
          </div>
        </el-upload>
      </div>

      <div v-if="previewLoading" class="preview-loading">正在解析…</div>

      <div v-if="preview" class="preview-box">
        <el-alert v-if="!preview.ok" type="error" :closable="false" show-icon
          :title="(preview.errors || []).join('；')" />
        <template v-else>
          <div class="preview-line">
            识别 <strong>{{ preview.totalRows }}</strong> 行数据，
            映射 <strong>{{ (preview.mappedColumns || []).length }}</strong> 列
          </div>
          <div v-if="preview.droppedRows > 0" class="preview-line warn">
            剔除 <strong>{{ preview.droppedRows }}</strong> 行（工业化编号为空），实际入库
            <strong>{{ preview.importableRows }}</strong> 行
          </div>
          <div v-if="(preview.ignoredColumns || []).length" class="preview-line muted">
            忽略列：{{ (preview.ignoredColumns || []).join('、') }}
          </div>
          <div v-if="warnText" class="preview-line warn">
            告警：{{ warnText }}
          </div>
          <el-table v-if="(preview.sample || []).length" :data="preview.sample" size="mini"
            border max-height="220" class="sample-table">
            <el-table-column label="编号" prop="industrialCode" width="140" />
            <el-table-column label="芯片" prop="chipModel" width="130" show-overflow-tooltip />
            <el-table-column label="数据类型" prop="dataType" width="90" />
            <el-table-column label="需求表" prop="reqFileName" min-width="220" show-overflow-tooltip />
            <el-table-column label="告警" prop="importWarn" width="120" show-overflow-tooltip />
          </el-table>
        </template>
      </div>

      <div slot="footer">
        <el-button type="primary" :loading="importing"
          :disabled="!preview || !preview.ok" @click="doImport">确认导入</el-button>
        <el-button @click="importVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- 编辑弹窗：只有 5 个业务列 -->
    <el-dialog custom-class="app-dialog" title="编辑参数" :visible.sync="editVisible"
      append-to-body :close-on-click-modal="false">
      <el-form :model="editForm" label-width="130px" size="small">
        <el-form-item label="工业化编号" required>
          <el-input v-model="editForm.industrialCode" maxlength="50" placeholder="必填" />
        </el-form-item>
        <el-form-item label="芯片型号" required>
          <el-input v-model="editForm.chipModel" maxlength="100" @blur="refreshEditCode" />
        </el-form-item>
        <el-form-item label="数据类型" required>
          <el-select v-model="editForm.dataType" style="width: 100%" @change="refreshEditCode">
            <el-option label="正式数据" value="正式数据" />
            <el-option label="测试数据" value="测试数据" />
            <el-option label="无数据" value="无数据" />
          </el-select>
        </el-form-item>
        <el-form-item label="项目需求表名称" required>
          <el-input v-model="editForm.reqFileName" maxlength="500" />
        </el-form-item>
        <el-form-item label="生产规范名称">
          <el-input v-model="editForm.specName" maxlength="500" placeholder="对应新版本需求表" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="editSaving" @click="saveEdit">确定</el-button>
        <el-button @click="editVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- 变更历史 -->
    <el-dialog custom-class="app-dialog" title="变更历史" :visible.sync="logVisible"
      append-to-body>
      <el-table v-loading="logLoading" :data="logs" size="small" border max-height="420"
        :default-sort="{ prop: 'operTime', order: 'descending' }">
        <el-table-column label="时间" prop="operTime" width="150" align="center" sortable>
          <template slot-scope="scope">{{ fmtTime(scope.row.operTime) }}</template>
        </el-table-column>
        <el-table-column label="类型" prop="changeType" width="90" align="center" sortable>
          <template slot-scope="scope">{{ logTypeLabel(scope.row.changeType) }}</template>
        </el-table-column>
        <el-table-column label="字段" prop="fieldName" width="130" sortable />
        <el-table-column label="原值" prop="oldValue" min-width="160" show-overflow-tooltip sortable />
        <el-table-column label="新值" prop="newValue" min-width="160" show-overflow-tooltip sortable />
        <el-table-column label="操作人" prop="operBy" width="100" align="center" sortable />
      </el-table>
      <div v-if="!logLoading && !logs.length" class="empty-tip">没有变更记录</div>
    </el-dialog>
  </div>
</template>

<script>
import {
  listIndParam, indParamLogs, previewIndParamImport,
  importIndParam, updateIndParam, deleteIndParam, suggestIndCode
} from '@/api/fileversion/indparam'

import { applyTableSort } from '@/utils/fileversion/tableSort'

/** 可排序列：该 SQL 无表别名，直接写列名 */
const SORT_COLS = {
  industrialCode: 'industrial_code',
  chipModel: 'chip_model',
  dataType: 'data_type',
  reqFileName: 'req_file_name',
  specName: 'spec_name'
}

export default {
  name: 'IndParam',
  data() {
    return {
      loading: false,
      list: [],
      total: 0,
      matchState: null,
      onlyWarn: false,
      query: {
        pageNum: 1, pageSize: 20,
        industrialCode: null, chipModel: null, reqFileName: null, dataType: null
      },

      importVisible: false,
      fileList: [],
      preview: null,
      previewLoading: false,
      importing: false,

      editVisible: false,
      editSaving: false,
      editForm: {},

      logVisible: false,
      logLoading: false,
      logs: []
    }
  },
  computed: {
    warnText() {
      const s = (this.preview && this.preview.warnSummary) || {}
      const keys = Object.keys(s)
      if (!keys.length) return ''
      return keys.map(k => k + ' ' + s[k] + ' 行').join('，')
    }
  },
  created() {
    this.getList()
  },
  methods: {
    /**
     * 编辑弹窗：芯片型号或数据类型变化时重算建议单号。
     * 单号仍可手改；型号对不上模块表时不动原值。
     */
    refreshEditCode() {
      const f = this.editForm
      if (!f || !f.chipModel || !f.dataType) {
        return
      }
      suggestIndCode(f.chipModel, f.dataType).then(res => {
        if (res.data) {
          f.industrialCode = res.data
        }
      }).catch(() => {})
    },
    buildParams() {
      const p = Object.assign({}, this.query)
      p.params = {}
      if (this.matchState) p.params.matchState = this.matchState
      if (this.onlyWarn) p.params.hasWarn = '1'
      return p
    },
    getList() {
      this.loading = true
      listIndParam(this.buildParams()).then(res => {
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
    /** 表头排序：写进 query，取消时回落 create_time desc */
    onSortChange(sort) {
      applyTableSort(this.query, sort, SORT_COLS)
      this.getList()
    },
    resetQuery() {
      this.query = {
        pageNum: 1, pageSize: 20,
        industrialCode: null, chipModel: null, reqFileName: null, dataType: null,
        /* 重置只清筛选，表头排序保持 —— 否则箭头指向与实际排序会脱节 */
        orderByColumn: this.query.orderByColumn,
        isAsc: this.query.isAsc
      }
      this.matchState = null
      this.onlyWarn = false
      this.getList()
    },

    /* ---------- 导入 ---------- */
    openImport() {
      this.fileList = []
      this.preview = null
      this.importVisible = true
    },
    onFileChange(file, fileList) {
      this.fileList = fileList.slice(-1)
      const raw = file.raw
      if (!raw) return
      this.preview = null
      this.previewLoading = true
      previewIndParamImport(raw).then(res => {
        this.preview = res.data || null
        this.previewLoading = false
      }).catch(() => {
        this.previewLoading = false
      })
    },
    onFileRemove() {
      this.fileList = []
      this.preview = null
    },
    doImport() {
      const f = this.fileList[0]
      if (!f || !f.raw) {
        this.$message.warning('请先选择文件')
        return
      }
      this.importing = true
      importIndParam(f.raw).then(res => {
        this.importing = false
        this.importVisible = false
        this.$modal.msgSuccess(res.msg || '导入完成')
        this.getList()
      }).catch(() => {
        this.importing = false
      })
    },

    /* ---------- 编辑 ---------- */
    openEdit(row) {
      this.editForm = Object.assign({}, row)
      this.editVisible = true
    },
    saveEdit() {
      this.editSaving = true
      updateIndParam(this.editForm).then(() => {
        this.editSaving = false
        this.editVisible = false
        this.$modal.msgSuccess('已保存')
        this.getList()
      }).catch(() => {
        this.editSaving = false
      })
    },
    remove(row) {
      this.$modal.confirm('删除这条参数？').then(() => {
        return deleteIndParam(row.paramId)
      }).then(() => {
        this.$modal.msgSuccess('已删除')
        this.getList()
      }).catch(() => {})
    },

    /* ---------- 历史 ---------- */
    openLogs(row) {
      this.logVisible = true
      this.logLoading = true
      this.logs = []
      indParamLogs(row.paramId).then(res => {
        this.logs = res.data || []
        this.logLoading = false
      }).catch(() => {
        this.logLoading = false
      })
    },
    logTypeLabel(t) {
      const m = { edit: '编辑', import: '导入', manual: '手工新建' }
      return m[t] || t || '--'
    },
    fmtTime(v) {
      if (!v) return '--'
      return String(v).replace('T', ' ').slice(0, 19)
    }
  }
}
</script>

<style scoped>
.ind-param-page .ind-search {
  margin-bottom: 4px;
}
.ind-param-page .muted {
  color: #c0c4cc;
}
.ind-param-page .empty-tip {
  padding: 14px 0;
  color: #909399;
  font-size: 13px;
}
.ind-param-page .danger-text {
  color: #f56c6c;
}
.ind-param-page .pager {
  margin-top: 12px;
  text-align: right;
}
.ind-param-page .preview-loading {
  padding: 12px 0;
  color: #909399;
  font-size: 13px;
}
.ind-param-page .preview-box {
  margin-top: 12px;
}
.ind-param-page .preview-line {
  font-size: 13px;
  line-height: 22px;
  color: #606266;
}
.ind-param-page .preview-line.warn {
  color: #e6a23c;
}
.ind-param-page .sample-table {
  margin-top: 8px;
}
</style>
