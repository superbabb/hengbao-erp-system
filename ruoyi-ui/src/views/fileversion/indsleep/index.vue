<template>
  <div class="app-container ind-sleep-page">

    <el-form :inline="true" size="small" class="ind-search">
      <el-form-item label="工业化编号">
        <el-input v-model="query.industrialCode" placeholder="编号片段" clearable style="width: 150px" />
      </el-form-item>
      <el-form-item label="需求表">
        <el-input v-model="query.reqFileName" placeholder="需求表名称" clearable style="width: 160px" />
      </el-form-item>
      <el-form-item label="模块型号">
        <el-input v-model="query.chipModel" placeholder="模块型号" clearable style="width: 160px" />
      </el-form-item>
      <el-form-item label="数据类型">
        <el-select v-model="query.dataType" placeholder="全部" clearable style="width: 110px">
          <el-option label="正式数据" value="正式数据" />
          <el-option label="测试数据" value="测试数据" />
          <el-option label="无数据" value="无数据" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" @click="handleQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="list" size="small" border @sort-change="onSortChange">
      <el-table-column label="工业化编号" prop="industrialCode" width="150" align="center" sortable="custom">
        <template slot-scope="scope">{{ scope.row.industrialCode || '--' }}</template>
      </el-table-column>
      <el-table-column label="模块型号" prop="chipModel" min-width="180" show-overflow-tooltip sortable="custom" />
      <el-table-column label="数据类型" prop="dataType" width="100" align="center" sortable="custom" />
      <el-table-column label="需求表" prop="reqFileName" min-width="240" show-overflow-tooltip sortable="custom" />
      <el-table-column label="休眠人" prop="sleepBy" width="110" align="center" />
      <el-table-column label="休眠时间" prop="sleepTime" width="160" align="center" sortable="custom">
        <template slot-scope="scope">{{ fmtTime(scope.row.sleepTime) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="100" align="center" fixed="right">
        <template slot-scope="scope">
          <el-button v-hasPermi="['system:ind:sleep']" size="mini" type="text"
            @click="wake(scope.row)">重启</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div v-if="!loading && !list.length" class="empty-tip">没有休眠中的工业化单</div>

    <el-pagination background class="pager" :current-page.sync="query.pageNum"
      :page-size.sync="query.pageSize" :page-sizes="[20, 50, 100]"
      layout="total, sizes, prev, pager, next, jumper" :total="total"
      @current-change="getList" @size-change="getList" />
  </div>
</template>

<script>
import { listSleepingOrder, wakeIndOrder } from '@/api/fileversion/indparam'
import { applyTableSort } from '@/utils/fileversion/tableSort'

/** 可排序列：该 SQL 无表别名，直接写列名 */
const SORT_COLS = {
  industrialCode: 'industrial_code',
  chipModel: 'chip_model',
  dataType: 'data_type',
  reqFileName: 'req_file_name',
  sleepTime: 'sleep_time'
}

export default {
  name: 'IndSleep',
  data() {
    return {
      loading: false,
      list: [],
      total: 0,
      query: {
        pageNum: 1, pageSize: 20,
        industrialCode: null, reqFileName: null, chipModel: null, dataType: null
      }
    }
  },
  created() {
    this.getList()
  },
  methods: {
    getList() {
      this.loading = true
      listSleepingOrder(this.query).then(res => {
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
        industrialCode: null, reqFileName: null, chipModel: null, dataType: null,
        /* 重置只清筛选，表头排序保持 —— 否则箭头指向与实际排序会脱节 */
        orderByColumn: this.query.orderByColumn,
        isAsc: this.query.isAsc
      }
      this.getList()
    },
    wake(row) {
      this.$modal.confirm('重启「' + row.industrialCode + '」？重启后回到待派发，可继续派工序。').then(() => {
        return wakeIndOrder(row.paramId)
      }).then(() => {
        this.$modal.msgSuccess('已重启')
        this.getList()
      }).catch(() => {})
    },
    fmtTime(v) {
      if (!v) return '--'
      return String(v).replace('T', ' ').slice(0, 19)
    }
  }
}
</script>

<style scoped>
.ind-sleep-page .ind-search {
  margin-bottom: 4px;
}
.ind-sleep-page .empty-tip {
  padding: 14px 0;
  color: #909399;
  font-size: 13px;
}
.ind-sleep-page .pager {
  margin-top: 12px;
  text-align: right;
}
</style>
