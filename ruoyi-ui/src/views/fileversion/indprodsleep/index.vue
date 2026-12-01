<template>
  <div class="app-container ind-sleep-page">

    <el-form :inline="true" size="small">
      <el-form-item label="需求表">
        <el-input v-model="query.reqKey" placeholder="表名片段" clearable style="width: 200px"
          @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item label="芯片型号">
        <el-input v-model="query.chipModel" placeholder="芯片型号" clearable style="width: 160px"
          @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item label="数据类型">
        <el-select v-model="query.dataType" placeholder="全部" clearable style="width: 110px">
          <el-option v-for="t in dataTypes" :key="t" :label="t" :value="t" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" @click="handleQuery">查询</el-button>
        <el-button icon="el-icon-refresh" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="list" size="small" border>
      <el-table-column label="生产单号" prop="productionNo" width="130" align="center">
        <template slot-scope="s">{{ s.row.productionNo || '--' }}</template>
      </el-table-column>
      <el-table-column label="需求表" prop="reqFileName" min-width="250" show-overflow-tooltip />
      <el-table-column label="芯片型号" prop="chipModel" width="190" />
      <el-table-column label="数据类型" prop="dataType" width="100" align="center" />
      <el-table-column label="休眠原因" prop="pauseReason" min-width="180">
        <template slot-scope="s">{{ s.row.pauseReason || '--' }}</template>
      </el-table-column>
      <el-table-column label="休眠时间" prop="pauseTime" width="150" align="center">
        <template slot-scope="s">{{ parseTime(s.row.pauseTime, '{y}-{m}-{d} {h}:{i}') || '--' }}</template>
      </el-table-column>
      <el-table-column label="休眠人" prop="pauseBy" width="110" align="center">
        <template slot-scope="s">{{ s.row.pauseBy || '--' }}</template>
      </el-table-column>
      <el-table-column label="操作" width="100" align="center" fixed="right">
        <template slot-scope="s">
          <el-button v-hasPermi="['system:ind:prod:sleep']" type="text" size="mini"
            @click="doResume(s.row)">重启</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-show="total > 0" :total="total" :page.sync="query.pageNum"
      :limit.sync="query.pageSize" @pagination="getList" />
  </div>
</template>

<script>
import { listSleepingProd, resumeIndProd } from '@/api/fileversion/indprod'

export default {
  name: 'IndProdSleep',
  data() {
    return {
      loading: false,
      list: [],
      total: 0,
      query: {
        pageNum: 1,
        pageSize: 20,
        reqKey: null,
        chipModel: null,
        dataType: null
      },
      dataTypes: ['正式数据', '测试数据', '无数据']
    }
  },
  created() {
    this.getList()
  },
  methods: {
    getList() {
      this.loading = true
      listSleepingProd(this.query).then(res => {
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
      this.query = { pageNum: 1, pageSize: 20, reqKey: null, chipModel: null, dataType: null }
      this.getList()
    },
    doResume(row) {
      this.$modal.confirm('重启后该生产单回到进行中，确定重启？').then(() => {
        return resumeIndProd(row.productionId)
      }).then(res => {
        this.$modal.msgSuccess(res.msg || '已重启')
        this.getList()
      }).catch(() => {})
    }
  }
}
</script>
