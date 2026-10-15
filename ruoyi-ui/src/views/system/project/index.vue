<template>
  <div class="app-container">
    <el-form :model="queryParams" ref="queryForm" size="small" :inline="true" v-show="showSearch" label-width="68px">
      <el-form-item label="项目名称" prop="projectName">
        <el-input
          v-model="queryParams.projectName"
          placeholder="请输入项目名称"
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

    <el-table v-loading="loading" :data="projectList" border @expand-change="onExpand">
      <el-table-column type="expand">
        <template slot-scope="scope">
          <!-- 展开：项目下的需求表（按需拉取，只读） -->
          <el-table :data="filesOf(scope.row.projectId)" size="mini" border
            style="margin:4px 20px 12px 48px; width:auto">
            <el-table-column label="需求表名称" prop="fileName" min-width="240" show-overflow-tooltip>
              <template slot-scope="s">{{ s.row.fileName || '--' }}</template>
            </el-table-column>
            <el-table-column label="需求编号" width="160" align="center">
              <template slot-scope="s">{{ s.row.reqCode || '---' }}</template>
            </el-table-column>
            <el-table-column label="需求状态" width="110" align="center">
              <template slot-scope="s">
                <el-tag size="mini" :type="statusType(s.row.auditStatus)">
                  {{ statusLabel(s.row.auditStatus) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="已派到本组" width="100" align="center">
              <template slot-scope="s">{{ s.row.dispatched ? '是' : '否' }}</template>
            </el-table-column>
          </el-table>
        </template>
      </el-table-column>

      <el-table-column label="项目名称" prop="projectName" min-width="200" show-overflow-tooltip>
        <template slot-scope="scope">{{ scope.row.projectName || '--' }}</template>
      </el-table-column>
      <el-table-column label="需求表数" prop="fileCount" width="100" align="center">
        <template slot-scope="scope">{{ scope.row.fileCount == null ? 0 : scope.row.fileCount }}</template>
      </el-table-column>
      <el-table-column label="任务数" prop="taskCount" width="90" align="center">
        <template slot-scope="scope">{{ scope.row.taskCount == null ? 0 : scope.row.taskCount }}</template>
      </el-table-column>
      <el-table-column label="项目状态" width="110" align="center">
        <template slot-scope="scope">
          <el-tag size="mini" :type="statusType(scope.row.projectStatus)">
            {{ statusLabel(scope.row.projectStatus) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="备注" prop="remark" min-width="160" show-overflow-tooltip>
        <template slot-scope="scope">{{ scope.row.remark || '--' }}</template>
      </el-table-column>
      <el-table-column label="创建人" prop="createBy" width="110" align="center">
        <template slot-scope="scope">{{ scope.row.createBy || '--' }}</template>
      </el-table-column>
      <el-table-column label="创建时间" prop="createTime" width="160" align="center">
        <template slot-scope="scope">
          <span>{{ parseTime(scope.row.createTime) }}</span>
        </template>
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
import { listProject, listProjectFiles } from '@/api/system/project'

export default {
  name: 'Project',
  data() {
    return {
      // 遮罩层
      loading: true,
      // 显示搜索条件
      showSearch: true,
      // 总条数
      total: 0,
      // 项目列表
      projectList: [],
      // 展开时按项目缓存的需求表
      filesMap: {},
      // 查询参数
      queryParams: {
        pageNum: 1,
        pageSize: 10,
        projectName: null
      }
    }
  },
  created() {
    this.getList()
  },
  methods: {
    /** 查询项目列表 */
    getList() {
      this.loading = true
      listProject(this.queryParams).then(response => {
        this.projectList = response.rows || []
        this.total = response.total || 0
        this.loading = false
      }).catch(() => {
        this.loading = false
      })
    },
    /**
     * 展开行时按需拉取项目下的需求表。
     * 加载失败也写空数组进缓存，避免每次展开都重试打后端。
     */
    onExpand(row, expandedRows) {
      if (!row || !row.projectId) return
      const isExpanded = Array.isArray(expandedRows)
        ? expandedRows.indexOf(row) > -1
        : !!expandedRows
      if (!isExpanded) return
      const pid = row.projectId
      if (this.filesMap[pid]) return
      listProjectFiles(pid, 'system').then(res => {
        this.$set(this.filesMap, pid, (res && res.data) || [])
      }).catch(() => {
        this.$set(this.filesMap, pid, [])
      })
    },
    /** 项目下的需求表（未加载时为空数组） */
    filesOf(pid) {
      return this.filesMap[pid] || []
    },
    /** 搜索按钮操作 */
    handleQuery() {
      this.queryParams.pageNum = 1
      this.getList()
    },
    /** 重置按钮操作 */
    resetQuery() {
      this.$refs.queryForm.resetFields()
      this.handleQuery()
    },
    /**
     * 状态码 → 中文。
     * 与「我的任务」页 reqStatusLabel 同一套口径（完整 6 态）。
     * 项目状态是派生的，取值域与此相同。
     */
    statusLabel(s) {
      return {
        '10': '待审核', '20': '已驳回', '30': '审核通过',
        '40': '已归档', '50': '开发中', '60': '已完成'
      }[s] || '--'
    },
    statusType(s) {
      return {
        '10': 'warning', '20': 'danger', '30': 'warning',
        '40': 'info', '50': 'primary', '60': 'success'
      }[s] || 'info'
    }
  }
}
</script>
