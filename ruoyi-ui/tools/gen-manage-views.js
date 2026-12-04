// 用两个视图组件替换父页面模板，并迁移 scrollContainer 访问方式
const fs = require('fs')
const path = require('path')

const MANAGE = path.resolve(__dirname, '../src/views/fileversion/manage')
const file = path.join(MANAGE, 'index.vue')
let src = fs.readFileSync(file, 'utf8')
let lines = src.split(/\r?\n/)

function findLine(pred, from = 0) {
  for (let i = from; i < lines.length; i++) if (pred(lines[i])) return i
  return -1
}

// 定位网格视图：注释行 + 容器行
const gridComment = findLine(l => l.includes('<!-- 文件列表 - 网格视图 -->'))
const listComment = findLine(l => l.includes('<!-- 文件列表 - 列表视图 -->'))
const newComment = findLine(l => l.includes('<!-- 替换归档件已改为独立页面'))
if (gridComment < 0 || listComment < 0 || newComment < 0) throw new Error('未找到视图边界')

const gridTpl = [
  '    <!-- 文件列表 · 网格视图 -->',
  '    <file-grid-view v-if="viewMode === \'grid\'" ref="gridView"',
  '      :items="gridVisibleItems" :columns="gridColumns" :offset-y="gridOffsetY"',
  '      :total-height="gridTotalHeight" :batch-mode="batchMode" :selected-ids="selectedIds"',
  '      :empty="fileList.length === 0 && !loading" :loading="loading"',
  '      :can-remove-file="canRemoveFile"',
  '      @scroll="onScroll" @enter-directory="enterDirectory" @toggle-select="toggleSelect"',
  '      @download="handleDownload" @version="handleVersion" @more="handleFileMore"',
  '      @invalid="handleInvalid" @restore="handleRestore" @delete="handleDelete"',
  '      @set-tags="handleSetTags" @delete-folder="handleDeleteFolder" />',
  '',
  '    <!-- 文件列表 · 列表视图 -->',
  '    <file-list-view v-else ref="listView"',
  '      :items="listVisibleItems" :offset-y="listOffsetY" :total-height="listTotalHeight"',
  '      :batch-mode="batchMode" :selected-ids="selectedIds"',
  '      :empty="fileList.length === 0 && !loading" :loading="loading"',
  '      :can-remove-file="canRemoveFile"',
  '      @scroll="onScroll" @enter-directory="enterDirectory" @toggle-select="toggleSelect"',
  '      @download="handleDownload" @version="handleVersion" @more="handleFileMore"',
  '      @invalid="handleInvalid" @restore="handleRestore" @delete="handleDelete"',
  '      @set-tags="handleSetTags" @delete-folder="handleDeleteFolder" />'
]

// 替换 gridComment .. newComment-1
lines = [
  ...lines.slice(0, gridComment),
  ...gridTpl,
  '',
  ...lines.slice(newComment)
]
src = lines.join('\n')

// scrollContainer -> getScrollEl()
src = src.replace(/this\.\$refs\.scrollContainer/g, 'this.getScrollEl()')

// 注册组件与 import
src = src.replace(
  "import InvalidApplyDialog from './components/InvalidApplyDialog'",
  "import InvalidApplyDialog from './components/InvalidApplyDialog'\nimport FileGridView from './components/FileGridView'\nimport FileListView from './components/FileListView'"
)
src = src.replace(
  '    InvalidApplyDialog\n  },',
  '    InvalidApplyDialog,\n    FileGridView,\n    FileListView\n  },'
)

// 加 getScrollEl 方法（放到 methods 第一项）
src = src.replace(
  '  methods: {\n',
  `  methods: {
    /** 当前活动视图的滚动容器；两个视图互斥，只有一个存在 */
    getScrollEl() {
      if (this.viewMode === 'grid') {
        return (this.$refs.gridView && this.$refs.gridView.scrollEl) || null
      }
      return (this.$refs.listView && this.$refs.listView.scrollEl) || null
    },
`
)

fs.writeFileSync(file, src, 'utf8')
console.log('已替换。行数:', src.split('\n').length)
console.log('getScrollEl 出现次数:', (src.match(/getScrollEl\(\)/g) || []).length)
