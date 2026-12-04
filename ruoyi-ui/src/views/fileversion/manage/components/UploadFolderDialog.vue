<template>
  <el-dialog :title="stripTopLevel ? '批量上传' : '上传文件夹'" :visible="visible" append-to-body
    :close-on-click-modal="false" custom-class="modern-dialog app-dialog"
    @update:visible="$emit('update:visible', $event)" @close="handleClose">
    <el-form ref="uploadForm" :model="form" label-width="100px">
      <el-form-item label="当前目录">
        <span style="color: #606266">{{ currentPath }}</span>
      </el-form-item>
      <el-form-item label="业务类型">
        <el-select v-model="form.tags" multiple collapse-tags placeholder="请选择">
          <el-option v-for="d in dictType" :key="d.value" :label="d.label" :value="d.value" />
        </el-select>
      </el-form-item>
      <el-form-item label="项目名称">
        <el-input v-model="form.projectName" placeholder="请输入" />
      </el-form-item>
      <el-form-item label="选择方式">
        <el-button type="primary" plain icon="el-icon-folder-opened" @click="openChooser">选择文件夹
        </el-button>
        <input ref="folderInput" type="file" style="display:none" webkitdirectory directory multiple
          @change="$emit('folder-selected', $event)" />
      </el-form-item>
      <el-form-item v-if="folderTree.length" label="目录结构">
        <el-tree :data="folderTree" node-key="path" default-expand-all class="dir-tree">
          <template slot-scope="{ data }">
            <span class="dir-tree-node">
              <i class="el-icon-folder" style="color:#FFC107;margin-right:4px;"></i>
              <el-input v-model="data.newName" size="mini" class="dir-tree-input" placeholder="目录名" />
            </span>
          </template>
        </el-tree>
      </el-form-item>
      <el-table v-if="selectedFolderFiles.length" :data="selectedFolderFiles" size="mini" max-height="180">
        <el-table-column label="路径" show-overflow-tooltip>
          <template slot-scope="s">{{ fileNewDir(s.row) ? '/' + fileNewDir(s.row) : '(根目录)' }}</template>
        </el-table-column>
        <el-table-column label="文件名">
          <template slot-scope="s">
            <el-input v-model="s.row.newBaseName" size="mini" placeholder="文件名" />
            <span v-if="s.row.ext" style="margin-left:4px;color:#909399;">.{{ s.row.ext }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="size" label="大小" width="90">
          <template slot-scope="s">{{ formatFileSize(s.row.size) }}</template>
        </el-table-column>
      </el-table>
      <el-form-item label="备注">
        <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="1000" show-word-limit />
      </el-form-item>
    </el-form>
    <div slot="footer">
      <el-button type="success" icon="el-icon-upload" :disabled="!selectedFolderFiles.length || uploading"
        @click="$emit('submit')">
        确认上传
      </el-button>
      <el-button icon="el-icon-close" @click="$emit('update:visible', false)">取消</el-button>
    </div>
  </el-dialog>
</template>

<script>
/**
 * 上传文件夹弹窗：选择整个文件夹后按目录结构预览，
 * 支持逐级改目录名、逐个改文件名（改的是父页面共享的目录节点与文件项）。
 * 批量上传时剥去所选文件夹的第一层目录，因此标题显示为「批量上传」。
 */
import { formatFileSize } from '@/utils/fileversion/format'

export default {
  name: 'UploadFolderDialog',
  props: {
    visible: {
      type: Boolean,
      default: false
    },
    // 父页面的 folderFormData：tags / projectName / remark，直接改共享引用
    form: {
      type: Object,
      required: true
    },
    currentPath: {
      type: String,
      default: '/'
    },
    folderTree: {
      type: Array,
      default: () => []
    },
    selectedFolderFiles: {
      type: Array,
      default: () => []
    },
    stripTopLevel: {
      type: Boolean,
      default: false
    },
    uploading: {
      type: Boolean,
      default: false
    },
    dictType: {
      type: Array,
      default: () => []
    },
    // 父页面的 getFileNewDir：按目录树当前名称算出文件的新目录
    fileNewDir: {
      type: Function,
      required: true
    }
  },
  watch: {
    // 父页面打开弹窗时清空 input 的值：文件夹 input 的 ref 已移入本组件，
    // 父页面的重置不再生效，否则再次选择同一个文件夹不会触发 change
    visible(val) {
      if (val) {
        this.$nextTick(this.resetFolderInput)
      }
    }
  },
  methods: {
    formatFileSize,
    // 文件选择框在本组件内，直接点它；父页面的 openFolderChooser 依赖的 ref 已随组件迁移，
    // 因此这里先本地打开，再 emit 供父页面感知
    openChooser() {
      this.$emit('choose-folder')
      if (this.$refs.folderInput) {
        this.$refs.folderInput.click()
      }
    },
    // 清空 input 的值，保证再次选择同一个文件夹仍会触发 change
    resetFolderInput() {
      if (this.$refs.folderInput) {
        this.$refs.folderInput.value = ''
      }
    },
    handleClose() {
      this.resetFolderInput()
      this.$emit('close')
    }
  }
}
</script>

<style scoped>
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
  color: rgba(255, 255, 255, 0.8);
}

.modern-dialog >>> .el-dialog__headerbtn .el-dialog__close:hover {
  color: #fff;
}

.modern-dialog >>> .el-dialog__body {
  padding: 24px;
}

.modern-dialog >>> .el-dialog__footer {
  padding: 16px 24px;
  border-top: 1px solid var(--border);
}

/* 上传目录树重命名 */
.dir-tree {
  max-height: 180px;
  overflow: auto;
  width: 100%;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  padding: 6px;
}

.dir-tree-node {
  display: flex;
  align-items: center;
}

.dir-tree-input {
  width: 170px;
}
</style>
