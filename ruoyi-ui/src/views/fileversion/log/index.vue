<template>
  <div class="app-container file-oper-log">

    <!-- 搜索区域 -->
    <div class="search-section">
      <el-form :model="queryParams" ref="queryForm" size="small" :inline="true" v-show="showSearch" label-width="80px">
        <el-form-item label="项目名称" prop="projectName">
          <el-input v-model="queryParams.projectName" placeholder="搜索项目..." clearable @keyup.enter.native="handleQuery" class="modern-input"/>
        </el-form-item>
        <el-form-item label="业务类型" prop="businessType">
          <el-select v-model="queryParams.businessType" placeholder="全部类型" clearable class="modern-select">
            <el-option v-for="d in dict.type.sys_business_type" :key="d.value" :label="d.label" :value="d.value"/>
          </el-select>
        </el-form-item>
        <el-form-item label="文件名称" prop="fileName">
          <el-input v-model="queryParams.fileName" placeholder="搜索文件..." clearable @keyup.enter.native="handleQuery" prefix-icon="el-icon-search" class="modern-input"/>
        </el-form-item>
        <el-form-item label="操作类型" prop="operType">
          <el-select v-model="queryParams.operType" placeholder="全部类型" clearable class="modern-select">
            <el-option label="上传" value="upload"/>
            <el-option label="下载" value="download"/>
            <el-option label="删除" value="delete"/>
            <el-option label="修改路径" value="move"/>
            <el-option label="设置标签" value="set_tag"/>
            <el-option label="上传版本" value="upload_version"/>
            <el-option label="下载版本" value="download_version"/>
            <el-option label="删除版本" value="delete_version"/>
            <el-option label="作废文件" value="invalid"/>
            <el-option label="作废版本" value="invalid_version"/>
            <el-option label="取消作废文件" value="restore"/>
            <el-option label="取消作废版本" value="restore_version"/>
            <el-option label="提交作废申请" value="audit_apply"/>
            <el-option label="作废审核通过" value="audit_pass"/>
            <el-option label="作废审核驳回" value="audit_reject"/>
            <el-option label="上传审核通过" value="check_pass"/>
            <el-option label="上传审核驳回" value="check_reject"/>
            <el-option label="重新提交" value="resubmit"/>
            <el-option label="归档入库" value="archive"/>
            <el-option label="派发开发" value="assign"/>
            <el-option label="标记完成" value="finish"/>
            <el-option label="替换附件" value="replace_file"/>
          </el-select>
        </el-form-item>
        <el-form-item label="操作人" prop="operUserName">
          <el-input v-model="queryParams.operUserName" placeholder="输入操作人" clearable @keyup.enter.native="handleQuery" class="modern-input"/>
        </el-form-item>
        <el-form-item label="操作时间" prop="dateRange">
          <el-date-picker v-model="dateRange" type="daterange" range-separator="至" start-placeholder="开始日期" end-placeholder="结束日期" value-format="yyyy-MM-dd" class="modern-date"/>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="el-icon-search" size="small" @click="handleQuery" class="btn-search">搜索</el-button>
          <el-button icon="el-icon-refresh" size="small" @click="resetQuery" class="btn-reset">重置</el-button>
        </el-form-item>
      </el-form>
    </div>

    <!-- 统计卡片 -->
    <div class="stats-row">
      <div class="stat-card">
        <div class="stat-icon upload"><i class="el-icon-upload2"></i></div>
        <div class="stat-info">
          <div class="stat-value">{{ uploadCount }}</div>
          <div class="stat-label">上传次数</div>
        </div>
      </div>
      <div class="stat-card">
        <div class="stat-icon download"><i class="el-icon-download"></i></div>
        <div class="stat-info">
          <div class="stat-value">{{ downloadCount }}</div>
          <div class="stat-label">下载次数</div>
        </div>
      </div>
      <div class="stat-card">
        <div class="stat-icon total"><i class="el-icon-document"></i></div>
        <div class="stat-info">
          <div class="stat-value">{{ total }}</div>
          <div class="stat-label">操作总数</div>
        </div>
      </div>
    </div>


    <!-- 操作栏 -->
    <div class="toolbar-section">
      <div class="toolbar-left">
        <el-button type="danger" icon="el-icon-delete" size="small" :disabled="multiple" @click="handleDelete" v-hasPermi="['system:file:operlog:remove']" class="btn-danger">批量删除</el-button>
        <el-button type="danger" plain icon="el-icon-delete" size="small" @click="handleClean" v-hasPermi="['system:file:operlog:remove']" class="btn-clean">清空</el-button>
        <el-button type="warning" icon="el-icon-download" size="small" @click="handleExport" v-hasPermi="['system:file:operlog:export']" class="btn-export">导出</el-button>
      </div>
      <div class="toolbar-right">
        <div class="view-toggle">
          <el-tooltip content="列表视图" placement="top">
            <button :class="['toggle-btn', viewMode === 'list' ? 'active' : '']" @click="switchView('list')"><i class="el-icon-menu"></i></button>
          </el-tooltip>
          <el-tooltip content="卡片视图" placement="top">
            <button :class="['toggle-btn', viewMode === 'card' ? 'active' : '']" @click="switchView('card')"><i class="el-icon-s-grid"></i></button>
          </el-tooltip>
        </div>
        <right-toolbar :showSearch.sync="showSearch" @queryTable="getList"/>
      </div>
    </div>

    <!-- 列表视图 (新) -->
    <div v-if="viewMode === 'list'" class="list-view" v-loading="loading">
      <el-table ref="listTable" :data="logList" @selection-change="handleSelectionChange" row-key="operId" border stripe class="modern-table">
        <el-table-column type="selection" width="55" align="center" />

        <el-table-column label="操作类型" prop="operType" width="100" align="center">
          <template slot-scope="scope">
            <el-tag :type="getOperTagType(scope.row.operType)" size="small" effect="dark">
              <i :class="getOperIcon(scope.row.operType)" style="margin-right:4px"></i>
              {{ getOperTypeShortLabel(scope.row.operType) }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="项目名称" prop="fileName" min-width="150" show-overflow-tooltip>
          <template slot-scope="scope">
            <span class="file-name-link">{{ scope.row.projectName}}</span>
          </template>
        </el-table-column>

        <el-table-column label="业务类型" prop="fileName" min-width="150" show-overflow-tooltip>
          <template slot-scope="scope">
            <span class="file-name-link">{{ scope.row.businessTypeName}}</span>
          </template>
        </el-table-column>

        <el-table-column label="文件名称" prop="fileName" min-width="300" show-overflow-tooltip>
          <template slot-scope="scope">
            <span class="file-name-link">{{ scope.row.fileName }}</span>
          </template>
        </el-table-column>
        <el-table-column label="版本号" prop="versionNumber" width="90" align="center">
          <template slot-scope="scope">
            <span class="version-badge">v{{ scope.row.versionNumber }}</span>
          </template>
        </el-table-column>
        <el-table-column label="文件大小" prop="fileSize" width="110" align="right">
          <template slot-scope="scope">
            {{ formatFileSize(scope.row.fileSize) }}
          </template>
        </el-table-column>
        <el-table-column label="操作人" prop="operUserNickName" min-width="90" show-overflow-tooltip>
          <template slot-scope="scope">
            {{ scope.row.operUserNickName || '--' }}({{ scope.row.operUserName }})
          </template>
        </el-table-column>
        <el-table-column label="IP地址" prop="operIp" width="140" align="center" />
        <el-table-column label="操作时间" width="170" align="center">
          <template slot-scope="scope">
            <span>{{ parseTime(scope.row.operTime, '{y}-{m}-{d} {h}:{i}:{s}') }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" align="center" fixed="right">
          <template slot-scope="scope">
            <el-button type="text" size="small" @click="handleDetail(scope.row)" class="detail-btn"
              v-hasPermi="['system:file:operlog:query']">详情</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="logList.length === 0 && !loading" class="empty-table-placeholder">
        <i class="el-icon-document"></i>
        <p>暂无操作记录</p>
      </div>
    </div>

    <!-- 卡片视图 -->
    <div v-if="viewMode === 'card'" class="card-view" v-loading="loading">
      <div v-if="logList.length === 0 && !loading" class="empty-state">
        <i class="el-icon-document"></i>
        <p>暂无操作记录</p>
      </div>
      <div v-for="log in logList" :key="log.operId" :class="['log-card', log.operType]">
        <div class="log-card-top">
          <div :class="['log-type-badge', log.operType]">
            <i :class="getOperIcon(log.operType)"></i>
          </div>
          <div class="log-card-title">
            <div class="log-file-name">{{ log.fileName }}</div>
            <el-tag :type="getOperTagType(log.operType)" size="mini" effect="dark">
              {{ getOperTypeShortLabel(log.operType) }}
            </el-tag>
          </div>
          <el-checkbox :value="ids.includes(log.operId)" @change="toggleSelect(log)" class="log-check"/>
        </div>
        <div class="log-card-body">
          <div class="log-info-row" v-if="log.projectName">
            <span><i class="el-icon-office-building"></i> {{ log.projectName }}</span>
            <span v-if="log.businessType"><i class="el-icon-collection-tag"></i> {{ log.businessTypeName }}</span>
          </div>
          <div class="log-info-row">
            <span><i class="el-icon-user"></i> {{ log.operUserNickName || '--' }}({{ log.operUserName }})</span>
          </div>
          <div class="log-info-row">
            <span><i class="el-icon-monitor"></i> {{ log.operIp }}</span>
          </div>
          <div class="log-info-row">
            <span><i class="el-icon-document"></i> {{ formatFileSize(log.fileSize) }}</span>
            <span><i class="el-icon-collection-tag"></i> v{{ log.versionNumber }}</span>
          </div>

        </div>
        <div class="log-card-footer">
          <span class="log-time"><i class="el-icon-time"></i> {{ parseTime(log.operTime, '{y}-{m}-{d} {h}:{i}:{s}') }}</span>
          <el-button type="text" size="mini" @click="handleDetail(log)" class="detail-btn"
            v-hasPermi="['system:file:operlog:query']">详情 <i class="el-icon-arrow-right"></i></el-button>
        </div>
      </div>
    </div>

    <pagination v-show="total>0" :total="total" :page.sync="queryParams.pageNum" :limit.sync="queryParams.pageSize" @pagination="getList"/>

    <!-- 详情对话框 -->
    <el-dialog title="操作详情" :visible.sync="detailVisible" width="560px" append-to-body custom-class="modern-dialog detail-dialog">
      <div class="detail-content" v-if="detailData">
        <div :class="['detail-type-banner', detailData.operType]">
          <i :class="getOperIcon(detailData.operType)"></i>
          <span>{{ getOperTypeLabel(detailData.operType) }}</span>
        </div>
        <div class="detail-grid">
          <div class="detail-row">
            <span class="detail-label">项目名称</span>
            <span class="detail-value">{{ detailData.projectName || '--' }}</span>
          </div>
          <div class="detail-row">
            <span class="detail-label">业务类型</span>
            <span class="detail-value">{{ detailData.businessTypeName || '--' }}</span>
          </div>
          <div class="detail-row">
            <span class="detail-label">文件名称</span>
            <span class="detail-value">{{ detailData.fileName }}</span>
          </div>
          <div class="detail-row">
            <span class="detail-label">版本号</span>
            <span class="detail-value">v{{ detailData.versionNumber }}</span>
          </div>
          <div class="detail-row">
            <span class="detail-label">文件大小</span>
            <span class="detail-value">{{ formatFileSize(detailData.fileSize) }}</span>
          </div>
          <div class="detail-row">
            <span class="detail-label">操作人</span>
            <span class="detail-value">{{ detailData.operUserNickName || '--' }}({{ detailData.operUserName }})</span>
          </div>
          <div class="detail-row">
            <span class="detail-label">操作IP</span>
            <span class="detail-value">{{ detailData.operIp }}</span>
          </div>
          <div class="detail-row">
            <span class="detail-label">操作时间</span>
            <span class="detail-value">{{ parseTime(detailData.operTime, '{y}-{m}-{d} {h}:{i}:{s}') }}</span>
          </div>
          <div class="detail-row" v-if="detailData.remark">
            <span class="detail-label">备注</span>
            <span class="detail-value">{{ detailData.remark }}</span>
          </div>
        </div>
      </div>
      <div slot="footer">
        <el-button @click="detailVisible = false" icon="el-icon-close">关闭</el-button>
      </div>
    </el-dialog>
  </div>
</template>


<script>
import { listFileOperLog, delFileOperLog, delFileOperLogs, statsFileOperLog, cleanFileOperLog } from '@/api/fileversion/fileOperLog'
export default {
  name: 'FileOperLog',
  dicts: ['sys_business_type'],
  data() {
    return {
      loading: true, ids: [], multiple: true, total: 0, logList: [], showSearch: true,
      dateRange: [], viewMode: 'list',  // 默认改为列表视图
      queryParams: { pageNum: 1, pageSize: 10, projectName: null, businessType: null, fileName: null, operType: null, operUserName: null, params: { beginTime: null, endTime: null }},
      detailVisible: false, detailData: null,
      uploadCount: 0, downloadCount: 0
    }
  },
  created() {
    const end = new Date(), start = new Date(); start.setDate(end.getDate() - 7)
    this.dateRange = [this.parseTime(start, '{y}-{m}-{d}'), this.parseTime(end, '{y}-{m}-{d}')]
    this.queryParams.params.beginTime = this.dateRange[0]; this.queryParams.params.endTime = this.dateRange[1]
    this.getList()
    this.getStats()
  },
  methods: {
    getOperTypeLabel(operType) {
      const typeMap = {
        'upload': '上传文件',
        'download': '下载文件',
        'delete': '删除文件',
        'invalid': '作废文件',
        'restore': '取消作废文件',
        'upload_version': '上传版本',
        'download_version': '下载版本',
        'delete_version': '删除版本',
        'invalid_version': '作废版本',
        'restore_version': '取消作废版本',
        'delete_file': '删除文件夹',
        'move': '修改路径',
        'set_tag': '设置标签',
        'audit_apply': '提交作废申请',
        'audit_pass': '作废审核通过',
        'audit_reject': '作废审核驳回',
        'check_pass': '上传审核通过',
        'check_reject': '上传审核驳回',
        'resubmit': '重新提交',
        'archive': '归档入库',
        'assign': '派发开发',
        'finish': '标记完成',
        'replace_file': '替换附件'
      }
      return typeMap[operType] || '未知操作'
    },
    getOperIcon(operType) {
      const iconMap = {
        'upload': 'el-icon-upload2',
        'download': 'el-icon-download',
        'delete': 'el-icon-delete',
        'invalid': 'el-icon-lock',
        'restore': 'el-icon-unlock',
        'upload_version': 'el-icon-upload2',
        'download_version': 'el-icon-download',
        'delete_version': 'el-icon-delete',
        'invalid_version': 'el-icon-lock',
        'restore_version': 'el-icon-unlock',
        'delete_file': 'el-icon-folder-delete',
        'move': 'el-icon-rank',
        'set_tag': 'el-icon-price-tag',
        'audit_apply': 'el-icon-document-add',
        'audit_pass': 'el-icon-check',
        'audit_reject': 'el-icon-close',
        'check_pass': 'el-icon-s-check',
        'check_reject': 'el-icon-circle-close',
        'resubmit': 'el-icon-refresh-left',
        'archive': 'el-icon-folder-opened',
        'assign': 'el-icon-s-promotion',
        'finish': 'el-icon-circle-check',
        'replace_file': 'el-icon-upload2'
      }

      console.log(iconMap[operType] || 'el-icon-help')

      return iconMap[operType] || 'el-icon-help'
    },
    getOperTagType(operType) {
      const typeMap = {
        'upload': 'success',
        'download': 'primary',
        'delete': 'danger',
        'invalid': 'warning',
        'restore': 'success',
        'upload_version': 'success',
        'download_version': 'primary',
        'delete_version': 'danger',
        'invalid_version': 'warning',
        'restore_version': 'success',
        'delete_file': 'danger',
        'move': 'primary',
        'set_tag': 'info',
        'audit_apply': 'warning',
        'audit_pass': 'success',
        'audit_reject': 'danger',
        'check_pass': 'success',
        'check_reject': 'danger',
        'resubmit': 'warning',
        'archive': 'success',
        'assign': 'primary',
        'finish': 'success',
        'replace_file': 'warning'
      }
      return typeMap[operType] || 'default'
    },
    getOperTypeShortLabel(operType) {
      const labelMap = {
        'upload': '上传',
        'download': '下载',
        'delete': '删除',
        'invalid': '作废',
        'restore': '取消作废',
        'upload_version': '上传版本',
        'download_version': '下载版本',
        'delete_version': '删除版本',
        'invalid_version': '作废版本',
        'restore_version': '恢复版本',
        'delete_file': '删除文件夹',
        'move': '改路径',
        'set_tag': '设标签',
        'audit_apply': '作废申请',
        'audit_pass': '作废通过',
        'audit_reject': '作废驳回',
        'check_pass': '审核通过',
        'check_reject': '审核驳回',
        'resubmit': '重新提交',
        'archive': '归档',
        'assign': '派发',
        'finish': '完成',
        'replace_file': '替换附件'
      }
      return labelMap[operType] || '未知'
    },
    getList() {
      this.loading = true
      listFileOperLog(this.queryParams).then(res => {
        this.logList = res.rows; this.total = res.total; this.loading = false
      })
    },
    getStats() {
      statsFileOperLog(this.queryParams).then(res => {
        this.uploadCount = res.data.uploadCount || 0
        this.downloadCount = res.data.downloadCount || 0
        // 注意：外部总数字段可能来源于统计接口，但也可直接用分页total，为了统计卡片显示一致性，这里再次赋值
        if (res.data.total !== undefined) this.total = res.data.total
      })
    },
    handleQuery() {
      this.queryParams.pageNum = 1;
      if (this.dateRange && this.dateRange.length === 2) {
        this.queryParams.params.beginTime = this.dateRange[0]; this.queryParams.params.endTime = this.dateRange[1];
      } else {
        this.queryParams.params.beginTime = null; this.queryParams.params.endTime = null;
      }
      this.getList();
      this.getStats();
      // 查询后重置选中状态
      this.clearSelection();
    },
    resetQuery() { this.dateRange = []; this.resetForm('queryForm'); this.queryParams.params.beginTime = null; this.queryParams.params.endTime = null; this.handleQuery() },
    formatFileSize(s) { if (!s) return '0 B'; const k = 1024, m = ['B', 'KB', 'MB', 'GB'], i = Math.floor(Math.log(s) / Math.log(k)); return (s / Math.pow(k, i)).toPrecision(3) + ' ' + m[i] },
    toggleSelect(item) {
      const idx = this.ids.indexOf(item.operId);
      if (idx > -1) { this.ids.splice(idx, 1); } else { this.ids.push(item.operId); }
      this.multiple = this.ids.length === 0;
    },
    // 表格视图专用：处理选中变化
    handleSelectionChange(selection) {
      this.ids = selection.map(item => item.operId);
      this.multiple = this.ids.length === 0;
    },
    // 清空所有选中（兼容表格和卡片）
    clearSelection() {
      this.ids = [];
      this.multiple = true;
      // 如果当前是列表视图且表格已渲染，清除表格选中状态
      if (this.viewMode === 'list' && this.$refs.listTable) {
        this.$refs.listTable.clearSelection();
      }
    },
    // 切换视图时重置选中状态
    switchView(mode) {
      this.viewMode = mode;
      this.clearSelection();
    },
    handleDetail(row) { this.detailData = row; this.detailVisible = true },
    handleDelete(row) {
      const operIds = row.operId ? [row.operId] : this.ids;
      if (!operIds.length) {
        this.$message.warning('请选择要删除的记录');
        return;
      }
      const deleteFn = row.operId ? delFileOperLog(operIds[0]) : delFileOperLogs(operIds);
      this.$modal.confirm('确认删除选中的操作记录？').then(() => deleteFn).then(() => {
        this.getList();
        this.getStats();
        this.clearSelection();
        this.$message.success('删除成功');
      }).catch(() => {});
    },
    handleClean() {
      this.$modal.confirm('确认清空全部操作记录？此操作不可恢复！').then(() => {
        return cleanFileOperLog();
      }).then(() => {
        this.getList();
        this.getStats();
        this.clearSelection();
        this.$message.success('清空成功');
      }).catch(() => {});
    },
    handleExport() {
      this.download('system/file/operlog/export', { ...this.queryParams }, `操作记录_${new Date().getTime()}.xlsx`)
    }
  }
}
</script>

<style scoped>
/* =========================================
   1. CSS 变量
   ========================================= */
.file-oper-log {
  --primary: #4F6EF7;
  --primary-light: #7B93FA;
  --primary-bg: rgba(79, 110, 247, 0.08);
  --success: #36B37E;
  --success-bg: rgba(54, 179, 126, 0.08);
  --warning: #FFAB00;
  --danger: #FF5630;
  --info: #6B778C;
  --bg: #F4F5F7;
  --card-bg: #FFFFFF;
  --text-primary: #172B4D;
  --text-secondary: #5E6C84;
  --text-light: #8993A4;
  --border: #DFE1E6;
  --shadow-sm: 0 1px 3px rgba(23, 43, 77, 0.06);
  --shadow-md: 0 4px 12px rgba(23, 43, 77, 0.08);
  --shadow-lg: 0 8px 24px rgba(23, 43, 77, 0.12);
  --radius: 10px;
  --radius-sm: 6px;
  padding: 20px;
  background: var(--bg);
  min-height: calc(100vh - 40px);
}

/* =========================================
   2. 搜索区域 (保持不变)
   ========================================= */
.search-section {
  background: var(--card-bg);
  border-radius: var(--radius);
  padding: 20px 24px 8px;
  margin-bottom: 16px;
  box-shadow: var(--shadow-sm);
}
.search-section .el-form-item { margin-bottom: 12px; }
.modern-input >>> .el-input__inner,
.modern-select >>> .el-input__inner,
.modern-date >>> .el-input__inner {
  border-radius: var(--radius-sm);
  border-color: var(--border);
  transition: all 0.25s;
}
.modern-input >>> .el-input__inner:focus,
.modern-select >>> .el-input__inner:focus,
.modern-date >>> .el-input__inner:focus {
  border-color: var(--primary);
  box-shadow: 0 0 0 3px var(--primary-bg);
}
.btn-search {
  background: var(--primary) !important;
  border-color: var(--primary) !important;
  border-radius: var(--radius-sm) !important;
  padding: 8px 20px !important;
}
.btn-search:hover { opacity: 0.9; }
.btn-reset {
  border-radius: var(--radius-sm) !important;
  border-color: var(--border) !important;
  color: var(--text-secondary) !important;
}
.btn-reset:hover { color: var(--primary); border-color: var(--primary-light) !important; }

/* =========================================
   3. 统计卡片 (保持不变)
   ========================================= */
.stats-row {
  display: flex;
  gap: 16px;
  margin-bottom: 16px;
}
.stat-card {
  flex: 1;
  background: var(--card-bg);
  border-radius: var(--radius);
  padding: 20px 24px;
  box-shadow: var(--shadow-sm);
  display: flex;
  align-items: center;
  gap: 16px;
  transition: all 0.3s;
}
.stat-card:hover {
  box-shadow: var(--shadow-md);
  transform: translateY(-2px);
}
.stat-icon {
  width: 48px;
  height: 48px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 22px;
}
.stat-icon.upload {
  background: var(--success-bg);
  color: var(--success);
}
.stat-icon.download {
  background: var(--primary-bg);
  color: var(--primary);
}
.stat-icon.total {
  background: rgba(255, 171, 0, 0.08);
  color: var(--warning);
}
.stat-value {
  font-size: 24px;
  font-weight: 700;
  color: var(--text-primary);
  line-height: 1;
}
.stat-label {
  font-size: 13px;
  color: var(--text-light);
  margin-top: 4px;
}

/* =========================================
   4. 工具栏 (微调)
   ========================================= */
.toolbar-section {
  background: var(--card-bg);
  border-radius: var(--radius);
  padding: 12px 24px;
  margin-bottom: 16px;
  box-shadow: var(--shadow-sm);
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.toolbar-left { display: flex; align-items: center; gap: 12px; }
.toolbar-right { display: flex; align-items: center; gap: 12px; }
.btn-danger {
  background: var(--danger) !important;
  border-color: var(--danger) !important;
  border-radius: var(--radius-sm) !important;
}
.btn-export {
  border-radius: var(--radius-sm) !important;
}
.view-toggle {
  display: flex;
  background: var(--bg);
  border-radius: var(--radius-sm);
  padding: 2px;
}
.toggle-btn {
  border: none;
  background: transparent;
  padding: 6px 10px;
  border-radius: 4px;
  cursor: pointer;
  font-size: 16px;
  color: var(--text-light);
  transition: all 0.2s;
}
.toggle-btn.active {
  background: var(--card-bg);
  color: var(--primary);
  box-shadow: var(--shadow-sm);
}
.toggle-btn:hover:not(.active) { color: var(--text-secondary); }

/* =========================================
   5. 列表视图 (新增表格样式)
   ========================================= */
.list-view {
  background: var(--card-bg);
  border-radius: var(--radius);
  box-shadow: var(--shadow-sm);
  overflow: hidden;
  margin-bottom: 16px;
}
.modern-table {
  border-radius: var(--radius);
  overflow: hidden;
}
.modern-table >>> .el-table__header th {
  background-color: #F8F9FA;
  color: var(--text-secondary);
  font-weight: 600;
  border-bottom: 1px solid var(--border);
}
.modern-table >>> .el-table__body tr:hover > td {
  background-color: rgba(79, 110, 247, 0.04);
}
.modern-table >>> .el-table__body tr.current-row > td {
  background-color: var(--primary-bg);
}
.modern-table >>> .el-table__body td {
  border-bottom: 1px solid var(--border);
  color: var(--text-primary);
}
.version-badge {
  background: var(--bg);
  padding: 2px 8px;
  border-radius: 20px;
  font-size: 12px;
  font-weight: 500;
  color: var(--text-secondary);
}
.file-name-link {
  font-weight: 500;
}
.empty-table-placeholder {
  text-align: center;
  padding: 60px 20px;
  color: var(--text-light);
}
.empty-table-placeholder i {
  font-size: 64px;
  color: var(--border);
  margin-bottom: 16px;
  display: block;
}
.empty-table-placeholder p {
  font-size: 16px;
  margin: 0;
}

/* =========================================
   6. 卡片视图 (保留原有样式)
   ========================================= */
.card-view {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: 16px;
  min-height: 200px;
  margin-bottom: 16px;
}
.log-card {
  background: var(--card-bg);
  border-radius: var(--radius);
  box-shadow: var(--shadow-sm);
  overflow: hidden;
  transition: all 0.3s;
  border: 1px solid var(--border);
}
.log-card:hover {
  box-shadow: var(--shadow-lg);
  transform: translateY(-2px);
}
.log-card.upload { border-top: 3px solid var(--success); }
.log-card.download { border-top: 3px solid var(--primary); }
.log-card-top {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px 20px 12px;
}
.log-type-badge {
  width: 36px;
  height: 36px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
  color: #fff;
  flex-shrink: 0;
}
.log-type-badge.upload {
  background: linear-gradient(135deg, #36B37E, #57D9A3);
}
.log-type-badge.download {
  background: linear-gradient(135deg, #4F6EF7, #7B93FA);
}
.log-card-title {
  flex: 1;
  min-width: 0;
}
.log-file-name {
  font-weight: 600;
  color: var(--text-primary);
  font-size: 14px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  margin-bottom: 4px;
}
.log-check { flex-shrink: 0; }
.log-card-body {
  padding: 0 20px 12px;
}
.log-info-row {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
  color: var(--text-secondary);
  margin-bottom: 6px;
}
.log-info-row i { margin-right: 4px; color: var(--text-light); }
.log-card-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 20px;
  border-top: 1px solid var(--border);
  background: rgba(244, 245, 247, 0.5);
}
.log-time {
  font-size: 12px;
  color: var(--text-light);
}
.log-time i { margin-right: 4px; }

/* 空状态 (卡片视图) */
.empty-state {
  grid-column: 1 / -1;
  text-align: center;
  padding: 60px 20px;
  color: var(--text-light);
}
.empty-state i {
  font-size: 64px;
  color: var(--border);
  margin-bottom: 16px;
  display: block;
}
.empty-state p { font-size: 16px; margin: 0; }

/* =========================================
   7. 对话框美化 (保持不变)
   ========================================= */
.modern-dialog >>> .el-dialog {
  border-radius: var(--radius) !important;
  overflow: hidden;
}
.modern-dialog >>> .el-dialog__header {
  background: linear-gradient(135deg, var(--primary), var(--primary-light));
  padding: 16px 24px;
}
.modern-dialog >>> .el-dialog__title {
  color: #fff;
  font-weight: 600;
}
.modern-dialog >>> .el-dialog__headerbtn .el-dialog__close {
  color: rgba(255,255,255,0.8);
}
.modern-dialog >>> .el-dialog__headerbtn .el-dialog__close:hover {
  color: #fff;
}
.modern-dialog >>> .el-dialog__body {
  padding: 0;
}
.modern-dialog >>> .el-dialog__footer {
  padding: 16px 24px;
  border-top: 1px solid var(--border);
}
.detail-content {
  padding: 0;
}
.detail-type-banner {
  padding: 24px;
  display: flex;
  align-items: center;
  gap: 12px;
  color: #fff;
  font-size: 18px;
  font-weight: 600;
}
.detail-type-banner.upload {
  background: linear-gradient(135deg, #36B37E, #57D9A3);
}
.detail-type-banner.download {
  background: linear-gradient(135deg, #4F6EF7, #7B93FA);
}
.detail-type-banner.delete,
.detail-type-banner.delete_version,
.detail-type-banner.delete_file {
  background: linear-gradient(135deg, #E53935, #FF7070);
}
.detail-type-banner.invalid,
.detail-type-banner.invalid_version {
  background: linear-gradient(135deg, #F59E0B, #FBBF24);
}
.detail-type-banner.restore,
.detail-type-banner.restore_version {
  background: linear-gradient(135deg, #10B981, #34D399);
}
.detail-type-banner.upload_version {
  background: linear-gradient(135deg, #36B37E, #57D9A3);
}
.detail-type-banner.download_version {
  background: linear-gradient(135deg, #4F6EF7, #7B93FA);
}
.detail-type-banner i {
  font-size: 28px;
}
.detail-grid {
  padding: 24px;
}
.detail-row {
  display: flex;
  align-items: flex-start;
  padding: 12px 0;
  border-bottom: 1px solid var(--border);
}
.detail-row:last-child { border-bottom: none; }
.detail-label {
  width: 100px;
  flex-shrink: 0;
  font-size: 14px;
  color: var(--text-light);
  font-weight: 500;
}
.detail-value {
  flex: 1;
  font-size: 14px;
  color: var(--text-primary);
  word-break: break-all;
}

/* =========================================
   8. 标签美化 & 分页 (保持一致)
   ========================================= */
.el-tag {
  border-radius: 4px !important;
  border: none !important;
  font-weight: 500;
}
.el-tag--success { background: rgba(54, 179, 126, 0.1) !important; color: var(--success) !important; }
.el-tag--danger { background: rgba(255, 86, 48, 0.1) !important; color: var(--danger) !important; }
.el-tag--warning { background: rgba(255, 171, 0, 0.1) !important; color: var(--warning) !important; }
.el-tag--primary { background: var(--primary-bg) !important; color: var(--primary) !important; }
.el-tag--info { background: rgba(107, 119, 140, 0.1) !important; color: var(--info) !important; }

.pagination-container {
  margin-top: 16px;
  padding: 16px;
  background: var(--card-bg);
  border-radius: var(--radius);
  box-shadow: var(--shadow-sm);
}
</style>
