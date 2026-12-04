<template>
  <div class="app-container match-hide-page">
    <el-alert type="info" :closable="false" show-icon
      title="勾选的文件夹会从「文件新旧匹配」列表中隐藏，其全部子文件夹一并隐藏。" />

    <div class="toolbar">
      <el-button type="primary" size="small" icon="el-icon-check" :loading="saving"
        @click="doSave">保存</el-button>
      <span class="muted">根路径下共 {{ folders.length }} 个文件夹，已勾选 {{ selectedIds.length }} 个</span>
    </div>

    <el-table ref="table" v-loading="loading" :data="folders" size="small" border stripe
      height="560" @selection-change="onSelectionChange">
      <el-table-column type="selection" width="50" align="center" />
      <el-table-column label="文件夹" prop="folderName" min-width="220" />
      <el-table-column label="路径" prop="currentPath" min-width="320" show-overflow-tooltip />
      <el-table-column label="状态" width="110" align="center">
        <template slot-scope="scope">
          <el-tag v-if="scope.row.hidden === '1'" size="mini" type="warning" effect="plain">已隐藏</el-tag>
          <el-tag v-else size="mini" type="info" effect="plain">显示中</el-tag>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<script>
import { listHideRoots, saveHide } from '@/api/fileversion/filematch'

export default {
  name: 'MatchHide',
  data() {
    return {
      loading: false,
      saving: false,
      folders: [],
      selectedIds: []
    }
  },
  created() {
    this.getList()
  },
  methods: {
    getList() {
      this.loading = true
      listHideRoots().then(res => {
        this.folders = res.data || []
        this.loading = false
        this.$nextTick(() => this.restoreChecked())
      }).catch(() => {
        this.loading = false
      })
    },
    /** 回显：已隐藏的文件夹默认勾选 */
    restoreChecked() {
      const table = this.$refs.table
      if (!table) return
      table.clearSelection()
      this.folders.forEach(f => {
        if (f.hidden === '1') table.toggleRowSelection(f, true)
      })
      this.selectedIds = this.folders.filter(f => f.hidden === '1').map(f => f.folderId)
    },
    onSelectionChange(rows) {
      this.selectedIds = rows.map(f => f.folderId)
    },
    doSave() {
      this.saving = true
      saveHide(this.selectedIds).then(res => {
        this.saving = false
        this.$modal.msgSuccess(res.msg || '已保存')
        this.getList()
      }).catch(() => {
        this.saving = false
      })
    }
  }
}
</script>

<style scoped>
.match-hide-page .toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 12px 0 8px;
}
.match-hide-page .muted {
  color: #909399;
  font-size: 12px;
}
</style>
