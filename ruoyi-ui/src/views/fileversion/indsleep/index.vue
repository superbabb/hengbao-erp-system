<template>
  <div class="app-container ind-sleep-page">

    <el-form :inline="true" size="small" class="ind-search">
      <el-form-item label="关键词">
        <el-input v-model="keyword" placeholder="需求表 / 工业化编号 / 模块型号" clearable
          style="width: 260px" @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" @click="handleQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="list" size="small" border>
      <el-table-column label="需求表" prop="projectName" min-width="280" show-overflow-tooltip />
      <el-table-column label="工业化编号" prop="industrialCode" width="150" align="center">
        <template slot-scope="scope">
          <span v-if="scope.row.industrialCode">{{ scope.row.industrialCode }}</span>
          <el-tag v-else size="mini" type="info" effect="plain">待建单</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="模块型号" prop="chipModel" min-width="180" show-overflow-tooltip>
        <template slot-scope="scope">{{ scope.row.chipModel || '--' }}</template>
      </el-table-column>
      <el-table-column label="数据类型" prop="indDataType" width="110" align="center">
        <template slot-scope="scope">{{ scope.row.indDataType || '--' }}</template>
      </el-table-column>
      <el-table-column label="任务编号" prop="taskNo" width="120" align="center" />
      <el-table-column label="休眠人" prop="sleepBy" width="110" align="center" />
      <el-table-column label="休眠时间" prop="sleepTime" width="160" align="center">
        <template slot-scope="scope">{{ fmtTime(scope.row.sleepTime) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="100" align="center" fixed="right">
        <template slot-scope="scope">
          <el-button v-hasPermi="['system:file:assign:staff']" size="mini" type="text"
            @click="wake(scope.row)">重启</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div v-if="!loading && !list.length" class="empty-tip">没有休眠中的任务</div>
  </div>
</template>

<script>
import { listSleepingTasks, wakeDevTask } from '@/api/fileversion/devtask'

export default {
  name: 'IndSleep',
  data() {
    return {
      loading: false,
      keyword: '',
      list: []
    }
  },
  created() {
    this.getList()
  },
  methods: {
    getList() {
      this.loading = true
      listSleepingTasks(this.keyword || undefined).then(res => {
        this.list = res.data || []
        this.loading = false
      }).catch(() => {
        this.loading = false
      })
    },
    handleQuery() {
      this.getList()
    },
    resetQuery() {
      this.keyword = ''
      this.getList()
    },
    wake(row) {
      const label = row.industrialCode || row.projectName || row.taskNo
      this.$modal.confirm('重启「' + label + '」？重启后回到待派发，可继续派工序。').then(() => {
        return wakeDevTask(row.taskId)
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
</style>
