<template>
  <div>
    <!-- 版本管理 -->
    <el-dialog :title="title" :visible.sync="innerVisible" append-to-body
      :close-on-click-modal="false" custom-class="modern-dialog version-dialog app-dialog"
      @close="$emit('close')">
      <div class="version-header">
        <div class="version-file-info">
          <i class="el-icon-document" style="font-size:28px;color:#409EFF;margin-right:12px"></i>
          <div>
            <div class="version-file-name">{{ displayFileName }}</div>
            <div class="version-file-meta">共 {{ versionList.length }} 个版本</div>
          </div>
        </div>
        <el-button type="primary" size="small" icon="el-icon-plus" @click="$emit('add-version')"
          :disabled="isLocked && !canSubmitNewVersion"
          v-hasPermi="['system:file:version']">上传新版本
        </el-button>
      </div>
      <div class="version-timeline">
        <div v-for="(v, idx) in versionList" :key="v.versionId"
          :class="['version-card', { 'is-current': v.isCurrent === '1', 'is-invalid': v.deleteFlag === '1' }]">
          <div class="version-dot-wrap">
            <div
              :class="['version-dot', v.isCurrent === '1' ? 'current' : (v.deleteFlag === '1' ? 'invalid' : 'normal')]">
            </div>
            <div v-if="idx < versionList.length - 1" class="version-line"></div>
          </div>
          <div class="version-content">
            <div class="version-content-header">
              <div class="version-tags">
                <el-tag v-if="v.isCurrent === '1'" type="success" size="mini" effect="dark">当前版本</el-tag>
                <el-tag v-if="v.deleteFlag === '1'" type="danger" size="mini" effect="dark">已作废</el-tag>
                <el-tag v-if="v.auditStatus && v.auditStatus !== '40'" size="mini" effect="dark"
                  :type="versionStatusType(v.auditStatus)">{{ versionStatusLabel(v.auditStatus) }}</el-tag>
                <el-tag size="mini" effect="plain" type="info">v{{ v.versionNumber }}</el-tag>
                <el-tag v-for="(t, ti) in getVisibleTags(v.tags)" :key="'vt' + ti" size="mini" effect="plain"
                  type="warning" style="margin-left:4px">{{ t }}</el-tag>
                <el-tooltip v-if="getMoreTagCount(v.tags) > 0" :content="getAllTagText(v.tags)" placement="top">
                  <el-tag size="mini" effect="plain" type="warning" style="margin-left:4px;cursor:pointer">+{{
                    getMoreTagCount(v.tags) }}</el-tag>
                </el-tooltip>
              </div>
              <div class="version-actions">
                <el-button size="mini" type="text" icon="el-icon-download" @click="$emit('download-version', v)"
                  v-hasPermi="['system:file:version:download']" :disabled="v.deleteFlag === '1'">下载
                </el-button>
                <el-button size="mini" type="text" icon="el-icon-price-tag" @click="$emit('set-version-tags', v)"
                  v-hasPermi="['system:file:tag']" :disabled="v.deleteFlag === '1'">设置标签
                </el-button>
                <el-button size="mini" type="text" icon="el-icon-check" @click="$emit('set-current-version', v)"
                  v-hasPermi="['system:file:version:set']"
                  :disabled="v.isCurrent === '1' || v.deleteFlag === '1' || isLocked">
                  设为当前
                </el-button>
                <el-button size="mini" type="text" icon="el-icon-lock" @click="$emit('invalid-version', v)"
                  v-hasPermi="['system:file:version:invalid']"
                  :disabled="v.deleteFlag === '1' || isLocked" style="color:#F56C6C">作废
                </el-button>
                <el-button size="mini" type="text" icon="el-icon-unlock" @click="$emit('restore-version', v)"
                  v-hasPermi="['system:file:version:restore']"
                  :disabled="v.deleteFlag !== '1' || isLocked"
                  style="color:#67C23A">取消作废
                </el-button>
                <el-button size="mini" type="text" icon="el-icon-delete" @click="$emit('delete-version', v)"
                  v-hasPermi="['system:file:version:remove']" :disabled="isLocked" style="color:#E74C3C">删除
                </el-button>
              </div>
            </div>
            <div class="version-divider"></div>
            <div v-if="v.fileName" class="version-file-name-row">
              <i class="el-icon-document"></i>
              <span>{{ v.fileName }}</span>
            </div>
            <div class="version-meta-row">
              <span class="meta-item"><i class="el-icon-user"></i> {{ v.createBy || '--' }}</span>
              <span class="version-meta-sep">|</span>
              <span class="meta-item"><i class="el-icon-folder-opened"></i> {{ formatFileSize(v.fileSize) }}</span>
              <span class="version-meta-sep">|</span>
              <span class="meta-item"><i class="el-icon-download"></i> {{ v.downloadCount || 0 }} 次下载</span>
              <span class="version-meta-sep">|</span>
              <span class="meta-item"><i class="el-icon-time"></i> {{ v.createTime }}</span>
            </div>
          </div>
        </div>
      </div>
    </el-dialog>

    <!-- 上传新版本 -->
    <el-dialog title="上传新版本" :visible.sync="innerAddVisible" append-to-body
      :close-on-click-modal="false" custom-class="modern-dialog app-dialog">
      <el-form ref="versionForm" :model="versionForm" label-width="100px">
        <el-form-item label="文件">
          <el-upload ref="versionUpload" :action="versionUploadUrl" :headers="{ Authorization: token }"
            :data="versionForm" :limit="1" :file-list="versionFileList"
            :on-success="onUploadSuccess"
            :before-upload="beforeUpload"
            :on-change="onFileChange" :auto-upload="false" drag>
            <i class="el-icon-upload" />
            <div class="el-upload__text">将文件拖到此处，或<em>点击上传</em></div>
          </el-upload>
        </el-form-item>
        <el-form-item label="标签">
          <el-select v-model="versionForm.tags" multiple collapse-tags placeholder="请选择标签" style="width:100%"
            clearable>
            <el-option v-for="d in dictType" :key="d.value" :label="d.label" :value="d.value" />
          </el-select>
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" @click="$emit('submit-upload')" :disabled="uploading" icon="el-icon-upload2">上传
        </el-button>
        <el-button @click="innerAddVisible = false" icon="el-icon-close">取消</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import fileDisplay from '../mixins/fileDisplay'
import { versionStatusLabel, versionStatusType } from '@/utils/fileversion/dict'

/**
 * 版本管理 + 上传新版本弹窗。
 */
export default {
  name: 'VersionDialog',
  mixins: [fileDisplay],
  dicts: ['sys_business_type'],
  props: {
    visible: {
      type: Boolean,
      default: false
    },
    addVersionVisible: {
      type: Boolean,
      default: false
    },
    title: {
      type: String,
      default: '版本管理'
    },
    displayFileName: {
      type: String,
      default: ''
    },
    versionList: {
      type: Array,
      default: () => []
    },
    /** 需求已归档且不允许再改版本 */
    isLocked: {
      type: Boolean,
      default: false
    },
    /** 归档态下仍可上传新版本 */
    canSubmitNewVersion: {
      type: Boolean,
      default: false
    },
    versionForm: {
      type: Object,
      required: true
    },
    versionFileList: {
      type: Array,
      default: () => []
    },
    versionUploadUrl: {
      type: String,
      default: ''
    },
    token: {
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
    },
    /** 上传前校验：需同步返回 false 才能拦截，因此以函数形式传入 */
    beforeUpload: {
      type: Function,
      default: null
    }
  },
  computed: {
    innerVisible: {
      get() {
        return this.visible
      },
      set(v) {
        this.$emit('update:visible', v)
      }
    },
    innerAddVisible: {
      get() {
        return this.addVersionVisible
      },
      set(v) {
        this.$emit('update:addVersionVisible', v)
      }
    }
  },
  methods: {
    versionStatusLabel,
    versionStatusType,
    onUploadSuccess(res, file, fileList) {
      this.$emit('upload-success', res, file, fileList)
    },
    onFileChange(file, fileList) {
      this.$emit('file-change', file, fileList)
    }
  }
}
</script>

<style scoped>
.version-dialog>>>.el-dialog {
  max-height: 85vh;
}

.version-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 24px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--border);
}

.version-file-info {
  display: flex;
  align-items: center;
}

.version-file-name {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary);
}

.version-file-meta {
  font-size: 13px;
  color: var(--text-light);
  margin-top: 2px;
}

.version-timeline {
  max-height: 60vh;
  overflow-y: auto;
  padding-right: 8px;
}

.version-card {
  display: flex;
  gap: 16px;
  position: relative;
}

.version-dot-wrap {
  display: flex;
  flex-direction: column;
  align-items: center;
  width: 16px;
  flex-shrink: 0;
}

.version-dot {
  width: 12px;
  height: 12px;
  border-radius: 50%;
  flex-shrink: 0;
  z-index: 1;
}

.version-dot.current {
  background: var(--success);
  box-shadow: 0 0 0 4px rgba(54, 179, 126, 0.2);
}

.version-dot.normal {
  background: var(--primary);
}

.version-dot.invalid {
  background: var(--danger);
}

.version-line {
  width: 2px;
  flex: 1;
  background: var(--border);
  margin: 4px 0;
}

.version-content {
  flex: 1;
  background: var(--card-bg);
  border: 1px solid var(--border);
  border-radius: var(--radius-md);
  padding: 20px;
  margin-bottom: 16px;
  transition: all 0.25s ease;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
}

.version-content:hover {
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.08);
  border-color: #c0d5f0;
}

.version-card.is-current .version-content {
  border-color: var(--success);
  background: linear-gradient(135deg, rgba(54, 179, 126, 0.06) 0%, rgba(54, 179, 126, 0.01) 100%);
  box-shadow: 0 2px 8px rgba(54, 179, 126, 0.12);
}

.version-card.is-invalid .version-content {
  background: rgba(0, 0, 0, 0.02);
}

/* 已作废时只淡化版本正文信息；操作按钮区（删除/取消作废仍可用）保持正常亮度，
   否则会被误认为按钮被禁用 */
.version-card.is-invalid .version-file-name-row,
.version-card.is-invalid .version-info-grid,
.version-card.is-invalid .version-meta-row {
  opacity: 0.6;
}

.version-content-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 0;
}

.version-tags {
  display: flex;
  align-items: center;
  gap: 8px;
}

.version-divider {
  height: 1px;
  background: linear-gradient(90deg, var(--border) 0%, transparent 100%);
  margin: 14px 0;
}

.version-file-name-row {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--text-secondary);
  padding: 5px 10px;
  background: rgba(64, 158, 255, 0.06);
  border-radius: 6px;
  margin-bottom: 14px;
}

.version-file-name-row i {
  color: var(--primary);
  font-size: 14px;
}

.version-info-grid {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-bottom: 14px;
}

.version-info-item {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}

.version-info-label {
  font-size: 12px;
  color: var(--text-light);
  font-weight: 500;
  white-space: nowrap;
  padding-top: 1px;
}

.version-info-label i {
  font-size: 12px;
  margin-right: 2px;
}

.version-info-value {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
  word-break: break-all;
}

.version-desc-text {
  font-weight: 400 !important;
  font-size: 13px !important;
  color: var(--text-secondary) !important;
  line-height: 1.6;
}

.version-actions {
  display: flex;
  gap: 4px;
  flex-shrink: 0;
}

.version-meta-row {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--text-light);
  padding-top: 12px;
  border-top: 1px dashed var(--border);
}

.meta-item {
  display: flex;
  align-items: center;
  gap: 4px;
}

.meta-item i {
  font-size: 12px;
}

.version-meta-sep {
  color: var(--border);
  font-size: 10px;
}
</style>
