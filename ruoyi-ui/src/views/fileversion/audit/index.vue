<template>
  <div class="app-container">
    <!-- 搜索区域 - 卡片化设计 -->
    <div class="filter-card">
      <div class="card-header">
        <span class="card-title">筛选条件</span>
        <el-button type="text" icon="el-icon-refresh-right" @click="resetQuery">重置筛选</el-button>
      </div>
      <el-form :inline="true" :model="queryParams" class="search-form">
        <el-form-item label="文件名称" prop="fileName">
          <el-input
            v-model="queryParams.fileName"
            placeholder="请输入文件名称"
            clearable
            @keyup.enter="handleQuery"
            prefix-icon="el-icon-document"
          />
        </el-form-item>
        <el-form-item label="审核状态">
          <el-select v-model="queryParams.auditStatus" placeholder="请选择审核状态" clearable>
            <el-option label="待审核" value="0" />
            <el-option label="已同意" value="1" />
            <el-option label="已拒绝" value="2" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="el-icon-search" @click="handleQuery">搜索</el-button>
          <el-button icon="el-icon-refresh" @click="resetQuery">重置</el-button>
        </el-form-item>
      </el-form>
    </div>

    <!-- 数据表格 - 现代风格 -->
    <div class="table-card">
      <div class="table-header">
        <span class="table-title">审核记录列表</span>
        <span class="table-stats">共 {{ total }} 条记录</span>
      </div>
      <el-table
        v-loading="loading"
        :data="dataList"
        border
        row-key="auditId"
        :default-sort="{ prop: 'createTime', order: 'descending' }"
        stripe
        highlight-current-row
        class="modern-table"
      >
        <el-table-column prop="projectName" label="项目名称" min-width="120" show-overflow-tooltip />
        <el-table-column prop="fileName" label="文件名称" min-width="200" show-overflow-tooltip />
        <el-table-column prop="versionNumber" label="版本号" min-width="100" align="center" />
        <el-table-column label="申请人" min-width="150" align="center">
          <template slot-scope="scope">
            {{ scope.row.applyUserNickName }} ({{ scope.row.applyUserName }})
          </template>
        </el-table-column>
        <el-table-column label="审核人" min-width="150" align="center">
          <template slot-scope="scope">
            <span v-if="!scope.row.auditUserName">-</span>
            <span v-else>{{ scope.row.auditUserNickName }} ({{ scope.row.auditUserName }})</span>
          </template>
        </el-table-column>
        <el-table-column prop="applyReason" label="申请理由" min-width="200" show-overflow-tooltip />
        <el-table-column prop="auditStatus" label="审核状态" min-width="100" align="center">
          <template slot-scope="scope">
            <el-tag v-if="scope.row.auditStatus === '0'" type="warning" effect="plain" size="small">待审核</el-tag>
            <el-tag v-else-if="scope.row.auditStatus === '1'" type="success" effect="plain" size="small">已同意</el-tag>
            <el-tag v-else type="danger" effect="plain" size="small">已拒绝</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="auditRemark" label="审核意见" min-width="200" show-overflow-tooltip>
          <template slot-scope="scope">
            <span v-if="!scope.row.auditRemark" class="text-placeholder">暂无</span>
            <span v-else>{{ scope.row.auditRemark }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="申请时间" min-width="160" sortable />
        <el-table-column prop="updateTime" label="审核时间" min-width="160" sortable>
          <template slot-scope="scope">
            <span v-if="!scope.row.updateTime">-</span>
            <span v-else>{{ scope.row.updateTime }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" min-width="180" align="center" fixed="right">
          <template slot-scope="scope">
            <div class="action-buttons">
              <!--
                两个按钮都是 el-button + v-if，必须各自带 key。
                否则 Vue 会把它们当同一个元素复用（详见 auditcenter 同位置的说明）。
              -->
              <el-button
                v-if="scope.row.auditStatus === '0'"
                key="btn-agree"
                size="small"
                type="success"
                plain
                icon="el-icon-check"
                @click="handleAudit(scope.row, '1')"
                v-hasPermi="['system:file:audit:audit']"
              >同意</el-button>
              <el-button
                v-if="scope.row.auditStatus === '0'"
                key="btn-reject"
                size="small"
                type="danger"
                plain
                icon="el-icon-close"
                @click="handleAudit(scope.row, '2')"
                v-hasPermi="['system:file:audit:audit']"
              >拒绝</el-button>
              <span v-if="scope.row.auditStatus !== '0'" class="disabled-text">已处理</span>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrapper">
        <pagination
          v-show="total > 0"
          :total="total"
          :page-size.sync="queryParams.pageSize"
          :page-num.sync="queryParams.pageNum"
          @pagination="getList"
        />
      </div>
    </div>

    <!-- 审核对话框 - 优化样式 -->
    <el-dialog
      :title="auditTitle"
      :visible.sync="auditDialogVisible"
      width="480px"
      center
      class="audit-dialog"
    >
      <div class="dialog-info">
        <div class="info-item">
          <span class="label">文件名称：</span>
          <span class="value">{{ currentAudit && currentAudit.fileName }}</span>
        </div>
        <div class="info-item">
          <span class="label">项目名称：</span>
          <span class="value">{{ currentAudit && currentAudit.projectName }}</span>
        </div>
        <div class="info-item">
          <span class="label">申请人：</span>
          <span class="value">{{ currentAudit && currentAudit.applyUserNickName }} ({{ currentAudit && currentAudit.applyUserName }})</span>
        </div>
      </div>
      <el-form :model="auditForm" label-width="80px" class="audit-form">
        <el-form-item label="审核意见">
          <el-input
            v-model="auditForm.auditRemark"
            type="textarea"
            :rows="4"
            placeholder="请输入审核意见（可选）"
            maxlength="200"
            show-word-limit
          />
        </el-form-item>
      </el-form>
      <div slot="footer" class="dialog-footer">
        <el-button @click="cancelAudit" size="medium">取 消</el-button>
        <el-button type="primary" @click="confirmAudit" size="medium" :loading="auditSubmitting">确 定</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import { listAudit, auditFile } from "@/api/fileversion/file";

export default {
  name: "FileAudit",
  data() {
    return {
      loading: false,
      auditSubmitting: false,
      dataList: [],
      total: 0,
      queryParams: {
        pageNum: 1,
        pageSize: 10,
        fileName: "",
        auditStatus: "",
        auditUserId: ""
      },
      auditDialogVisible: false,
      auditForm: {
        auditRemark: ""
      },
      currentAudit: null,
      currentAuditStatus: null,
      auditTitle: ""
    };
  },
  created() {
    this.initQueryParams();
    this.getList();
  },
  methods: {
    initQueryParams() {
      const roles = this.$store.getters.roles;
      const userId = this.$store.getters.id;
      if (roles && roles.length > 0 && !roles.includes('admin')) {
        this.queryParams.auditUserId = userId;
      }
    },
    getList() {
      this.loading = true;
      listAudit(this.queryParams).then(response => {
        this.dataList = response.rows;
        this.total = response.total;
        this.loading = false;
      }).catch(() => {
        this.loading = false;
      });
    },
    handleQuery() {
      this.queryParams.pageNum = 1;
      this.getList();
    },
    resetQuery() {
      const roles = this.$store.getters.roles;
      const userId = this.$store.getters.id;
      this.queryParams = {
        pageNum: 1,
        pageSize: 10,
        fileName: "",
        auditStatus: "",
        auditUserId: (roles && roles.length > 0 && !roles.includes('admin')) ? userId : ""
      };
      this.handleQuery();
    },
    handleAudit(row, status) {
      this.currentAudit = row;
      this.currentAuditStatus = status;
      this.auditTitle = status === "1" ? "同意作废申请" : "拒绝作废申请";
      this.auditForm.auditRemark = "";
      this.auditDialogVisible = true;
    },
    cancelAudit() {
      this.auditDialogVisible = false;
      this.currentAudit = null;
      this.currentAuditStatus = null;
      this.auditForm.auditRemark = "";
    },
    confirmAudit() {
      this.auditSubmitting = true;
      auditFile(this.currentAudit.auditId, this.currentAuditStatus, this.auditForm.auditRemark)
        .then(response => {
          this.$modal.msgSuccess(response.msg || "操作成功");
          this.auditDialogVisible = false;
          this.getList();
        })
        .catch(() => {})
        .finally(() => {
          this.auditSubmitting = false;
        });
    }
  }
};
</script>

<style scoped>
/* 全局容器优化 */
.app-container {
  padding: 20px;
  background-color: #f0f2f6;
  min-height: calc(100vh - 84px);
}

/* 筛选卡片样式 */
.filter-card {
  background: #ffffff;
  border-radius: 12px;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.04), 0 2px 6px rgba(0, 0, 0, 0.02);
  margin-bottom: 20px;
  overflow: hidden;
  transition: box-shadow 0.3s ease;
}

.filter-card:hover {
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.08);
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 16px 20px 8px 20px;
  border-bottom: 1px solid #f0f0f0;
}

.card-title {
  font-size: 15px;
  font-weight: 600;
  color: #1f2f3d;
  position: relative;
  padding-left: 12px;
}

.card-title::before {
  content: '';
  position: absolute;
  left: 0;
  top: 50%;
  transform: translateY(-50%);
  width: 4px;
  height: 16px;
  background: linear-gradient(135deg, #409eff, #66b1ff);
  border-radius: 2px;
}

.search-form {
  padding: 16px 20px 20px 20px;
  margin: 0;
}

/* 表单项间距优化 */
.search-form .el-form-item {
  margin-bottom: 8px;
  margin-right: 20px;
}

.search-form .el-input,
.search-form .el-select {
  width: 200px;
}

/* 表格卡片样式 */
.table-card {
  background: #ffffff;
  border-radius: 12px;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.04), 0 2px 6px rgba(0, 0, 0, 0.02);
  overflow: hidden;
}

.table-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 16px 20px;
  border-bottom: 1px solid #f0f0f0;
}

.table-title {
  font-size: 15px;
  font-weight: 600;
  color: #1f2f3d;
  position: relative;
  padding-left: 12px;
}

.table-title::before {
  content: '';
  position: absolute;
  left: 0;
  top: 50%;
  transform: translateY(-50%);
  width: 4px;
  height: 16px;
  background: linear-gradient(135deg, #409eff, #66b1ff);
  border-radius: 2px;
}

.table-stats {
  font-size: 13px;
  color: #909399;
}

/* 表格样式优化 */
.modern-table {
  margin: 0;
  font-size: 13px;
}

.modern-table ::v-deep .el-table__header-wrapper th {
  background-color: #fafbfc;
  color: #2c3e50;
  font-weight: 600;
  border-bottom: 1px solid #e9ecef;
}

.modern-table ::v-deep .el-table__body-wrapper tr:hover > td {
  background-color: #f5f7fa !important;
}

.modern-table ::v-deep .el-table--striped .el-table__body tr.el-table__row--striped td {
  background-color: #fafbfc;
}

.modern-table ::v-deep .el-table td,
.modern-table ::v-deep .el-table th {
  padding: 12px 8px;
}

.modern-table ::v-deep .el-table__body .cell {
  line-height: 1.5;
}

/* 操作按钮区域 */
.action-buttons {
  display: flex;
  gap: 10px;
  justify-content: center;
  flex-wrap: wrap;
}

.action-buttons .el-button--small {
  padding: 5px 12px;
  border-radius: 6px;
  font-size: 12px;
  transition: all 0.2s ease;
}

.action-buttons .el-button--success.is-plain {
  color: #67c23a;
  background: #f0f9eb;
  border-color: #b3e19d;
}

.action-buttons .el-button--success.is-plain:hover {
  background: #67c23a;
  border-color: #67c23a;
  color: #fff;
}

.action-buttons .el-button--danger.is-plain {
  color: #f56c6c;
  background: #fef0f0;
  border-color: #fbc4c4;
}

.action-buttons .el-button--danger.is-plain:hover {
  background: #f56c6c;
  border-color: #f56c6c;
  color: #fff;
}

.disabled-text {
  color: #c0c4cc;
  font-size: 12px;
}

/* 占位文本样式 */
.text-placeholder {
  color: #c0c4cc;
  font-style: italic;
}

/* 分页区域 */
.pagination-wrapper {
  padding: 16px 20px;
  border-top: 1px solid #f0f0f0;
  display: flex;
  justify-content: flex-end;
}

/* 对话框样式优化 */
.audit-dialog ::v-deep .el-dialog {
  border-radius: 16px;
  overflow: hidden;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.12);
}

.audit-dialog ::v-deep .el-dialog__header {
  padding: 20px 24px 12px;
  border-bottom: 1px solid #f0f0f0;
  background: #ffffff;
}

.audit-dialog ::v-deep .el-dialog__title {
  font-size: 16px;
  font-weight: 600;
  color: #1f2f3d;
}

.audit-dialog ::v-deep .el-dialog__body {
  padding: 20px 24px;
}

.audit-dialog ::v-deep .el-dialog__footer {
  padding: 12px 24px 20px;
  border-top: 1px solid #f0f0f0;
}

.dialog-info {
  background: #f8f9fa;
  border-radius: 10px;
  padding: 12px 16px;
  margin-bottom: 20px;
}

.info-item {
  display: flex;
  margin-bottom: 8px;
  font-size: 13px;
}

.info-item:last-child {
  margin-bottom: 0;
}

.info-item .label {
  width: 80px;
  color: #606266;
  font-weight: 500;
}

.info-item .value {
  color: #303133;
  flex: 1;
  word-break: break-all;
}

.audit-form ::v-deep .el-textarea__inner {
  border-radius: 8px;
  border-color: #dcdfe6;
  transition: all 0.2s;
}

.audit-form ::v-deep .el-textarea__inner:focus {
  border-color: #409eff;
  box-shadow: 0 0 0 2px rgba(64, 158, 255, 0.1);
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}

.dialog-footer .el-button {
  padding: 8px 20px;
  border-radius: 8px;
}

/* 按钮通用优化 */
.el-button--primary {
  background: linear-gradient(135deg, #409eff, #66b1ff);
  border: none;
  transition: all 0.2s ease;
}

.el-button--primary:hover {
  background: linear-gradient(135deg, #66b1ff, #79bbff);
  transform: translateY(-1px);
  box-shadow: 0 2px 8px rgba(64, 158, 255, 0.3);
}

.el-button--default {
  transition: all 0.2s ease;
}

.el-button--default:hover {
  transform: translateY(-1px);
}

/* 搜索按钮图标和间距优化 */
.el-button [class^="el-icon-"] + span {
  margin-left: 6px;
}

/* 标签样式微调 */
.el-tag--small {
  padding: 0 8px;
  height: 24px;
  line-height: 22px;
  border-radius: 12px;
}

/* 响应式调整 */
@media screen and (max-width: 768px) {
  .app-container {
    padding: 12px;
  }

  .search-form .el-form-item {
    display: block;
    margin-right: 0;
    width: 100%;
  }

  .search-form .el-input,
  .search-form .el-select {
    width: 100%;
  }

  .action-buttons {
    flex-direction: column;
    gap: 6px;
  }
}
</style>
