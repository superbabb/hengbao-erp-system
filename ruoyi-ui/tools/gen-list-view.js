// 从父页面抽取列表视图模板，替换为子组件接口，生成 FileListView.vue
const fs = require('fs')
const path = require('path')

const MANAGE = path.resolve(__dirname, '../src/views/fileversion/manage')
const parent = fs.readFileSync(path.join(MANAGE, 'index.vue'), 'utf8').split(/\r?\n/)

// 父文件中列表视图：注释行 158，容器 159，结束 254（1-based）
const START = 158
const END = 254
const seg = parent.slice(START - 1, END)

// 定位内部内容：去掉注释行、外层 div 开闭
const lines = seg.slice(1)
// 第一行是 <div v-if="viewMode === 'list'" ...>
const openIdx = 0
let depth = 0
let closeIdx = -1
for (let i = 0; i < lines.length; i++) {
  const opens = (lines[i].match(/<div\b/g) || []).length
  const closes = (lines[i].match(/<\/div>/g) || []).length
  depth += opens - closes
  if (depth === 0) { closeIdx = i; break }
}
if (closeIdx < 0) throw new Error('未找到容器闭合')

const inner = lines.slice(openIdx + 1, closeIdx)

// 只保留最外层两个 div（empty-state 与 virtual-scroll-inner）及其内容，
// 容器本身由子组件提供
let body = inner.join('\n')

// 标识符替换：父组件状态 -> 子组件 props / emit
const repl = [
  [/v-if="fileList\.length === 0 && !loading"/g, 'v-if="empty"'],
  [/listTotalHeight/g, 'totalHeight'],
  [/listOffsetY/g, 'offsetY'],
  [/listVisibleItems/g, 'items'],
  [/@scroll="onScroll"/g, '@scroll="$emit(\'scroll\', $event)"'],
  [/enterDirectory\(item\)/g, "$emit('enter-directory', item)"],
  [/@change="toggleSelect\(item\)"/g, '@change="$emit(\'toggle-select\', item)"'],
  [/@click\.stop="handleDownload\(item\)"/g, '@click.stop="$emit(\'download\', item)"'],
  [/@click\.stop="handleInvalid\(item\)"/g, '@click.stop="$emit(\'invalid\', item)"'],
  [/@click\.stop="handleRestore\(item\)"/g, '@click.stop="$emit(\'restore\', item)"'],
  [/@click\.stop="handleDelete\(item\)"/g, '@click.stop="$emit(\'delete\', item)"'],
  [/@click\.stop="handleDeleteFolder\(item\)"/g, '@click.stop="$emit(\'delete-folder\', item)"'],
  [/@click\.stop="handleSetTags\(item\)"/g, '@click.stop="$emit(\'set-tags\', item)"'],
  [/@command="handleFileMore\(\$event, item\)"/g, '@command="$emit(\'more\', $event, item)"'],
  [/canRemoveFile\(item\)/g, 'canRemoveFile(item)']
]
for (const [re, to] of repl) body = body.replace(re, to)

// 样式：列表视图段（5.列表视图）与空状态段
const full = parent.join('\n')
const styleStart = full.indexOf('/* =========================================\n   5. 列表视图')
const styleEnd = full.indexOf('/* =========================================\n   7. 对话框美化')
if (styleStart < 0 || styleEnd < 0) throw new Error('未找到列表样式段')
const listStyle = full.substring(styleStart, styleEnd)

const emptyStart = full.indexOf('/* =========================================\n   6. 空状态')
const emptyEnd = styleEnd
const emptyStyle = full.substring(emptyStart, emptyEnd)

const out = `<template>
  <div class="virtual-scroll" ref="scrollEl" @scroll="$emit('scroll', $event)">
${body}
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
    canRemoveFile: { type: Function, default: () => false }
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

${listStyle.trim()}
${emptyStyle.trim()}
</style>
`

fs.writeFileSync(path.join(MANAGE, 'components/FileListView.vue'), out, 'utf8')
console.log('FileListView.vue 行数:', out.split('\n').length)
