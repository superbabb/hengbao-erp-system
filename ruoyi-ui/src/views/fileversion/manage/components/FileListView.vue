<template>
  <div v-loading="loading" class="virtual-scroll" ref="scrollEl" @scroll="$emit('scroll', $event)">
      <div v-if="empty" class="empty-state">
        <i class="el-icon-folder-opened"></i>
        <p>暂无文件</p>
      </div>
      <div v-else class="virtual-scroll-inner" :style="{ height: totalHeight + 'px' }">
        <div class="file-list-view virtual-scroll-content" :style="{ transform: 'translateY(' + offsetY + 'px)' }">
          <div v-for="item in items" :key="item.fileId"
            :class="['list-row', { 'is-folder': item.isFolder === '1', 'is-invalid': item.deleteFlag === '1' }]"
            @click="item.isFolder === '1' && $emit('enter-directory', item)">
            <div v-if="batchMode" class="list-checkbox">
              <el-checkbox :value="selectedIds.includes(item.fileId)" @change="$emit('toggle-select', item)"
                @click.native.stop></el-checkbox>
            </div>
            <!-- 需求编号：归档后生成（REQ-yyyyMMdd-0001），未归档显示 -- -->
            <el-tooltip :content="item.reqCode || '未归档（暂无需求编号）'" placement="top" :open-delay="100">
              <div class="list-reqcode">{{ item.reqCode || '--' }}</div>
            </el-tooltip>
            <div class="list-project">{{ item.projectName || '--' }}</div>
            <div class="list-icon">
              <i :class="item.isFolder === '1' ? 'el-icon-folder' : getFileIcon(item.fileType)"
                :style="item.isFolder === '1' ? 'color:#FFC107' : getFileIconColor(item.fileType)"></i>
            </div>
            <div class="list-name">
              <el-tooltip :content="item.currentVersionOriginalName || item.fileName" placement="top" :open-delay="100">
                <span class="file-name-text">{{ item.currentVersionOriginalName || item.fileName }}</span>
              </el-tooltip>
              <el-tag v-if="item.isFolder === '1'" type="warning" size="mini" effect="light" style="margin-left:8px">
                文件夹
              </el-tag>
              <el-tag v-else :type="getFileTypeTagType(item.fileType)" size="mini" effect="light"
                style="margin-left:8px">
                {{ item.fileType || '未知' }}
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
                <span class="list-tag-cell">
                  <el-tag v-for="(t, ti) in getVisibleTags(item.tags)" :key="'t' + ti" size="mini" effect="plain"
                    style="margin-left:4px">{{ t }}</el-tag>
                  <el-tag v-if="getMoreTagCount(item.tags) > 0" size="mini" effect="plain"
                    style="margin-left:4px;cursor:pointer">+{{ getMoreTagCount(item.tags) }}</el-tag>
                </span>
              </el-tooltip>
            </div>
            <div class="list-size">{{ item.isFolder === '1' ? '--' : formatFileSize(item.fileSize) }}</div>
            <div class="list-user">
              <el-tooltip :content="uploaderText(item)" placement="top"
                :open-delay="300">
                <span>{{ uploaderText(item) }}</span>
              </el-tooltip>
            </div>
            <div class="list-time">{{ uploadTimeText(item) }}</div>
            <!--        <div class="list-downloads"><i class="el-icon-download"></i> {{ item.downloadCount || 0 }}</div>-->
            <div class="list-actions" v-if="item.isFolder !== '1'">
              <el-button size="mini" type="text" icon="el-icon-download" @click.stop="$emit('download', item)"
                v-hasPermi="['system:file:download']"
                :disabled="item.deleteFlag === '1' || item.currentVersionDeleteFlag === '1'">下载
              </el-button>
              <el-dropdown trigger="click" @command="$emit('more', $event, item)"
                v-hasPermi="['system:file:list']">
                <el-button size="mini" type="text" icon="el-icon-more" @click.stop>更多</el-button>
                <el-dropdown-menu slot="dropdown">
                  <el-dropdown-item command="timeline">时间线</el-dropdown-item>
                  <el-dropdown-item command="version" :disabled="item.deleteFlag === '1'"
                    v-hasPermi="['system:file:version:list']">版本</el-dropdown-item>
                  <el-dropdown-item command="move" :disabled="item.deleteFlag === '1'"
                    v-hasPermi="['system:file:move']">修改路径</el-dropdown-item>
                  <el-dropdown-item command="tag" :disabled="item.deleteFlag === '1'"
                    v-hasPermi="['system:file:tag']">设置标签</el-dropdown-item>
                  <el-dropdown-item v-if="item.deleteFlag !== '1'" command="invalid"
                    :disabled="item.hasPendingAudit === '1'" v-hasPermi="['system:file:invalid']">作废</el-dropdown-item>
                  <el-dropdown-item v-else command="restore"
                    v-hasPermi="['system:file:invalid']">取消作废</el-dropdown-item>
                  <el-dropdown-item command="remove" :disabled="!canRemoveFile(item)" v-hasPermi="['system:file:remove']">删除</el-dropdown-item>
                </el-dropdown-menu>
              </el-dropdown>
            </div>
            <div class="list-actions" v-else>
              <el-button size="mini" type="text" icon="el-icon-download" @click.stop="$emit('download', item)"
                v-hasPermi="['system:file:download']">下载
              </el-button>
              <el-dropdown trigger="click" @command="$emit('more', $event, item)"
                v-hasPermi="['system:file:tag', 'system:file:remove', 'system:file:move']">
                <el-button size="mini" type="text" icon="el-icon-more" @click.stop>更多</el-button>
                <el-dropdown-menu slot="dropdown">
                  <el-dropdown-item command="tag" :disabled="item.deleteFlag === '1'"
                    v-hasPermi="['system:file:tag']">设置标签</el-dropdown-item>
                  <el-dropdown-item command="move" :disabled="item.deleteFlag === '1'"
                    v-hasPermi="['system:file:move']">修改路径</el-dropdown-item>
                  <el-dropdown-item command="removeFolder" v-hasPermi="['system:file:remove']">删除</el-dropdown-item>
                </el-dropdown-menu>
              </el-dropdown>
            </div>
          </div>
        </div>
      </div>
  </div>
</template>

<script>
import fileDisplay from '../mixins/fileDisplay'

/**
 * 文件列表 · 列表视图（虚拟滚动）。
 * 滚动容器由本组件持有，父页面通过 ref.scrollEl 访问。
 */
export default {
  name: 'FileListView',
  mixins: [fileDisplay],
  dicts: ['sys_business_type'],
  props: {
    items: { type: Array, default: () => [] },
    offsetY: { type: Number, default: 0 },
    totalHeight: { type: Number, default: 0 },
    batchMode: { type: Boolean, default: false },
    selectedIds: { type: Array, default: () => [] },
    empty: { type: Boolean, default: false },
    canRemoveFile: { type: Function, default: () => false },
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
   5. 列表视图
   ========================================= */
.file-list-view {
  background: transparent;
  /* 背景由 virtual-scroll 容器提供 */
  border-radius: 0;
  box-shadow: none;
  overflow: hidden;
}

.list-row {
  display: flex;
  align-items: center;
  height: 52px;
  /* 固定行高，配合虚拟滚动（需与 JS 常量 LIST_ROW_HEIGHT 一致） */
  padding: 0 14px;
  box-sizing: border-box;
  border-bottom: 1px solid var(--border);
  transition: all 0.2s;
  cursor: default;
}

.list-row:last-child {
  border-bottom: none;
}

.list-row:hover {
  background: var(--primary-bg);
}

.list-row.is-folder {
  cursor: pointer;
}

.list-row.is-invalid {
  opacity: 0.55;
}


.list-icon {
  width: 30px;
  flex-shrink: 0;
}

.list-icon i {
  font-size: 24px;
}

.list-name {
  /* V1.4：让出约 5% 的富余宽给右侧四列（大小 / 上传人 / 时间 / 操作）。
     原为 flex: 2，本列独吞全部富余宽；
     现与那四列按 76 : 1×4 分 —— 本列拿 95%，它们共拿 5%。
     注：只改富余宽的分配比例，各列基础宽度不受影响。 */
  flex: 76 1 0;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 4px;
}

.list-name .file-name-text {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 500;
  color: var(--text-primary);
}

/* 需求编号：归档后生成，用等宽字体便于对齐比对 */
.list-reqcode {
  width: 130px;
  flex-shrink: 0;
  font-size: 12px;
  color: var(--text-secondary);
  font-family: Consolas, Monaco, monospace;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 标签容器：多个标签可换行，整体挂 tooltip */
.list-tag-cell {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
}

.list-project {
  width: 78px;
  flex-shrink: 0;
  font-size: 13px;
  color: var(--text-secondary);overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.list-size {
  width: 60px;
  /* 参与富余宽分配：grow 1、shrink 0，基础宽度仍为 60px */
  flex: 1 0 60px;
  text-align: center;
  font-size: 13px;
  color: var(--text-secondary);
}

.list-user {
  /* 展示最新版本上传人，放宽以容纳「昵称(账号)」 */
  width: 112px;
  flex: 1 0 112px;
  text-align: center;
  font-size: 13px;
  color: var(--text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.list-time {
  /* 上传时间精确到分，放宽以容纳「yyyy-MM-dd HH:mm」 */
  width: 132px;
  flex: 1 0 132px;
  text-align: center;
  font-size: 13px;
  color: var(--text-light);
}

.list-downloads {
  width: 80px;
  text-align: center;
  font-size: 13px;
  color: var(--text-light);
}

.list-actions {
  width: 110px;
  /* flex-shrink: 0 改为参与富余宽分配 */
  flex: 1 0 110px;
  text-align: right;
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
.list-checkbox {
  width: 32px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
}
</style>
