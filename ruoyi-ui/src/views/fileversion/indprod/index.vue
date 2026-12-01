<template>
  <div class="app-container ind-prod-page">

    <el-form :inline="true" size="small">
      <el-form-item label="需求表">
        <el-input v-model="query.reqFileName" placeholder="表名片段" clearable style="width: 170px" />
      </el-form-item>
      <el-form-item label="芯片型号">
        <el-input v-model="query.chipModel" placeholder="芯片型号" clearable style="width: 150px" />
      </el-form-item>
      <el-form-item label="数据类型">
        <el-select v-model="query.dataType" placeholder="全部" clearable style="width: 110px">
          <el-option v-for="t in dataTypes" :key="t" :label="t" :value="t" />
        </el-select>
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="query.status" placeholder="全部" clearable style="width: 110px">
          <el-option v-for="s in statusOptions" :key="s.value" :label="s.label" :value="s.value" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" @click="handleQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" @click="resetQuery">重置</el-button>
        <el-button v-hasPermi="['system:ind:prod:add']" type="success"
          icon="el-icon-plus" @click="openCreate">新建生产单</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="list" size="small" border>
      <el-table-column label="生产单号" prop="productionNo" width="130" align="center">
        <template slot-scope="s">{{ s.row.productionNo || '--' }}</template>
      </el-table-column>
      <el-table-column label="需求表" prop="reqFileName" min-width="240" show-overflow-tooltip />
      <el-table-column label="芯片型号" prop="chipModel" width="190" />
      <el-table-column label="数据类型" prop="dataType" width="100" align="center" />
      <el-table-column label="状态" prop="status" width="100" align="center">
        <template slot-scope="s">
          <el-tag size="mini" :type="statusType(s.row.status)" effect="plain">
            {{ statusLabel(s.row.status) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="包名" prop="packageName" width="160">
        <template slot-scope="s">{{ s.row.packageName || '--' }}</template>
      </el-table-column>
      <el-table-column label="创建时间" prop="createTime" width="150" align="center">
        <template slot-scope="s">{{ parseTime(s.row.createTime, '{y}-{m}-{d} {h}:{i}') || '--' }}</template>
      </el-table-column>
      <el-table-column label="操作" width="190" align="center" fixed="right">
        <template slot-scope="s">
          <el-button v-if="s.row.status === '10'" v-hasPermi="['system:ind:prod:edit']"
            type="text" size="mini" @click="openDispatch(s.row)">派发</el-button>
          <el-button v-hasPermi="['system:ind:prod:edit']" type="text" size="mini"
            @click="openEdit(s.row)">编辑</el-button>
          <el-button v-if="s.row.status === '20'" v-hasPermi="['system:ind:prod:sleep']"
            type="text" size="mini" @click="doSleep(s.row)">休眠</el-button>
          <el-button v-if="!s.row.taskId" v-hasPermi="['system:ind:prod:remove']"
            type="text" size="mini" class="danger-text" @click="doDelete(s.row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-show="total > 0" :total="total" :page.sync="query.pageNum"
      :limit.sync="query.pageSize" @pagination="getList" />

    <!-- 新建：先选需求表，再选/填芯片型号与数据类型 -->
    <el-dialog title="新建生产单" :visible.sync="createOpen" width="640px" append-to-body
      :close-on-click-modal="false">
      <el-form :model="form" size="small" label-width="100px">
        <el-form-item label="需求表" required>
          <el-input v-model="fileKeyword" placeholder="输入表名搜索" clearable
            @keyup.enter.native="searchFiles" style="width: 320px" />
          <el-button size="small" icon="el-icon-search" @click="searchFiles">搜索</el-button>
          <el-select v-if="fileOptions.length" v-model="form.fileId" filterable
            placeholder="选择需求表" style="width: 100%; margin-top: 6px"
            @change="loadOptions">
            <el-option v-for="f in fileOptions" :key="f.fileId" :label="f.fileName" :value="f.fileId" />
          </el-select>
          <div v-if="form.fileId" class="picked-file">已选：{{ pickedFileName }}</div>
        </el-form-item>

        <el-form-item label="芯片型号" required>
          <el-select v-model="form.chipModel" filterable allow-create default-first-option
            placeholder="选历史型号或直接输入" style="width: 100%">
            <el-option v-for="c in optionChips" :key="c" :label="c" :value="c" />
          </el-select>
        </el-form-item>

        <el-form-item label="数据类型" required>
          <el-radio-group v-model="form.dataType">
            <el-radio v-for="t in dataTypes" :key="t" :label="t">{{ t }}</el-radio>
          </el-radio-group>
        </el-form-item>

        <el-form-item label="工业化编号">
          <el-input v-model="codeText" placeholder="多个用逗号分隔，可留空后补" />
        </el-form-item>

        <el-form-item v-if="optionCombos.length" label="历史组合">
          <div class="combo-tip">点选可快速填入</div>
          <el-tag v-for="(c, i) in optionCombos" :key="i" size="small" class="combo-tag"
            @click.native="applyCombo(c)">
            {{ c.chipModel }} / {{ c.dataType }}
          </el-tag>
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button size="small" @click="createOpen = false">取消</el-button>
        <el-button size="small" type="primary" :loading="saving" @click="submitCreate">确定</el-button>
      </div>
    </el-dialog>

    <!-- 编辑：包名 + 工业化编号 -->
    <el-dialog title="编辑生产单" :visible.sync="editOpen" width="560px" append-to-body>
      <el-form :model="editForm" size="small" label-width="100px">
        <el-form-item label="需求表">
          <span>{{ editForm.reqFileName }}</span>
        </el-form-item>
        <el-form-item label="三要素">
          <span>{{ editForm.chipModel }} / {{ editForm.dataType }}</span>
        </el-form-item>
        <el-form-item label="包名">
          <el-input v-model="editForm.packageName" placeholder="组包输出后填写" />
        </el-form-item>
        <el-form-item label="工业化编号">
          <el-input v-model="editCodeText" placeholder="多个用逗号分隔" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button size="small" @click="editOpen = false">取消</el-button>
        <el-button size="small" type="primary" :loading="saving" @click="submitEdit">确定</el-button>
      </div>
    </el-dialog>

    <!-- 派发：按生产单选工序与开发人 -->
    <el-dialog title="派发生产单" :visible.sync="dispatchOpen" width="720px" append-to-body
      :close-on-click-modal="false">
      <div v-if="dispatchRow.productionId" class="dispatch-head">
        <div>{{ dispatchRow.reqFileName }}</div>
        <div class="dispatch-sub">
          {{ dispatchRow.chipModel }} / {{ dispatchRow.dataType }}
          <span v-if="skipHint" class="skip-hint">（{{ skipHint }}）</span>
        </div>
      </div>
      <el-table :data="dispatchProcesses" size="small" border v-loading="dispatchLoading">
        <el-table-column label="工序" prop="seqNo" width="180">
          <template slot-scope="s">{{ (s.row.seqNo ? s.row.seqNo + '. ' : '') + s.row.processName }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template slot-scope="s">
            <el-tag v-if="s.row.skipped" size="mini" type="info" effect="plain">不适用</el-tag>
            <el-tag v-else-if="s.row.dispatched" size="mini" type="success" effect="plain">已派</el-tag>
            <el-tag v-else size="mini" effect="plain">待派</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="开发人员" min-width="200">
          <template slot-scope="s">
            <el-select v-if="!s.row.skipped && !s.row.dispatched" v-model="s.row.devUserId"
              placeholder="选择开发人员" size="small" style="width: 100%" clearable>
              <el-option v-for="u in devUsers" :key="u.userId"
                :label="u.nickName || u.userName" :value="u.userId" />
            </el-select>
            <span v-else class="none-text">--</span>
          </template>
        </el-table-column>
      </el-table>
      <div slot="footer">
        <el-button size="small" @click="dispatchOpen = false">取消</el-button>
        <el-button size="small" type="primary" :loading="saving" @click="submitDispatch">确定派发</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import {
  listIndProd, getIndProd, createIndProd, updateIndProd, deleteIndProd,
  indProdOptions, sleepIndProd, dispatchIndProd
} from '@/api/fileversion/indprod'
import { listFile } from '@/api/fileversion/file'
import { processDefs } from '@/api/fileversion/devtask'
import { listDevUsers } from '@/api/fileversion/reqcenter'

export default {
  name: 'IndProd',
  data() {
    return {
      loading: false,
      saving: false,
      list: [],
      total: 0,
      query: {
        pageNum: 1,
        pageSize: 20,
        reqFileName: null,
        chipModel: null,
        dataType: null,
        status: null
      },
      dataTypes: ['正式数据', '测试数据', '无数据'],
      statusOptions: [
        { value: '10', label: '待派发' },
        { value: '20', label: '进行中' },
        { value: '25', label: '已休眠' },
        { value: '40', label: '已完成' },
        { value: '90', label: '已作废' }
      ],
      createOpen: false,
      fileKeyword: '',
      fileOptions: [],
      pickedFileName: '',
      optionChips: [],
      optionCombos: [],
      form: { fileId: null, chipModel: '', dataType: '正式数据' },
      codeText: '',
      editOpen: false,
      editForm: {},
      editCodeText: '',
      dispatchOpen: false,
      dispatchLoading: false,
      dispatchRow: {},
      dispatchProcesses: [],
      devUsers: []
    }
  },
  computed: {
    // 按数据类型会被自动跳过的那道末端工序
    skipHint() {
      if (!this.dispatchRow.dataType) {
        return ''
      }
      return this.dispatchRow.dataType === '正式数据'
        ? '正式数据不做送检'
        : '测试 / 无数据不做 PPT 测试'
    }
  },
  created() {
    this.getList()
  },
  methods: {
    statusLabel(s) {
      const hit = this.statusOptions.find(o => o.value === s)
      return hit ? hit.label : (s || '--')
    },
    statusType(s) {
      if (s === '20') return 'primary'
      if (s === '25') return 'warning'
      if (s === '40') return 'success'
      if (s === '90') return 'info'
      return ''
    },
    getList() {
      this.loading = true
      listIndProd(this.query).then(res => {
        this.list = res.rows || []
        this.total = Number(res.total) || 0
        this.loading = false
      }).catch(() => { this.loading = false })
    },
    handleQuery() {
      this.query.pageNum = 1
      this.getList()
    },
    resetQuery() {
      this.query = {
        pageNum: 1, pageSize: 20,
        reqFileName: null, chipModel: null, dataType: null, status: null
      }
      this.getList()
    },
    openCreate() {
      this.createOpen = true
      this.fileKeyword = ''
      this.fileOptions = []
      this.pickedFileName = ''
      this.optionChips = []
      this.optionCombos = []
      this.form = { fileId: null, chipModel: '', dataType: '正式数据' }
      this.codeText = ''
    },
    searchFiles() {
      if (!this.fileKeyword) {
        return
      }
      listFile({
        fileName: this.fileKeyword,
        isFolder: '0',
        pageNum: 1,
        pageSize: 30,
        params: { recursive: true, hideInvalid: '1' }
      }).then(res => {
        this.fileOptions = (res.rows || []).slice(0, 30)
      })
    },
    loadOptions(fileId) {
      const hit = this.fileOptions.find(f => f.fileId === fileId)
      this.pickedFileName = hit ? hit.fileName : ''
      this.optionChips = []
      this.optionCombos = []
      indProdOptions(fileId).then(res => {
        const d = res.data || {}
        this.optionChips = d.chipModels || []
        this.optionCombos = d.combos || []
      })
    },
    applyCombo(c) {
      this.form.chipModel = c.chipModel
      this.form.dataType = c.dataType
      if (c.industrialCode) {
        this.codeText = c.industrialCode
      }
    },
    submitCreate() {
      if (!this.form.fileId) {
        this.$modal.msgWarning('请先选择需求表')
        return
      }
      if (!this.form.chipModel) {
        this.$modal.msgWarning('请填写芯片型号')
        return
      }
      const codes = this.codeText
        ? this.codeText.split(/[,;，；、]/).map(s => s.trim()).filter(s => s).map(c => ({ industrialCode: c }))
        : null
      this.saving = true
      createIndProd({
        fileId: this.form.fileId,
        chipModel: this.form.chipModel,
        dataType: this.form.dataType,
        codes: codes
      }).then(res => {
        this.saving = false
        this.$modal.msgSuccess(res.msg || '已创建')
        this.createOpen = false
        this.getList()
      }).catch(() => { this.saving = false })
    },
    openEdit(row) {
      this.editForm = { ...row, codes: [] }
      this.editCodeText = ''
      this.editOpen = true
      getIndProd(row.productionId).then(res => {
        const d = res.data || {}
        this.editForm = { ...d }
        this.editCodeText = (d.codes || []).map(c => c.industrialCode).filter(c => c).join(',')
      })
    },
    submitEdit() {
      const codes = this.editCodeText
        ? this.editCodeText.split(/[,;，；、]/).map(s => s.trim()).filter(s => s).map(c => ({ industrialCode: c }))
        : []
      this.saving = true
      updateIndProd({
        productionId: this.editForm.productionId,
        packageName: this.editForm.packageName,
        codes: codes
      }).then(res => {
        this.saving = false
        this.$modal.msgSuccess(res.msg || '已保存')
        this.editOpen = false
        this.getList()
      }).catch(() => { this.saving = false })
    },
    doSleep(row) {
      this.$prompt('休眠原因（可留空）', '休眠生产单', {
        inputPlaceholder: '例如：等待客户确认',
        inputValidator: () => true
      }).then(({ value }) => {
        sleepIndProd(row.productionId, value || '').then(res => {
          this.$modal.msgSuccess(res.msg || '已休眠')
          this.getList()
        })
      }).catch(() => {})
    },
    openDispatch(row) {
      this.dispatchRow = { ...row }
      this.dispatchProcesses = []
      this.dispatchOpen = true
      this.dispatchLoading = true
      if (!this.devUsers.length) {
        listDevUsers('industrial').then(res => {
          this.devUsers = (res.data || []).filter(u => u && u.userId)
        }).catch(() => { this.devUsers = [] })
      }
      processDefs('industrial_dev', row.fileId, null, null).then(res => {
        const defs = res.data || []
        this.dispatchProcesses = defs.map(d => ({
          processCode: d.processCode,
          processName: d.processName,
          seqNo: d.seqNo || null,
          dispatched: !!d.dispatched,
          skipped: !!d.finished && /^【不适用】/.test(d.devRemark || ''),
          devUserId: null
        }))
        this.dispatchLoading = false
      }).catch(() => { this.dispatchLoading = false })
    },
    submitDispatch() {
      const items = this.dispatchProcesses
        .filter(p => !p.skipped && !p.dispatched && p.devUserId)
        .map(p => ({ processCode: p.processCode, devUserId: p.devUserId }))
      if (!items.length) {
        this.$modal.msgWarning('请至少为一道工序选择开发人员')
        return
      }
      this.saving = true
      dispatchIndProd(this.dispatchRow.productionId, items, null).then(res => {
        this.saving = false
        this.$modal.msgSuccess(res.msg || '已派发')
        this.dispatchOpen = false
        this.getList()
      }).catch(() => { this.saving = false })
    },
    doDelete(row) {
      this.$modal.confirm('删除后该三要素可重新建单，确定删除？').then(() => {
        return deleteIndProd(row.productionId)
      }).then(() => {
        this.$modal.msgSuccess('已删除')
        this.getList()
      }).catch(() => {})
    }
  }
}
</script>

<style scoped>
.ind-prod-page .picked-file {
  margin-top: 4px;
  color: #606266;
}
.ind-prod-page .combo-tip {
  font-size: 12px;
  color: #909399;
  margin-bottom: 4px;
}
.ind-prod-page .combo-tag {
  margin: 0 6px 6px 0;
  cursor: pointer;
}
.ind-prod-page >>> .danger-text {
  color: #f56c6c;
}
.ind-prod-page .dispatch-head {
  margin-bottom: 10px;
  font-size: 14px;
}
.ind-prod-page .dispatch-sub {
  margin-top: 4px;
  color: #606266;
  font-size: 13px;
}
.ind-prod-page .skip-hint {
  color: #e6a23c;
}
.ind-prod-page .none-text {
  color: #c0c4cc;
}
</style>
