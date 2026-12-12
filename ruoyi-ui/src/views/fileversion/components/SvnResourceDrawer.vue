<template>
  <el-drawer :visible.sync="innerVisible" :size="drawerSize" append-to-body
    :with-header="false" custom-class="svn-drawer" @close="onClose">
    <div class="svn-panel">
      <div class="svn-head">
        <span class="svn-title">SVN 资源</span>
        <span v-if="remark" class="svn-sub">{{ remarkName }}</span>
        <el-button class="svn-close" size="mini" icon="el-icon-close" circle @click="innerVisible = false" />
      </div>

      <!-- 组工业化包工序填写的包名；与 SVN 地址无关，仅展示 -->
      <div v-if="packageName" class="svn-pkg-bar">
        <span class="svn-pkg-label">包名</span>
        <span class="svn-pkg-val">{{ packageName }}</span>
      </div>

      <!-- 左：地址清单；右：目录 / 预览 -->
      <div class="svn-body">
        <aside class="svn-side">
          <div class="svn-side-title">备注里的地址 <el-tag size="mini">{{ resources.length }}</el-tag></div>
          <ul v-if="resources.length" class="svn-list">
            <li v-for="(r, i) in resources" :key="i"
              :class="{ 'is-active': i === activeIndex }" @click="pickResource(i)">
              <i :class="iconOf(r)"></i>
              <span class="svn-list-name" :title="r.name">{{ r.name }}</span>
              <span class="svn-list-ext">{{ r.ext || 'DIR' }}</span>
            </li>
          </ul>
          <div v-else class="svn-empty">
            {{ packageName ? '这条工序只有包名，没有 SVN 地址' : '这条备注里没有 SVN 地址' }}
          </div>
        </aside>

        <section class="svn-main">
          <div v-if="!current && !packageName" class="svn-empty big">从左侧选一个地址</div>
          <div v-else-if="!current" class="svn-empty big">
            这条工序没有可浏览的 SVN 地址
            <div v-if="packageName" class="svn-hint">包名：{{ packageName }}</div>
          </div>
          <template v-else>
            <!-- 面包屑 -->
            <div class="svn-crumb">
              <el-button size="mini" icon="el-icon-top" :disabled="!canGoUp" @click="goUp">上级</el-button>
              <span class="svn-crumb-path" :title="current.url">{{ currentPath }}</span>
              <el-button size="mini" icon="el-icon-refresh" :loading="loading" @click="reload">刷新</el-button>
              <el-button size="mini" type="primary" icon="el-icon-download"
                @click="download(current)">下载</el-button>
            </div>

            <div v-loading="loading" class="svn-content">
              <!-- 目录 -->
              <el-table v-if="isDir" :data="entries" size="mini" border
                :default-sort="{ prop: 'directory', order: 'descending' }">
                <el-table-column label="名称" min-width="320" show-overflow-tooltip sortable prop="name">
                  <template slot-scope="s">
                    <i :class="iconOf(s.row)" class="svn-row-icon"></i>
                    <el-link v-if="s.row.directory" type="primary" :underline="false"
                      @click="enter(s.row)">{{ s.row.name }}</el-link>
                    <el-link v-else type="primary" :underline="false"
                      @click="openFile(s.row)">{{ s.row.name }}</el-link>
                  </template>
                </el-table-column>
                <el-table-column label="大小" width="110" align="right">
                  <template slot-scope="s">{{ s.row.directory ? '--' : humanSize(s.row.size) }}</template>
                </el-table-column>
                <el-table-column label="修改时间" width="170" align="center">
                  <template slot-scope="s">{{ fmtTime(s.row.lastModified) }}</template>
                </el-table-column>
              </el-table>

              <!-- 压缩包清单 -->
              <template v-else-if="mode === 'archive'">
                <div class="svn-archive-head">
                  {{ archiveName }} 共 {{ archiveEntries.length }} 个条目
                </div>
                <el-table :data="archiveEntries" size="mini" border max-height="560">
                  <el-table-column label="包内路径" prop="name" min-width="420" show-overflow-tooltip />
                  <el-table-column label="大小" width="110" align="right">
                    <template slot-scope="s">{{ s.row.directory ? '--' : humanSize(s.row.size) }}</template>
                  </el-table-column>
                </el-table>
              </template>

              <!-- 文本预览 -->
              <pre v-else-if="mode === 'text'" class="svn-text">{{ textContent }}</pre>

              <!-- pdf / 图片：取 blob 后本地对象 URL -->
              <div v-else-if="mode === 'binary'" class="svn-binary">
                <img v-if="isImage" :src="objectUrl" class="svn-img" alt="">
                <iframe v-else-if="isPdf" :src="objectUrl" class="svn-pdf" />
              </div>

              <!-- Office 等：不预览 -->
              <div v-else-if="mode === 'unsupported'" class="svn-empty big">
                该类型不支持预览，请下载后查看
                <div class="svn-hint">{{ current.name }}</div>
              </div>

              <!-- 读取失败：网络不可达 / 目录不存在 / 无权限 -->
              <div v-else-if="mode === 'error'" class="svn-error">
                <i class="el-icon-warning-outline svn-error-icon"></i>
                <div class="svn-error-msg">{{ errorMessage }}</div>
                <div class="svn-error-tip">
                  服务器侧访问不到该地址时，可用浏览器直接打开（需输入 SVN 账号）。
                </div>
                <div class="svn-error-actions">
                  <el-button size="mini" type="primary" icon="el-icon-link"
                    @click="openExternal">用浏览器打开</el-button>
                  <el-button size="mini" icon="el-icon-document-copy" @click="copyUrl">复制地址</el-button>
                  <el-button size="mini" icon="el-icon-refresh" @click="reload">重试</el-button>
                </div>
                <div class="svn-hint svn-error-url">{{ current && current.url }}</div>
              </div>
            </div>
          </template>
        </section>
      </div>
    </div>
  </el-drawer>
</template>

<script>
import { svnRemark, svnList, svnArchive, svnText, svnDownloadBlob } from '@/api/fileversion/svn'

/** 可文本预览的扩展名 */
const TEXT_EXT = ['txt', 'log', 'csv', 'json', 'xml', 'ini', 'conf', 'bat', 'sh', 'c', 'h', 'cpp',
  'java', 'py', 'sql', 'md', 'properties', 'yml', 'yaml']
/** 浏览器可内联显示的 */
const IMAGE_EXT = ['png', 'jpg', 'jpeg', 'gif', 'bmp', 'webp']
const ARCHIVE_EXT = ['zip', 'rar']

/**
 * SVN 资源抽屉：展示工序备注里的 SVN 地址，可浏览目录、预览文本、看压缩包清单。
 * <p>
 * 通过 v-model 控制显隐；传 remark 后自动解析地址。
 */
export default {
  name: 'SvnResourceDrawer',
  props: {
    visible: { type: Boolean, default: false },
    remark: { type: String, default: '' },
    /** 组工业化包工序的包名；仅展示，不参与 SVN 地址解析 */
    packageName: { type: String, default: '' },
    /** 备注所属工序名，仅用于标题旁提示 */
    remarkName: { type: String, default: '' },
    /** 直接给定的地址列表，优先于 remark 解析；元素为 { url, name } */
    urls: { type: Array, default: () => [] },
    size: { type: String, default: '75%' }
  },
  data() {
    return {
      innerVisible: false,
      drawerSize: '75%',
      resources: [],
      activeIndex: -1,
      loading: false,
      /** 当前查看的地址 */
      current: null,
      /** 'dir' | 'archive' | 'text' | 'binary' | 'unsupported' | 'error' */
      mode: 'dir',
      entries: [],
      archiveName: '',
      archiveEntries: [],
      textContent: '',
      objectUrl: '',
      /** mode=error 时的提示文案 */
      errorMessage: ''
    }
  },
  computed: {
    isDir() {
      return this.mode === 'dir'
    },
    isPdf() {
      return this.current && this.current.ext === 'pdf'
    },
    isImage() {
      return this.current && IMAGE_EXT.indexOf(this.current.ext) >= 0
    },
    canGoUp() {
      if (!this.current) {
        return false
      }
      return this.currentPath.indexOf('/') > 0
    },
    currentPath() {
      return (this.current && (this.current.path || this.current.name)) || ''
    }
  },
  watch: {
    visible: {
      immediate: true,
      handler(v) {
        this.innerVisible = v
        if (v) {
          this.drawerSize = this.size
          this.loadResources()
        }
      }
    },
    innerVisible(v) {
      this.$emit('update:visible', v)
    }
  },
  beforeDestroy() {
    this.revokeObjectUrl()
  },
  methods: {
    loadResources() {
      // 结构化地址优先：检查表等数据源已经存了每条地址，不需要再从文本抽取
      if (this.urls && this.urls.length) {
        this.resources = this.urls.map(u => {
          const url = u.url || ''
          const name = u.name || url.split('/').pop() || url
          const dot = name.lastIndexOf('.')
          return {
            url: url,
            path: url,
            name: name,
            ext: dot > 0 ? name.substring(dot + 1).toUpperCase() : ''
          }
        })
        if (this.resources.length) {
          this.pickResource(0)
        }
        return
      }
      const text = this.remark || ''
      if (!text.trim()) {
        this.resources = []
        return
      }
      svnRemark(text).then(res => {
        this.resources = res.data || []
        if (this.resources.length) {
          this.pickResource(0)
        }
      }).catch(() => {
        this.resources = []
      })
    },
    pickResource(i) {
      this.activeIndex = i
      const r = this.resources[i]
      if (!r) {
        return
      }
      this.revokeObjectUrl()
      this.current = { url: r.url, path: r.path, name: r.name, ext: r.ext }
      this.loadCurrent()
    },
    /** 按扩展名决定怎么看 */
    loadCurrent() {
      const r = this.current
      if (!r) {
        return
      }
      if (ARCHIVE_EXT.indexOf(r.ext) >= 0) {
        this.mode = 'archive'
        this.loadArchive(r)
      } else if (TEXT_EXT.indexOf(r.ext) >= 0) {
        this.mode = 'text'
        this.loadText(r)
      } else if (r.ext === 'pdf' || IMAGE_EXT.indexOf(r.ext) >= 0) {
        this.mode = 'binary'
        this.loadBinary(r)
      } else if (!r.ext) {
        // 无扩展名：当目录看
        this.mode = 'dir'
        this.loadDir(r)
      } else {
        this.mode = 'unsupported'
      }
    },
    loadDir(r) {
      this.loading = true
      this.errorMessage = ''
      svnList(r.url).then(res => {
        const d = res.data || {}
        if (d.unavailable) {
          this.entries = []
          this.loading = false
          this.failWith({ message: d.message }, '服务器无法访问该地址')
          return
        }
        this.entries = d.entries || []
        this.current = Object.assign({}, r, { url: d.url || r.url, path: d.path || r.path })
        this.loading = false
      }).catch(err => {
        this.entries = []
        this.loading = false
        this.failWith(err, '目录读取失败')
      })
    },
    /** 请求失败：保留后端给出的原因，切到错误态而不是伪装成不支持预览 */
    failWith(err, fallback) {
      const msg = (err && err.message) || fallback
      this.errorMessage = msg
      this.mode = 'error'
    },
    loadArchive(r) {
      this.loading = true
      this.errorMessage = ''
      svnArchive(r.url).then(res => {
        const d = res.data || {}
        if (d.unavailable) {
          this.archiveEntries = []
          this.loading = false
          this.failWith({ message: d.message }, '服务器无法访问该地址')
          return
        }
        this.archiveName = d.name || r.name
        this.archiveEntries = d.entries || []
        this.loading = false
      }).catch(err => {
        this.archiveEntries = []
        this.loading = false
        this.failWith(err, '压缩包读取失败')
      })
    },
    loadText(r) {
      this.loading = true
      this.errorMessage = ''
      svnText(r.url).then(res => {
        const d = res.data || {}
        if (d.unavailable) {
          this.textContent = ''
          this.loading = false
          this.failWith({ message: d.message }, '服务器无法访问该地址')
          return
        }
        this.textContent = d.content || ''
        this.loading = false
      }).catch(err => {
        this.textContent = ''
        this.loading = false
        this.failWith(err, '文本读取失败')
      })
    },
    loadBinary(r) {
      this.loading = true
      this.errorMessage = ''
      this.revokeObjectUrl()
      svnDownloadBlob(r.url, true).then(blob => {
        this.objectUrl = URL.createObjectURL(blob)
        this.loading = false
      }).catch(err => {
        this.loading = false
        this.failWith(err, '文件读取失败')
      })
    },
    enter(row) {
      const url = this.joinUrl(this.current.url, row)
      this.current = { url, path: row.path, name: row.name, ext: row.ext }
      this.mode = 'dir'
      this.loadDir(this.current)
    },
    goUp() {
      const path = this.currentPath || ''
      const idx = path.lastIndexOf('/')
      if (idx <= 0) {
        return
      }
      const parentPath = path.substring(0, idx)
      const url = this.current.url.replace(/\/[^/]*\/?$/, '/')
      this.current = { url, path: parentPath, name: parentPath.split('/').pop() || '', ext: '' }
      this.mode = 'dir'
      this.loadDir(this.current)
    },
    openFile(row) {
      this.current = { url: this.joinUrl(this.current.url, row), path: row.path, name: row.name, ext: row.ext }
      this.loadCurrent()
    },
    joinUrl(base, row) {
      const b = base.endsWith('/') ? base : base + '/'
      return b + encodeURIComponent(row.name) + (row.directory ? '/' : '')
    },
    reload() {
      if (!this.current) {
        return
      }
      this.loadCurrent()
    },
    download(r) {
      svnDownloadBlob(r.url, false).then(blob => {
        const a = document.createElement('a')
        a.href = URL.createObjectURL(blob)
        a.download = r.name || 'download'
        document.body.appendChild(a)
        a.click()
        document.body.removeChild(a)
        setTimeout(() => URL.revokeObjectURL(a.href), 1000)
      }).catch(err => {
        this.failWith(err, '下载失败')
      })
    },
    /** 复制当前地址；内网 http 环境下 navigator.clipboard 不可用，走 execCommand */
    copyUrl() {
      const url = (this.current && this.current.url) || ''
      if (!url) {
        return
      }
      const ta = document.createElement('textarea')
      ta.value = url
      ta.setAttribute('readonly', '')
      ta.style.position = 'fixed'
      ta.style.top = '-1000px'
      document.body.appendChild(ta)
      ta.select()
      let ok = false
      try {
        ok = document.execCommand('copy')
      } catch (e) {
        ok = false
      }
      document.body.removeChild(ta)
      if (ok) {
        this.$modal ? this.$modal.msgSuccess('地址已复制') : this.$message.success('地址已复制')
      } else {
        this.$message.warning('复制失败，请手动选中地址复制')
      }
    },
    /** 用浏览器直接打开：绕过后端代理，适合客户端本身能访问内网的场景 */
    openExternal() {
      const url = (this.current && this.current.url) || ''
      if (url) {
        window.open(url, '_blank', 'noopener')
      }
    },
    revokeObjectUrl() {
      if (this.objectUrl) {
        URL.revokeObjectURL(this.objectUrl)
        this.objectUrl = ''
      }
    },
    onClose() {
      this.revokeObjectUrl()
      this.$emit('update:visible', false)
    },
    iconOf(row) {
      if (row.directory) {
        return 'el-icon-folder'
      }
      const e = row.ext || ''
      if (ARCHIVE_EXT.indexOf(e) >= 0) {
        return 'el-icon-box'
      }
      if (e === 'pdf') {
        return 'el-icon-document'
      }
      if (IMAGE_EXT.indexOf(e) >= 0) {
        return 'el-icon-picture-outline'
      }
      return 'el-icon-document'
    },
    humanSize(n) {
      const v = Number(n) || 0
      if (v < 1024) {
        return v + ' B'
      }
      if (v < 1024 * 1024) {
        return (v / 1024).toFixed(1) + ' KB'
      }
      if (v < 1024 * 1024 * 1024) {
        return (v / 1024 / 1024).toFixed(1) + ' MB'
      }
      return (v / 1024 / 1024 / 1024).toFixed(2) + ' GB'
    },
    fmtTime(v) {
      if (!v) {
        return '--'
      }
      return String(v).replace('T', ' ').slice(0, 19)
    }
  }
}
</script>

<style scoped>
.svn-panel { height: 100vh; display: flex; flex-direction: column; }
.svn-head {
  display: flex; align-items: center; gap: 10px;
  padding: 14px 20px; border-bottom: 1px solid #ebeef5;
}
.svn-title { font-size: 15px; font-weight: 600; }
.svn-sub { color: #909399; font-size: 13px; }
.svn-close { margin-left: auto; }
.svn-body { flex: 1; display: flex; min-height: 0; }
.svn-side {
  width: 320px; border-right: 1px solid #ebeef5;
  display: flex; flex-direction: column; min-height: 0;
}
.svn-side-title { padding: 10px 14px; font-size: 13px; color: #606266; }
.svn-list { flex: 1; overflow-y: auto; margin: 0; padding: 0; list-style: none; }
.svn-list li {
  display: flex; align-items: center; gap: 8px;
  padding: 8px 14px; cursor: pointer; font-size: 13px;
}
.svn-list li:hover { background: #f5f7fa; }
.svn-list li.is-active { background: #ecf5ff; color: #409eff; }
.svn-list-name { flex: 1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.svn-list-ext { color: #909399; font-size: 12px; }
.svn-main { flex: 1; display: flex; flex-direction: column; min-width: 0; }
.svn-crumb {
  display: flex; align-items: center; gap: 8px;
  padding: 10px 16px; border-bottom: 1px solid #ebeef5;
}
.svn-crumb-path { flex: 1; color: #606266; font-size: 12px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.svn-content { flex: 1; overflow: auto; padding: 12px 16px; }
.svn-row-icon { margin-right: 6px; color: #909399; }
.svn-text {
  margin: 0; padding: 12px; background: #fafafa; border: 1px solid #ebeef5;
  font-size: 12px; line-height: 1.6; white-space: pre-wrap; word-break: break-all;
}
.svn-img { max-width: 100%; }
.svn-pdf { width: 100%; height: 78vh; border: none; }
.svn-archive-head { margin-bottom: 8px; font-size: 13px; color: #606266; }
.svn-empty { padding: 20px 14px; color: #909399; font-size: 13px; }
.svn-empty.big { padding: 60px 0; text-align: center; }
.svn-hint { margin-top: 8px; color: #c0c4cc; font-size: 12px; }

/* 包名条：组工业化包工序的产出标识 */
.svn-pkg-bar {
  display: flex; align-items: center; gap: 10px;
  padding: 10px 20px; background: #f4f8ff; border-bottom: 1px solid #e4edff;
}
.svn-pkg-label { color: #909399; font-size: 12px; }
.svn-pkg-val { color: #303133; font-size: 13px; font-family: Menlo, Consolas, monospace; }

/* 读取失败提示 */
.svn-error { padding: 50px 24px; text-align: center; }
.svn-error-icon { font-size: 40px; color: #e6a23c; }
.svn-error-msg { margin-top: 12px; color: #606266; font-size: 14px; }
.svn-error-tip { margin-top: 8px; color: #909399; font-size: 12px; }
.svn-error-actions { margin-top: 16px; }
.svn-error-url { margin-top: 14px; word-break: break-all; }
</style>
