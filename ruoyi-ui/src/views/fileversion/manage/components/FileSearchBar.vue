<template>
  <div class="search-section">
    <el-form :model="queryParams" ref="queryForm" size="small" :inline="true" v-show="showSearch" label-width="80px">
      <el-form-item label="文件名称" prop="fileName">
        <el-input id="fileName" v-model="queryParams.fileName" placeholder="搜索文件..." clearable
          @keyup.enter.native="$emit('query')" prefix-icon="el-icon-search" class="modern-input" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" size="small" @click="$emit('query')" class="btn-search">搜索
        </el-button>
        <el-button icon="el-icon-refresh" size="small" @click="$emit('reset')" class="btn-reset">重置</el-button>
      </el-form-item>
    </el-form>
  </div>
</template>

<script>
/**
 * 文件列表搜索区：文件名称关键词 + 搜索 / 重置。
 */
export default {
  name: 'FileSearchBar',
  props: {
    queryParams: {
      type: Object,
      required: true
    },
    showSearch: {
      type: Boolean,
      default: true
    }
  }
}
</script>

<style scoped>
.modern-input >>> .el-input__inner {
  border-radius: var(--radius-sm);
  border-color: var(--border);
  transition: all 0.25s;
}

.modern-input >>> .el-input__inner:focus {
  border-color: var(--primary);
  box-shadow: 0 0 0 3px var(--primary-bg);
}
</style>
