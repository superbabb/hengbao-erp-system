<template>
  <transition name="el-fade-in">
    <div v-if="progress.visible" class="upload-progress-card">
      <div class="upload-progress-header">
        <span class="upload-progress-title">{{ progress.title }}</span>
        <i class="el-icon-close upload-progress-close" @click="$emit('close')"></i>
      </div>
      <el-progress :percentage="progress.percent" status="success" :stroke-width="8" />
      <div class="upload-progress-detail">
        <span v-if="progress.batchCount > 1">批次 {{ progress.batchIndex }}/{{ progress.batchCount }}</span>
        <span>文件 {{ progress.done }}/{{ progress.total }}</span>
        <span v-if="progress.fail > 0" class="upload-progress-fail">失败 {{ progress.fail }} 个</span>
      </div>
    </div>
  </transition>
</template>

<script>
/**
 * 上传进度提示卡片：固定在页面右上方，上传期间显示，按文件数量推进。
 */
export default {
  name: 'UploadProgressTip',
  props: {
    progress: {
      type: Object,
      required: true
    }
  }
}
</script>

<style scoped>
.upload-progress-card {
  position: fixed;
  top: 16px;
  right: 16px;
  width: 340px;
  background: var(--card-bg);
  border: 1px solid var(--border);
  border-radius: var(--radius);
  box-shadow: var(--shadow-lg);
  padding: 14px 16px;
  z-index: 3000;
}

.upload-progress-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 10px;
}

.upload-progress-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
}

.upload-progress-close {
  cursor: pointer;
  font-size: 14px;
  color: var(--text-light);
}

.upload-progress-close:hover {
  color: var(--text-primary);
}

.upload-progress-detail {
  margin-top: 6px;
  font-size: 12px;
  color: var(--text-secondary);
  display: flex;
}

.upload-progress-detail span + span {
  margin-left: 14px;
}

.upload-progress-fail {
  color: var(--danger);
}
</style>
