<template>
  <div class="app-container">
    <el-form :model="queryParams" ref="queryForm" size="small" :inline="true" v-show="showSearch" label-width="68px">
      <el-form-item label="需求名称" prop="fileName">
        <el-input
          id="fileName"
          v-model="queryParams.fileName"
          placeholder="请输入需求名称"
          clearable
          @keyup.enter.native="handleQuery"
        />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" size="mini" @click="handleQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" size="mini" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <el-row :gutter="10" class="mb8">
      <right-toolbar :showSearch.sync="showSearch" @queryTable="getList"></right-toolbar>
    </el-row>

    <el-table v-loading="loading" :data="fileList" border @expand-change="onExpand" @sort-change="onSortChange">
      <el-table-column type="expand">
        <template slot-scope="scope">
          <!-- 展开：本需求的组级派发记录（按需拉取） -->
          <el-table :data="linesOf(scope.row.fileId)" size="mini" border
            :default-sort="{ prop: 'assignTime', order: 'ascending' }"
            style="margin:4px 20px 12px 48px; width:auto">
            <el-table-column label="组" prop="groupLabel" width="110" align="center">
              <template slot-scope="s">{{ s.row.groupLabel || '--' }}</template>
            </el-table-column>
            <el-table-column label="派发支线" prop="lineLabel" min-width="180" show-overflow-tooltip sortable>
              <template slot-scope="s">
                <el-tag v-if="s.row.comboId" size="mini" type="warning" effect="plain" style="margin-right:4px">组合</el-tag>
                {{ s.row.lineLabel || '未派人' }}
              </template>
            </el-table-column>
            <el-table-column label="完成状态" width="110" align="center">
              <template slot-scope="s">
                <el-tag size="mini" :type="stateType(s.row.doneState)">
                  {{ stateLabel(s.row.doneState) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="派发时间" prop="assignTime" width="160" align="center" sortable>
              <template slot-scope="s">{{ parseTime(s.row.assignTime) || '--' }}</template>
            </el-table-column>
            <el-table-column label="派发者" prop="assignByName" width="120" align="center" sortable>
              <template slot-scope="s">{{ s.row.assignByName || '--' }}</template>
            </el-table-column>
            <el-table-column label="开发人" prop="devUserNickName" width="120" align="center" sortable>
              <template slot-scope="s">{{ s.row.devUserNickName || '--' }}</template>
            </el-table-column>
            <el-table-column label="关闭时间" prop="closeTime" width="160" align="center" sortable>
              <template slot-scope="s">{{ parseTime(s.row.closeTime) || '--' }}</template>
            </el-table-column>
          </el-table>
          <div v-if="scope.row.linesLoaded && !linesOf(scope.row.fileId).length"
            style="margin:4px 20px 12px 48px;color:#909399;font-size:12px">
            该需求没有派发记录
          </div>
        </template>
      </el-table-column>

      <el-table-column label="需求名称" prop="fileName" min-width="300" show-overflow-tooltip>
        <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
      </el-table-column>
      <el-table-column label="需求编号" prop="reqCode" width="150" align="center" sortable="custom">
        <template slot-scope="scope">{{ scope.row.reqCode || '--' }}</template>
      </el-table-column>
      <el-table-column label="项目名称" prop="projectName" min-width="160" show-overflow-tooltip sortable="custom">
        <template slot-scope="scope">{{ scope.row.projectName || '--' }}</template>
      </el-table-column>
      <el-table-column label="派发数量" prop="groupCount" width="100" align="center">
        <template slot-scope="scope">{{ scope.row.groupCount == null ? 0 : scope.row.groupCount }}</template>
      </el-table-column>
      <el-table-column label="需求表状态" prop="auditStatus" width="110" align="center" sortable="custom">
        <template slot-scope="scope">
          <el-tag size="mini" :type="reqStatusType(scope.row.auditStatus)">
            {{ reqStatusLabel(scope.row.auditStatus) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="最新派发时间" prop="lastAssignTime" width="160" align="center">
        <template slot-scope="scope">{{ parseTime(scope.row.lastAssignTime) || '--' }}</template>
      </el-table-column>
    </el-table>

    <pagination
      v-show="total>0"
      :total="total"
      :page.sync="queryParams.pageNum"
      :limit.sync="queryParams.pageSize"
      @pagination="getList"
    />
  </div>
</template>

<script>
import { listDispatchOverview, listDispatchLines } from '@/api/fileversion/dispatchoverview'
import { reqStatusLabel, reqStatusType } from '@/utils/fileversion/dict'
import { applyTableSort } from '@/utils/fileversion/tableSort'

/**
 * 可排序列：只登记真实列。
 * file_name / group_count / last_assign_time 是 select 里的表达式别名，
 * 经 PageHelper 包装后外层查不到该列，不能交给后端排。
 */
const SORT_COLS = {
  reqCode: 'sf.req_code',
  projectName: 'sf.project_name',
  auditStatus: 'sf.audit_status'
}

export default {
  name: 'DispatchOverview',
  data() {
    return {
      loading: true,
      showSearch: true,
      total: 0,
      fileList: [],
      // 展开时按需求缓存派发明细
      linesMap: {},
      queryParams: {
        pageNum: 1,
        pageSize: 10,
        fileName: null
      }
    }
  },
  created() {
    this.getList()
  },
  methods: {
    /** 查询需求表清单 */
    getList() {
      this.loading = true
      listDispatchOverview(this.queryParams).then(response => {
        this.fileList = (response.rows || []).map(r => ({ ...r, linesLoaded: false }))
        this.total = response.total || 0
        this.loading = false
      }).catch(() => {
        this.loading = false
      })
    },
    /** 展开行时按需拉取派发明细；拉过的记入缓存，避免重复请求 */
    onExpand(row, expandedRows) {
      if (!row || !row.fileId) return
      const isExpanded = Array.isArray(expandedRows)
        ? expandedRows.indexOf(row) > -1
        : !!expandedRows
      if (!isExpanded) return
      if (this.linesMap[row.fileId]) return
      const fid = row.fileId
      listDispatchLines(fid).then(res => {
        this.$set(this.linesMap, fid, (res && res.data) || [])
        this.$set(row, 'linesLoaded', true)
      }).catch(() => {
        this.$set(this.linesMap, fid, [])
        this.$set(row, 'linesLoaded', true)
      })
    },
    /** 某需求的派发明细（未加载时为空数组） */
    linesOf(fileId) {
      return this.linesMap[fileId] || []
    },
    handleQuery() {
      this.queryParams.pageNum = 1
      this.getList()
    },
    /** 表头排序：交给后端，取消时回落 last_assign_time desc */
    onSortChange(sort) {
      applyTableSort(this.queryParams, sort, SORT_COLS)
      this.getList()
    },
    resetQuery() {
      this.$refs.queryForm.resetFields()
      this.handleQuery()
    },
    /** 需求表状态码 → 中文 */
    reqStatusLabel,
    reqStatusType,
    /** 派发完成状态 → 中文 */
    stateLabel(s) {
      return {
        done: '已完成', running: '进行中', closed: '已关闭', idle: '待派人'
      }[s] || '--'
    },
    stateType(s) {
      return {
        done: 'success', running: 'primary', closed: 'info', idle: 'warning'
      }[s] || 'info'
    }
  }
}
</script>
