<template>
  <div v-loading="loading" class="virtual-scroll" ref="scrollEl" @scroll="$emit('scroll', $event)">
    <div v-if="empty" class="empty-state">
      <i class="el-icon-folder-opened"></i>
      <p>暂无文件</p>
    </div>
    <div v-else class="virtual-scroll-inner" :style="{ height: totalHeight + 'px' }">
      <div class="file-grid virtual-scroll-content"
        :style="{ gridTemplateColumns: 'repeat(' + columns + ', 1fr)', transform: 'translateY(' + offsetY + 'px)' }">
        <div v-for="item in items" :key="item.fileId"
          :class="['file-card', { 'is-folder': item.isFolder === '1', 'is-invalid': item.deleteFlag === '1' }]"
          @click="item.isFolder === '1' && $emit('enter-directory', item)">
          <el-checkbox v-if="batchMode" class="file-checkbox" :value="selectedIds.includes(item.fileId)"
            @change="$emit('toggle-select', item)" @click.native.stop></el-checkbox>
          <div class="card-icon">
            <i :class="item.isFolder === '1' ? 'el-icon-folder' : getFileIcon(item.fileType)"
              :style="item.isFolder === '1' ? 'color:#FFC107' : getFileIconColor(item.fileType)"></i>
          </div>
          <div class="card-body">
            <div v-if="item.projectName" class="card-project">
              <i class="el-icon-s-grid"></i> {{ item.projectName }}
            </div>
            <!-- 需求编号：归档后生成，未归档不显示 -->
            <el-tooltip v-if="item.reqCode" :content="item.reqCode" placement="top" :open-delay="100">
              <div class="card-reqcode">{{ item.reqCode }}</div>
            </el-tooltip>
            <el-tooltip :content="item.currentVersionOriginalName || item.fileName" placement="top" :open-delay="100">
              <div class="card-name">{{ item.currentVersionOriginalName || item.fileName }}</div>
            </el-tooltip>
            <div class="card-meta">
              <el-tag v-if="item.isFolder === '1'" type="warning" size="mini" effect="light">文件夹</el-tag>
              <el-tag v-else :type="getFileTypeTagType(item.fileType)" size="mini" effect="light">{{
                item.fileType || '未知'
              }}
              </el-tag>
              <!-- 已匹配的文件在后缀旁标出新旧，未匹配不显示 -->
              <el-tag v-if="item.isFolder !== '1' && isMatchedFile(item) && matchRoleLabel(item)"
                :type="matchRoleLabel(item) === '新' ? 'success' : 'info'" size="mini" effect="dark"
                style="margin-left:4px">
                {{ matchRoleLabel(item) }}
              </el-tag>
              <!-- 标签整体加 tooltip：停留 100ms 显示全部标签全文，避免被截断看不到 -->
              <el-tooltip v-if="item.tags && item.tags.length" :content="getAllTagText(item.tags)" placement="top"
                :open-delay="100">
                <span class="card-tag-cell">
                  <el-tag v-for="(t, ti) in getVisibleTags(item.tags)" :key="'t' + ti" size="mini" effect="plain"
                    style="margin-left:4px">{{ t }}</el-tag>
                  <el-tag v-if="getMoreTagCount(item.tags) > 0" size="mini" effect="plain"
                    style="margin-left:4px;cursor:pointer">+{{ getMoreTagCount(item.tags) }}</el-tag>
                </span>
              </el-tooltip>
              <span v-if="item.isFolder !== '1'" class="meta-size">{{ formatFileSize(item.fileSize) }}</span>
            </div>
            <div class="card-info">
              <span class="info-item"><i class="el-icon-user"></i>
                <el-tooltip :content="uploaderText(item)" placement="top" :open-delay="300">
                  <span>{{ uploaderText(item) }}</span>
                </el-tooltip>
              </span>
              <span class="info-item"><i class="el-icon-time"></i> {{ uploadTimeText(item) }}</span>
            </div>
          </div>
          <div class="card-footer">
            <div class="card-stats">
              <el-tag v-if="item.deleteFlag === '1'" type="danger" size="mini" effect="dark">已作废</el-tag>
              <el-tag v-else-if="item.hasPendingAudit === '1'" type="info" size="mini" effect="dark">作废申请中</el-tag>
              <el-tag v-else-if="item.currentVersionDeleteFlag === '1'" type="warning" size="mini" effect="dark">
                最新版本已作废
              </el-tag>
              <el-tag v-else type="success" size="mini" effect="dark">最新版本可下载</el-tag>
            </div>
            <div class="card-actions" v-if="item.isFolder !== '1'">
              <el-tooltip content="下载" placement="top">
                <button class="action-btn" @click.stop="$emit('download', item)"
                  :disabled="item.deleteFlag === '1' || item.currentVersionDeleteFlag === '1'"
                  v-hasPermi="['system:file:download']"><i class="el-icon-download"></i></button>
              </el-tooltip>
              <el-tooltip content="版本" placement="top">
                <button class="action-btn" @click.stop="$emit('version', item)" :disabled="item.deleteFlag === '1'"
                  v-hasPermi="['system:file:version:list']"><i class="el-icon-copy-document"></i></button>
              </el-tooltip>
              <el-dropdown trigger="click" @command="$emit('more', $event, item)"
                v-hasPermi="['system:file:list']">
                <button class="action-btn" title="更多操作" @click.stop><i class="el-icon-more"></i></button>
                <el-dropdown-menu slot="dropdown">
                  <el-dropdown-item command="timeline">时间线</el-dropdown-item>
                  <el-dropdown-item command="move" :disabled="item.deleteFlag === '1'"
                    v-hasPermi="['system:file:move']">修改路径</el-dropdown-item>
                  <el-dropdown-item command="tag" :disabled="item.deleteFlag === '1'"
                    v-hasPermi="['system:file:tag']">设置标签</el-dropdown-item>
                </el-dropdown-menu>
              </el-dropdown>
              <el-tooltip v-if="item.deleteFlag !== '1'" content="作废" placement="top">
                <button class="action-btn danger" @click.stop="$emit('invalid', item)"
                  :disabled="item.hasPendingAudit === '1'"
                  v-hasPermi="['system:file:invalid']"><i class="el-icon-lock"></i></button>
              </el-tooltip>
              <el-tooltip v-else content="取消作废" placement="top">
                <button class="action-btn success" @click.stop="$emit('restore', item)"
                  v-hasPermi="['system:file:invalid']"><i class="el-icon-unlock"></i></button>
              </el-tooltip>
              <el-tooltip content="删除" placement="top">
                <button class="action-btn danger" @click.stop="$emit('delete', item)"
                  :disabled="!canRemoveFile(item)"
                  v-hasPermi="['system:file:remove']"><i class="el-icon-delete"></i></button>
              </el-tooltip>
            </div>
            <div class="card-actions" v-else>
              <el-tooltip content="下载" placement="top">
                <button class="action-btn" @click.stop="$emit('download', item)" v-hasPermi="['system:file:download']">
                  <i class="el-icon-download"></i></button>
              </el-tooltip>
              <el-tooltip content="修改路径" placement="top">
                <button class="action-btn" @click.stop="$emit('more', 'move', item)" :disabled="item.deleteFlag === '1'"
                  v-hasPermi="['system:file:move']"><i class="el-icon-rank"></i></button>
              </el-tooltip>
              <el-tooltip content="设置标签" placement="top">
                <button class="action-btn" @click.stop="$emit('set-tags', item)" :disabled="item.deleteFlag === '1'"
                  v-hasPermi="['system:file:tag']"><i class="el-icon-price-tag"></i></button>
              </el-tooltip>
              <el-tooltip content="删除文件夹" placement="top">
                <button class="action-btn danger" @click.stop="$emit('delete-folder', item)"
                  v-hasPermi="['system:file:remove']"><i class="el-icon-delete"></i></button>
              </el-tooltip>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script>
import fileDisplay from '../mixins/fileDisplay'

/**
 * 文件列表 · 网格视图（虚拟滚动）。滚动容器与可视区计算留在父页面。
 */
export default {
  name: 'FileGridView',
  mixins: [fileDisplay],
  dicts: ['sys_business_type'],
  props: {
    items: {
      type: Array,
      default: () => []
    },
    columns: {
      type: Number,
      default: 4
    },
    offsetY: {
      type: Number,
      default: 0
    },
    totalHeight: {
      type: Number,
      default: 0
    },
    batchMode: {
      type: Boolean,
      default: false
    },
    selectedIds: {
      type: Array,
      default: () => []
    },
    empty: {
      type: Boolean,
      default: false
    },
    canRemoveFile: {
      type: Function,
      default: () => false
    },
    loading: { type: Boolean, default: false }
  },
  computed: {
    /** 父页面用于可视区计算与保持滚动位置 */
    scrollEl() {
      return this.$refs.scrollEl || null
    }
  }
}
</script>

<style scoped>
.virtual-scroll {
  height: calc(100vh - 300px);
  min-height: 200px;
  overflow-y: auto;
  background: var(--card-bg);
  border-radius: var(--radius);
  box-shadow: var(--shadow-sm);
}

.virtual-scroll-inner {
  position: relative;
  width: 100%;
}

.virtual-scroll-content {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  will-change: transform;
}
/* =========================================
   4. 网格视图
   ========================================= */
.file-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  /* 默认 4 列，实际列数由 JS 动态计算覆盖 */
  gap: 16px;
  padding: 16px;
}

.file-card {
  background: var(--card-bg);
  border-radius: var(--radius);
  box-shadow: var(--shadow-sm);
  padding: 20px;
  position: relative;
  transition: all 0.3s cubic-bezier(0.4, 0, 0.2, 1);
  cursor: default;
  border: 2px solid transparent;
  height: 260px;
  /* 固定高度，配合虚拟滚动 */
  overflow: hidden;
  /* 超出内容截断 */
}

.file-card:hover {
  box-shadow: var(--shadow-lg);
  transform: translateY(-2px);
  border-color: var(--primary-light);
}

.file-card.is-folder {
  cursor: pointer;
}

.file-card.is-folder:hover {
  border-color: var(--warning);
}

.file-card.is-invalid {
  opacity: 0.55;
}

.card-icon {
  text-align: center;
  margin: 8px 0 16px;
}

.card-icon i {
  font-size: 48px;
  transition: transform 0.3s;
}

.file-card.is-folder:hover .card-icon i {
  transform: scale(1.15);
}

.card-body {
  text-align: center;
}

.card-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  margin-bottom: 6px;
}

/* 需求编号：归档后生成 */
.card-reqcode {
  font-size: 11px;
  color: var(--text-light);
  font-family: Consolas, Monaco, monospace;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 标签容器：整体挂 tooltip */
.card-tag-cell {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
}

.card-project {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--primary);
  background: rgba(64, 158, 255, 0.1);
  padding: 2px 8px;
  border-radius: 4px;
  margin-bottom: 8px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.card-project i {
  font-size: 12px;
}

.card-meta {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin-bottom: 8px;
}

.meta-size {
  font-size: 12px;
  color: var(--text-light);
}

.card-info {
  display: flex;
  justify-content: center;
  gap: 12px;
  font-size: 12px;
  color: var(--text-light);
}

.info-item {
  display: flex;
  align-items: center;
  gap: 3px;
}

.card-footer {
  margin-top: 16px;
  padding-top: 12px;
  border-top: 1px solid var(--border);
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.card-stats {
  display: flex;
  align-items: center;
  gap: 8px;
}

.stat-item {
  font-size: 12px;
  color: var(--text-light);
  display: flex;
  align-items: center;
  gap: 3px;
}

.card-actions {
  display: flex;
  gap: 4px;
}

.action-btn {
  width: 30px;
  height: 30px;
  border: none;
  background: var(--bg);
  border-radius: 6px;
  cursor: pointer;
  color: var(--text-secondary);
  font-size: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: all 0.2s;
}

.action-btn:hover {
  background: var(--primary-bg);
  color: var(--primary);
}

.action-btn.danger:hover {
  background: rgba(255, 86, 48, 0.08);
  color: var(--danger);
}

.action-btn.success:hover {
  background: rgba(103, 194, 58, 0.08);
  color: var(--success);
}

.action-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}


/* =========================================
   6. 空状态
   ========================================= */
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

.empty-state p {
  font-size: 16px;
  margin: 0;
}


.file-checkbox {
  position: absolute;
  top: 10px;
  left: 10px;
  z-index: 2;
}
</style>
