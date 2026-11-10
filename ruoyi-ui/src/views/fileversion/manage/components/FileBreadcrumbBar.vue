<template>
  <div class="toolbar-section">
    <div class="toolbar-left">
      <el-button type="primary" icon="el-icon-back" size="small" @click="$emit('back')"
        :disabled="currentPath === '/'" class="btn-back">返回上级
      </el-button>
      <div class="breadcrumb-modern">
        <span class="breadcrumb-item root" @click="$emit('to-root')">
          <i class="el-icon-folder-opened"></i> 我的文件
        </span>
        <template v-for="(c, i) in breadcrumb">
          <span class="breadcrumb-sep" :key="'sep-' + i"><i class="el-icon-arrow-right"></i></span>
          <span class="breadcrumb-item" :key="'dir-' + i" @click="$emit('to-directory', c.path)">
            <i class="el-icon-folder"></i> {{ c.name }}
          </span>
        </template>
      </div>
    </div>
    <div class="toolbar-right">
      <el-dropdown v-hasPermi="['system:file:upload']" trigger="click" @command="$emit('upload-command', $event)">
        <el-button type="primary" icon="el-icon-upload2" size="small" class="btn-upload">
          上传<i class="el-icon-arrow-down el-icon--right"></i>
        </el-button>
        <el-dropdown-menu slot="dropdown">
          <el-dropdown-item v-hasPermi="['system:file:upload']" command="single" icon="el-icon-upload2">上传文件
          </el-dropdown-item>
          <el-dropdown-item v-hasPermi="['system:file:upload']" command="folder" icon="el-icon-folder-opened">上传文件夹
          </el-dropdown-item>
          <el-dropdown-item v-hasPermi="['system:file:upload']" command="batch" icon="el-icon-files">批量上传
          </el-dropdown-item>
        </el-dropdown-menu>
      </el-dropdown>
      <el-button type="success" icon="el-icon-folder-add" size="small" @click="$emit('create-folder')"
        v-hasPermi="['system:file:new_folder']" class="btn-new-folder">新建文件夹
      </el-button>
      <el-button type="warning" icon="el-icon-refresh" size="small" @click="$emit('replace')"
        v-hasPermi="['system:file:check:audit']" class="btn-upload">替换
      </el-button>
      <el-button v-if="canBatchDownload && canBatchRemove" type="warning" icon="el-icon-s-check" size="small"
        @click="$emit('batch-mode', null)" class="btn-upload">批量操作
      </el-button>
      <el-button v-else-if="canBatchDownload" type="warning" icon="el-icon-download" size="small"
        @click="$emit('batch-mode', 'download')" class="btn-upload">批量下载
      </el-button>
      <el-button v-else-if="canBatchRemove" type="danger" icon="el-icon-delete" size="small"
        @click="$emit('batch-mode', 'remove')" class="btn-upload">批量删除
      </el-button>
      <div class="view-toggle">
        <el-tooltip content="网格视图" placement="top">
          <button :class="['toggle-btn', viewMode === 'grid' ? 'active' : '']" @click="$emit('switch-view', 'grid')">
            <i class="el-icon-s-grid"></i>
          </button>
        </el-tooltip>
        <el-tooltip content="列表视图" placement="top">
          <button :class="['toggle-btn', viewMode === 'list' ? 'active' : '']" @click="$emit('switch-view', 'list')">
            <i class="el-icon-s-unfold"></i>
          </button>
        </el-tooltip>
      </div>
      <right-toolbar :showSearch.sync="innerShowSearch" :search="!isGhost" @queryTable="$emit('refresh')" />
    </div>
  </div>
</template>

<script>
/**
 * 面包屑 + 操作栏：返回上级、目录跳转、上传下拉、新建文件夹、替换、批量操作、视图切换。
 */
export default {
  name: 'FileBreadcrumbBar',
  props: {
    currentPath: {
      type: String,
      default: '/'
    },
    breadcrumb: {
      type: Array,
      default: () => []
    },
    viewMode: {
      type: String,
      default: 'list'
    },
    showSearch: {
      type: Boolean,
      default: true
    },
    isGhost: {
      type: Boolean,
      default: false
    },
    canBatchDownload: {
      type: Boolean,
      default: false
    },
    canBatchRemove: {
      type: Boolean,
      default: false
    }
  },
  computed: {
    /** right-toolbar 的显隐开关双向绑定，转成 update:showSearch 事件 */
    innerShowSearch: {
      get() {
        return this.showSearch
      },
      set(v) {
        this.$emit('update:showSearch', v)
      }
    }
  }
}
</script>

<style scoped>
/* 工具栏左侧的返回按钮与面包屑之间需要更大间距 */
.toolbar-left {
  gap: 16px;
}

.btn-back {
  border-radius: var(--radius-sm) !important;
  font-weight: 500;
}

.btn-upload {
  background: var(--primary) !important;
  border-color: var(--primary) !important;
  border-radius: var(--radius-sm) !important;
}

/* 面包屑 */
.breadcrumb-modern {
  display: flex;
  align-items: center;
  font-size: 14px;
  color: var(--text-secondary);
}

.breadcrumb-item {
  cursor: pointer;
  padding: 4px 8px;
  border-radius: 4px;
  transition: all 0.2s;
  display: flex;
  align-items: center;
  gap: 4px;
}

.breadcrumb-item:hover {
  background: var(--primary-bg);
  color: var(--primary);
}

.breadcrumb-item.root {
  font-weight: 600;
  color: var(--primary);
}

.breadcrumb-sep {
  color: var(--text-light);
  font-size: 12px;
}
</style>
