<template>
  <el-dialog title="上传文件" :visible="visible" append-to-body :close-on-click-modal="false"
    custom-class="modern-dialog app-dialog" @update:visible="$emit('update:visible', $event)" @close="handleClose">
    <el-form ref="singleUploadForm" :model="form" label-width="100px">
      <el-form-item v-if="!currentDirId" label="业务类型">
        <el-select v-model="form.tags" multiple collapse-tags placeholder="请选择">
          <el-option v-for="d in dictType" :key="d.value" :label="d.label" :value="d.value" />
        </el-select>
      </el-form-item>
      <el-form-item v-if="!currentDirId" label="项目名称">
        <el-input v-model="form.projectName" placeholder="请输入" />
      </el-form-item>
      <el-form-item v-else label="当前目录">
        <span style="color: #606266">{{ currentPath }}</span>
      </el-form-item>
      <el-form-item label="选择文件" required>
        <el-button type="primary" plain icon="el-icon-document" @click="openChooser">选择文件</el-button>
        <input ref="singleFileInput" type="file" style="display:none" @change="$emit('file-selected', $event)" />
        <div v-if="selectedFile"
          style="margin-top:8px;display:flex;align-items:center;gap:8px;font-size:13px;color:#606266;">
          <i class="el-icon-document" style="color:#409EFF;"></i>
          <span style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap;max-width:180px;">{{
            selectedFile.name
          }}</span>
          <span style="color:#909399;">{{ formatFileSize(selectedFile.size) }}</span>
          <i class="el-icon-circle-close" style="color:#F56C6C;cursor:pointer;" @click="handleClearFile"></i>
        </div>
      </el-form-item>
      <el-form-item v-if="selectedFile" label="新文件名" required>
        <el-input :value="newBaseName" placeholder="请输入新文件名（不含扩展名）"
          @input="$emit('update:newBaseName', $event)">
          <template slot="append">{{ fileExt }}</template>
        </el-input>
      </el-form-item>
      <el-form-item label="备注">
        <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="1000" show-word-limit />
      </el-form-item>
    </el-form>
    <div slot="footer">
      <el-button type="primary" icon="el-icon-upload" :disabled="!selectedFile || uploading" @click="$emit('submit')">
        确认上传
      </el-button>
      <el-button icon="el-icon-close" @click="$emit('update:visible', false)">取消</el-button>
    </div>
  </el-dialog>
</template>

<script>
/**
 * 上传文件弹窗：选择单个文件、填写新文件名与业务信息后提交。
 * 根目录不允许直接上传单个文件，因此根目录下不展示业务类型 / 项目名称。
 */
import { formatFileSize } from '@/utils/fileversion/format'

export default {
  name: 'UploadFileDialog',
  props: {
    visible: {
      type: Boolean,
      default: false
    },
    // 父页面的 singleFileForm：tags / projectName / remark，直接改共享引用
    form: {
      type: Object,
      required: true
    },
    currentPath: {
      type: String,
      default: '/'
    },
    currentDirId: {
      type: String,
      default: null
    },
    selectedFile: {
      type: Object,
      default: null
    },
    newBaseName: {
      type: String,
      default: ''
    },
    uploading: {
      type: Boolean,
      default: false
    },
    dictType: {
      type: Array,
      default: () => []
    }
  },
  watch: {
    // 父页面打开弹窗时清空 input 的值：file input 的 ref 已移入本组件，
    // 父页面的重置不再生效，否则再次选择同一个文件不会触发 change
    visible(val) {
      if (val) {
        this.$nextTick(() => {
          this.resetFileInput()
          if (this.$refs.singleUploadForm) {
            this.$refs.singleUploadForm.clearValidate()
          }
        })
      }
    }
  },
  computed: {
    // 扩展名只用于展示，取自所选文件名最后一个点之后
    fileExt() {
      if (!this.selectedFile) return ''
      const name = this.selectedFile.name || ''
      const dotIdx = name.lastIndexOf('.')
      return dotIdx > 0 ? '.' + name.substring(dotIdx + 1) : ''
    }
  },
  methods: {
    formatFileSize,
    // 文件选择框在本组件内，直接点它；父页面的 openSingleFileChooser 依赖的 ref 已随组件迁移，
    // 因此这里先本地打开，再 emit 供父页面感知
    openChooser() {
      this.$emit('choose-file')
      if (this.$refs.singleFileInput) {
        this.$refs.singleFileInput.click()
      }
    },
    // 清空 input 的值，保证再次选择同一个文件仍会触发 change
    resetFileInput() {
      if (this.$refs.singleFileInput) {
        this.$refs.singleFileInput.value = ''
      }
    },
    handleClearFile() {
      this.resetFileInput()
      this.$emit('clear-file')
    },
    handleClose() {
      this.resetFileInput()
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
</style>
