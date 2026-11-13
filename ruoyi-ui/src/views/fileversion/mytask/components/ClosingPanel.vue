<template>
  <div>
    <!-- 搜索：只查需求名称，只作用于当前 Tab -->
    <el-form :inline="true" size="small" class="tab-search">
      <el-form-item label="需求名称" label-width="70px">
        <el-input :value="keyword" placeholder="输入需求名称" clearable style="width: 200px"
          @input="$emit('update:keyword', $event)" />
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="filteredRows" size="small" border :row-class-name="rowClass">
      <el-table-column label="任务编号" prop="taskNo" width="140" align="center" sortable>
        <template slot-scope="scope">{{ scope.row.taskNo || '--' }}</template>
      </el-table-column>
      <el-table-column label="需求" prop="projectName" min-width="200" show-overflow-tooltip sortable>
        <template slot-scope="scope">
          {{ scope.row.projectName || '--' }}
          <el-tag v-if="scope.row.lineType === 'system' && scope.row.projectId"
            size="mini" type="info" effect="plain" style="margin-left:6px">项目</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="稿号" prop="orderNo" width="130" show-overflow-tooltip sortable>
        <template slot-scope="scope">{{ scope.row.orderNo || '--' }}</template>
      </el-table-column>
      <el-table-column label="支线" width="130" align="center">
        <template slot-scope="scope">
          <el-tag v-if="scope.row.lineType" size="mini" effect="plain">
            {{ lineLabel(scope.row.lineType) }}
          </el-tag>
          <span v-else>--</span>
        </template>
      </el-table-column>
      <el-table-column label="开发人员" prop="developUserName" width="120" align="center" sortable>
        <template slot-scope="scope">
          {{ scope.row.developUserNickName || scope.row.developUserName || '--' }}
        </template>
      </el-table-column>
      <el-table-column label="期望完成时间" prop="expectFinishTime" width="160" align="center" sortable>
        <template slot-scope="scope">
          <span :class="{ 'overdue-text': isOverdue(scope.row) }">
            {{ parseTime(scope.row.expectFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
          </span>
        </template>
      </el-table-column>
      <!-- 实际完成时间：任务级 real_finish_time，开发人员提交完成时写入 -->
      <el-table-column label="实际完成时间" prop="realFinishTime" width="160" align="center" sortable>
        <template slot-scope="scope">
          {{ parseTime(scope.row.realFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
        </template>
      </el-table-column>
      <el-table-column label="状态" width="100" align="center">
        <template slot-scope="scope">
          <el-tag :type="scope.row.taskStatus === '30' ? 'warning' : 'primary'" size="mini">
            {{ scope.row.taskStatus === '30' ? '待结单' : '进行中' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="执行备注" prop="workerRemark" min-width="420" class-name="cell-remark" sortable>
        <template slot-scope="scope">{{ scope.row.workerRemark || '--' }}</template>
      </el-table-column>
    </el-table>
  </div>
</template>

<script>
import { lineLabel } from '@/utils/fileversion/dict'

/**
 * 待结单面板：派发人员看尚未关闭的任务。
 */
export default {
  name: 'ClosingPanel',
  props: {
    loading: {
      type: Boolean,
      default: false
    },
    rows: {
      type: Array,
      default: () => []
    },
    keyword: {
      type: String,
      default: ''
    }
  },
  computed: {
    /** 按需求名称关键词过滤，空关键词不过滤 */
    filteredRows() {
      const k = (this.keyword || '').trim().toLowerCase()
      if (!k) {
        return this.rows
      }
      return this.rows.filter(r => {
        const name = r.fileName || r.projectName || ''
        return String(name).toLowerCase().indexOf(k) >= 0
      })
    }
  },
  methods: {
    lineLabel,
    /** 期望完成时间已过且任务未结单 */
    isOverdue(row) {
      if (!row || !row.expectFinishTime) {
        return false
      }
      if (row.taskStatus === '40') {
        return false
      }
      // 部分浏览器不认 'yyyy-MM-dd HH:mm:ss'，换成 '/' 再解析
      const expect = new Date(String(row.expectFinishTime).replace(/-/g, '/').replace('T', ' '))
      return expect.getTime() < Date.now()
    },
    rowClass({ row }) {
      return this.isOverdue(row) ? 'overdue-row' : ''
    }
  }
}
</script>
