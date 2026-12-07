<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import {
  Archive,
  ArrowUp,
  Download,
  FileCode2,
  FileText,
  Folder,
  Image as ImageIcon,
  RefreshCw,
} from 'lucide-vue-next'
import {
  NButton,
  NDrawer,
  NDrawerContent,
  NEmpty,
  NSpin,
  NTable,
  NTag,
  useMessage,
} from 'naive-ui'
import {
  svnApi,
  type SvnArchiveEntry,
  type SvnDirEntry,
  type SvnResourceItem,
} from '@/api/svn'

type ViewerMode = 'dir' | 'archive' | 'text' | 'binary' | 'unsupported'

const props = withDefaults(
  defineProps<{
    show: boolean
    remark?: string
    remarkName?: string
  }>(),
  {
    remark: '',
    remarkName: '',
  },
)

const emit = defineEmits<{
  'update:show': [val: boolean]
}>()

const message = useMessage()

const TEXT_EXT = new Set([
  'txt', 'log', 'csv', 'json', 'xml', 'ini', 'conf', 'bat', 'sh',
  'c', 'h', 'cpp', 'java', 'py', 'sql', 'md', 'properties', 'yml', 'yaml',
])
const IMAGE_EXT = new Set(['png', 'jpg', 'jpeg', 'gif', 'bmp', 'webp'])
const ARCHIVE_EXT = new Set(['zip', 'rar'])

const listLoading = ref(false)
const contentLoading = ref(false)
const downloading = ref(false)
const errorText = ref('')

const resources = ref<SvnResourceItem[]>([])
const activeIndex = ref(-1)
const current = ref<SvnResourceItem | null>(null)
const mode = ref<ViewerMode>('dir')

const entries = ref<SvnDirEntry[]>([])
const archiveName = ref('')
const archiveEntries = ref<SvnArchiveEntry[]>([])
const textContent = ref('')
const objectUrl = ref('')

const isPdf = computed(() => current.value?.ext?.toLowerCase() === 'pdf')
const isImage = computed(() => Boolean(current.value?.ext && IMAGE_EXT.has(current.value.ext.toLowerCase())))
const currentPath = computed(() => current.value?.path || current.value?.name || '')
const canGoUp = computed(() => currentPath.value.indexOf('/') > 0)

function revokeObjectUrl() {
  if (objectUrl.value) {
    URL.revokeObjectURL(objectUrl.value)
    objectUrl.value = ''
  }
}

function firstLine(err: unknown, fallback: string): string {
  return err instanceof Error ? err.message.split(/\r?\n/)[0] || fallback : fallback
}

function resolveMode(ext: string): ViewerMode {
  const lower = ext.toLowerCase()
  if (!lower) return 'dir'
  if (ARCHIVE_EXT.has(lower)) return 'archive'
  if (TEXT_EXT.has(lower)) return 'text'
  if (lower === 'pdf' || IMAGE_EXT.has(lower)) return 'binary'
  return 'unsupported'
}

async function loadResources() {
  const text = (props.remark || '').trim()
  resources.value = []
  activeIndex.value = -1
  current.value = null
  errorText.value = ''
  revokeObjectUrl()
  if (!text) return

  listLoading.value = true
  try {
    resources.value = await svnApi.remark(text)
    if (resources.value.length) {
      await pickResource(0)
    }
  } catch (err) {
    errorText.value = firstLine(err, '解析 SVN 地址失败')
  } finally {
    listLoading.value = false
  }
}

async function pickResource(index: number) {
  const item = resources.value[index]
  if (!item) return
  activeIndex.value = index
  current.value = { ...item }
  await loadCurrent()
}

async function loadCurrent() {
  const target = current.value
  if (!target) return
  errorText.value = ''
  revokeObjectUrl()
  const nextMode = resolveMode(target.ext || '')
  mode.value = nextMode

  if (nextMode === 'unsupported') return

  contentLoading.value = true
  try {
    if (nextMode === 'dir') {
      const data = await svnApi.list(target.url)
      entries.value = data?.entries ?? []
      current.value = {
        ...target,
        url: data?.url || target.url,
        path: data?.path || target.path,
      }
    } else if (nextMode === 'archive') {
      const data = await svnApi.archive(target.url)
      archiveName.value = data?.name || target.name
      archiveEntries.value = data?.entries ?? []
    } else if (nextMode === 'text') {
      const data = await svnApi.text(target.url)
      textContent.value = data?.content ?? ''
    } else if (nextMode === 'binary') {
      const blob = await svnApi.downloadBlob(target.url, true)
      objectUrl.value = URL.createObjectURL(blob)
    }
  } catch (err) {
    errorText.value = firstLine(err, '读取 SVN 资源失败')
    entries.value = []
    archiveEntries.value = []
    textContent.value = ''
  } finally {
    contentLoading.value = false
  }
}

function joinUrl(base: string, entry: SvnDirEntry): string {
  const normalized = base.endsWith('/') ? base : `${base}/`
  return `${normalized}${encodeURIComponent(entry.name)}${entry.directory ? '/' : ''}`
}

async function openEntry(entry: SvnDirEntry) {
  if (!current.value) return
  current.value = {
    url: joinUrl(current.value.url, entry),
    path: entry.path,
    name: entry.name,
    ext: entry.directory ? '' : entry.ext || '',
  }
  await loadCurrent()
}

async function goUp() {
  if (!current.value || !canGoUp.value) return
  const idx = currentPath.value.lastIndexOf('/')
  if (idx <= 0) return
  const parentPath = currentPath.value.slice(0, idx)
  const parentUrl = current.value.url.replace(/\/[^/]*\/?$/, '/')
  current.value = {
    url: parentUrl,
    path: parentPath,
    name: parentPath.split('/').pop() || parentPath,
    ext: '',
  }
  await loadCurrent()
}

async function handleDownload() {
  if (!current.value || downloading.value) return
  downloading.value = true
  try {
    const blob = await svnApi.downloadBlob(current.value.url, false)
    const link = document.createElement('a')
    const url = URL.createObjectURL(blob)
    link.href = url
    link.download = current.value.name || 'download'
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch (err) {
    message.error(firstLine(err, '下载失败'))
  } finally {
    downloading.value = false
  }
}

function iconOf(ext: string, isDir?: boolean) {
  if (isDir || !ext) return Folder
  const lower = ext.toLowerCase()
  if (ARCHIVE_EXT.has(lower)) return Archive
  if (IMAGE_EXT.has(lower)) return ImageIcon
  if (TEXT_EXT.has(lower)) return FileCode2
  return FileText
}

function humanSize(bytes: number): string {
  if (!bytes) return '—'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`
}

function formatTime(val?: string): string {
  return val ? String(val).replace('T', ' ').slice(0, 19) : '—'
}

watch(
  () => props.show,
  (visible) => {
    if (visible) {
      void loadResources()
    } else {
      revokeObjectUrl()
    }
  },
)

onBeforeUnmount(revokeObjectUrl)
</script>

<template>
  <n-drawer
    :show="show"
    width="76%"
    style="max-width: 1120px; min-width: 340px"
    placement="right"
    @update:show="(val) => emit('update:show', val)"
  >
    <n-drawer-content closable>
      <template #header>
        <div class="flex min-w-0 items-center gap-2.5 pr-4">
          <span class="text-[15.5px] font-semibold text-[var(--text-primary)]">SVN 资源</span>
          <n-tag v-if="remarkName" size="small" :bordered="false" type="primary">
            {{ remarkName }}
          </n-tag>
        </div>
      </template>

      <div class="grid min-h-[520px] h-full grid-cols-1 gap-4 lg:grid-cols-[260px_minmax(0,1fr)]">
        <!-- 左侧：备注解析出的地址清单 -->
        <aside class="flex flex-col overflow-hidden rounded-[12px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)]">
          <div class="flex items-center justify-between border-b border-[var(--border-hairline)] px-3.5 py-2.5 text-[12.5px] font-semibold text-[var(--text-secondary)]">
            <span>备注中的地址</span>
            <n-tag size="tiny" :bordered="false">{{ resources.length }}</n-tag>
          </div>
          <n-spin :show="listLoading" class="min-h-0 flex-1">
            <div v-if="resources.length" class="space-y-1 overflow-y-auto p-2">
              <button
                v-for="(item, index) in resources"
                :key="item.url"
                type="button"
                class="flex w-full items-center gap-2 rounded-[8px] px-2.5 py-2 text-left text-[13px] transition-colors"
                :class="
                  index === activeIndex
                    ? 'bg-[var(--brand-tint-bg)] font-medium text-[var(--brand-primary)]'
                    : 'text-[var(--text-primary)] hover:bg-[var(--card-bg)]'
                "
                @click="pickResource(index)"
              >
                <component :is="iconOf(item.ext)" :size="15" class="shrink-0" />
                <span class="min-w-0 flex-1 truncate" :title="item.name">{{ item.name }}</span>
                <span class="shrink-0 rounded bg-[var(--card-bg)] px-1.5 py-0.5 font-mono text-[10.5px] uppercase text-[var(--text-muted)]">
                  {{ item.ext || 'DIR' }}
                </span>
              </button>
            </div>
            <div v-else class="flex min-h-[240px] items-center justify-center p-4">
              <n-empty description="这条备注里没有 SVN 地址" />
            </div>
          </n-spin>
        </aside>

        <!-- 右侧：面包屑 + 浏览/预览主区 -->
        <section class="flex min-w-0 flex-col overflow-hidden rounded-[12px] border border-[var(--border-hairline)] bg-[var(--card-bg)]">
          <div v-if="!current && !errorText" class="flex flex-1 items-center justify-center p-8">
            <n-empty description="从左侧选择一个 SVN 地址" />
          </div>

          <template v-else>
            <!-- 工具栏 / 面包屑 -->
            <div v-if="current" class="flex flex-wrap items-center gap-2 border-b border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-3.5 py-2.5">
              <n-button size="tiny" secondary :disabled="!canGoUp || contentLoading" @click="goUp">
                <template #icon><ArrowUp :size="12" /></template>
                上级
              </n-button>
              <span class="min-w-0 flex-1 truncate font-mono text-[12px] text-[var(--text-secondary)]" :title="current.url">
                {{ currentPath }}
              </span>
              <n-button size="tiny" secondary :loading="contentLoading" @click="loadCurrent">
                <template #icon><RefreshCw :size="12" /></template>
                刷新
              </n-button>
              <n-button size="tiny" type="primary" :loading="downloading" @click="handleDownload">
                <template #icon><Download :size="12" /></template>
                下载
              </n-button>
            </div>

            <!-- 主内容区 -->
            <div v-if="errorText" class="flex flex-1 flex-col items-center justify-center gap-3 p-8 text-center">
              <p class="text-[14px] font-medium text-[var(--status-danger-text)]">{{ errorText }}</p>
              <n-button secondary type="primary" @click="current ? loadCurrent() : loadResources()">
                <template #icon><RefreshCw :size="14" /></template>
                重试
              </n-button>
            </div>

            <n-spin v-else :show="contentLoading" class="min-h-0 flex-1 overflow-auto p-3.5">
              <!-- 目录列表 -->
              <div v-if="mode === 'dir'" class="overflow-hidden rounded-[10px] border border-[var(--border-hairline)]">
                <div v-if="entries.length" class="overflow-x-auto">
                  <n-table class="aura-native-table" :bordered="false" :single-line="false">
                    <thead>
                      <tr>
                        <th class="min-w-[240px]">名称</th>
                        <th class="whitespace-nowrap">大小</th>
                        <th class="whitespace-nowrap">修改时间</th>
                      </tr>
                    </thead>
                    <tbody>
                      <tr v-for="entry in entries" :key="entry.path || entry.name">
                        <td>
                          <button
                            type="button"
                            class="inline-flex items-center gap-2 text-left font-medium text-[var(--brand-primary)] hover:underline"
                            @click="openEntry(entry)"
                          >
                            <component :is="iconOf(entry.ext, entry.directory)" :size="15" class="shrink-0" />
                            <span>{{ entry.name }}</span>
                          </button>
                        </td>
                        <td class="whitespace-nowrap font-mono tabular-nums text-[var(--text-secondary)]">
                          {{ entry.directory ? '—' : humanSize(entry.size) }}
                        </td>
                        <td class="whitespace-nowrap font-mono tabular-nums text-[var(--text-secondary)]">
                          {{ formatTime(entry.lastModified) }}
                        </td>
                      </tr>
                    </tbody>
                  </n-table>
                </div>
                <n-empty v-else description="当前目录为空" class="py-10" />
              </div>

              <!-- 压缩包条目清单 -->
              <div v-else-if="mode === 'archive'" class="space-y-2.5">
                <div class="text-[12.5px] font-medium text-[var(--text-secondary)]">
                  {{ archiveName || current?.name }} · 共 {{ archiveEntries.length }} 个条目
                </div>
                <div class="overflow-hidden rounded-[10px] border border-[var(--border-hairline)]">
                  <div v-if="archiveEntries.length" class="overflow-x-auto">
                    <n-table class="aura-native-table" :bordered="false" :single-line="false">
                      <thead>
                        <tr>
                          <th>包内路径</th>
                          <th class="whitespace-nowrap">大小</th>
                        </tr>
                      </thead>
                      <tbody>
                        <tr v-for="item in archiveEntries" :key="item.name">
                          <td class="font-mono text-[12.5px]">{{ item.name }}</td>
                          <td class="whitespace-nowrap font-mono tabular-nums text-[var(--text-secondary)]">
                            {{ item.directory ? '—' : humanSize(item.size) }}
                          </td>
                        </tr>
                      </tbody>
                    </n-table>
                  </div>
                  <n-empty v-else description="压缩包内无条目" class="py-10" />
                </div>
              </div>

              <!-- 文本预览 -->
              <pre
                v-else-if="mode === 'text'"
                class="overflow-auto rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-4 font-mono text-[12.5px] leading-relaxed text-[var(--text-primary)]"
              >{{ textContent || '（文件为空）' }}</pre>

              <!-- 图片 / PDF 预览 -->
              <div
                v-else-if="mode === 'binary'"
                class="flex min-h-[420px] items-center justify-center rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] p-3"
              >
                <img
                  v-if="isImage && objectUrl"
                  :src="objectUrl"
                  :alt="current?.name || ''"
                  class="max-h-[68vh] max-w-full rounded-[8px] object-contain"
                />
                <iframe
                  v-else-if="isPdf && objectUrl"
                  :src="objectUrl"
                  class="h-[68vh] w-full rounded-[8px] border-0"
                />
                <n-empty v-else description="正在准备预览文件" />
              </div>

              <!-- 不支持预览 -->
              <div
                v-else
                class="flex flex-col items-center justify-center gap-3 rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] py-14 text-center"
              >
                <FileText :size="34" class="text-[var(--text-muted)]" />
                <p class="text-[14px] font-medium text-[var(--text-primary)]">该类型不支持在线预览，请下载后查看</p>
                <p class="font-mono text-[12px] text-[var(--text-muted)]">{{ current?.name }}</p>
                <n-button size="small" type="primary" :loading="downloading" @click="handleDownload">
                  <template #icon><Download :size="13" /></template>
                  立即下载
                </n-button>
              </div>
            </n-spin>
          </template>
        </section>
      </div>
    </n-drawer-content>
  </n-drawer>
</template>
