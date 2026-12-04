import { listDevUsers } from '@/api/fileversion/reqcenter'
import { adminAllTasks } from '@/api/fileversion/devtask'

// 任务视图虚拟滚动：行高与表头高必须与 .admin-row / .admin-head 的 CSS 一致
const ADMIN_ROW_H = 52
const ADMIN_HEAD_H = 40
const ADMIN_OVERSCAN = 8
// 数据组工序表格：每批显示条数
const DATA_PROC_STEP = 15

/** 任务视图一组（系统组或工业化组）的初始状态 */
function adminEmptyView() {
  return {
    tasks: [],
    page: 0,
    noMore: false,
    loading: false,
    loadingMore: false,
    scrollTop: 0,
    viewportH: 480,
    reqSeq: 0,
    loadedKeyword: '',
    loadedFilter: null
  }
}

/**
 * 任务视图：系统组 / 工业化组两张表的虚拟滚动、分页追加与筛选。
 *
 * 使用方需提供：
 * - `showSystemTaskTable` / `showIndustrialTaskTable`（哪张表可见）
 * - `taskScopeGroups`（开发人员下拉取哪些组）
 * - `isAdmin`（管理员才回填数据组工序）
 * - 模板中 `ref="adminScrollSystem"` / `ref="adminScrollIndustrial"` / `ref="dataProcTable"`
 */
export default {
  data() {
    return {
      adminView: {
        system: adminEmptyView(),
        industrial: adminEmptyView()
      },
      adminPageSize: 50,
      adminKeyword: '',
      // 任务视图筛选条件（两张表共用）
      adminFilter: {
        categories: [],
        developUserId: null,
        // daterange 组件绑的是 [起, 止]，value-format=yyyy-MM-dd
        // 筛的是任务实际完成时间（real_finish_time）
        finishRange: null,
        sortBy: ''
      },
      // 开发人员下拉选项（系统组 + 工业化组合并去重）
      adminDevOptions: [],
      adminDataProcesses: [],
      // 数据组工序滚动加载：首屏与每次追加均为 15 条
      dataProcLimit: DATA_PROC_STEP
    }
  },
  methods: {
    /**
     * 把筛选控件收成请求参数。
     * 空值一律不传，后端按「参数缺失」判定不加条件。
     */
    buildAdminFilter() {
      const f = this.adminFilter || {}
      const join = arr => (arr && arr.length ? arr.join(',') : undefined)
      const range = f.finishRange || []
      return {
        categories: join(f.categories),
        developUserId: f.developUserId || undefined,
        finishBegin: range[0] || undefined,
        finishEnd: range[1] || undefined,
        sortBy: f.sortBy || undefined
      }
    },
    /** 重置筛选条件并重新查询 */
    resetAdminFilter() {
      this.adminFilter = {
        categories: [],
        developUserId: null,
        finishRange: null,
        sortBy: ''
      }
      this.getAdminAll()
    },
    /**
     * 加载开发人员下拉：管理员合并系统组 + 工业化组，派发人员取本组。
     * 失败不阻断筛选，只是下拉为空。
     */
    loadAdminDevOptions() {
      const groups = (this.taskScopeGroups && this.taskScopeGroups.length)
        ? this.taskScopeGroups
        : ['system', 'industrial']
      Promise.all(groups.map(g => listDevUsers(g).catch(() => ({ data: [] })))).then(list => {
        const seen = {}
        const opts = []
        list.forEach(res => {
          (res.data || []).forEach(u => {
            if (u && u.userId && !seen[u.userId]) {
              seen[u.userId] = true
              opts.push(u)
            }
          })
        })
        this.adminDevOptions = opts
      })
    },
    /** 当前可见的任务表：系统组在上，工业化组在下 */
    adminGroups() {
      const out = []
      if (this.showSystemTaskTable) out.push('system')
      if (this.showIndustrialTaskTable) out.push('industrial')
      return out
    },
    /** 某组的任务视图状态 */
    adminStateOf(group) {
      if (!this.adminView[group]) {
        this.$set(this.adminView, group, adminEmptyView())
      }
      return this.adminView[group]
    },
    /** 某组已加载的任务 */
    adminTasksOf(group) {
      return this.adminStateOf(group).tasks
    },
    /** 滚动容器（两张表各一个 ref） */
    adminScrollEl(group) {
      const name = group === 'system' ? 'adminScrollSystem' : 'adminScrollIndustrial'
      return this.$refs[name] || null
    },
    /** 某组可视区首行下标（滚动量里扣掉表头占位） */
    adminVisibleStartOf(group) {
      const top = Math.max(0, this.adminStateOf(group).scrollTop - ADMIN_HEAD_H)
      return Math.max(0, Math.floor(top / ADMIN_ROW_H) - ADMIN_OVERSCAN)
    },
    /** 某组当前需要渲染的行 */
    adminRowsOf(group) {
      const st = this.adminStateOf(group)
      const bottom = st.scrollTop + st.viewportH - ADMIN_HEAD_H
      const end = Math.min(st.tasks.length,
        Math.ceil(Math.max(0, bottom) / ADMIN_ROW_H) + ADMIN_OVERSCAN)
      return st.tasks.slice(this.adminVisibleStartOf(group), end)
    },
    /** 某组撑开滚动条的总高度 */
    adminTotalHeightOf(group) {
      return this.adminStateOf(group).tasks.length * ADMIN_ROW_H
    },
    /** 某组渲染块相对列表顶部的偏移 */
    adminOffsetYOf(group) {
      return this.adminVisibleStartOf(group) * ADMIN_ROW_H
    },
    /** 刷新所有可见的任务表（搜索 / 筛选 / 重置共用） */
    getAdminAll() {
      return Promise.all(this.adminGroups().map(g => this.loadAdminGroup(g, false)))
    },
    /**
     * 加载某组的任务。
     * append=false 重置并拉第一页；true 追加下一页。
     */
    loadAdminGroup(group, append) {
      if (!group) return Promise.resolve()
      const st = this.adminStateOf(group)
      const seq = ++st.reqSeq
      if (append) {
        st.loadingMore = true
      } else {
        // 重置：清空累积结果，回到第一页与列表顶部
        st.tasks = []
        st.page = 0
        st.noMore = false
        st.scrollTop = 0
        st.loading = true
        st.loadingMore = false
      }
      const page = append ? st.page + 1 : 1
      // 追加时沿用当前结果的关键词与筛选条件：输入框/下拉里的新值未点「筛选」不应混入
      const kw = append ? st.loadedKeyword : this.adminKeyword
      const filter = append ? (st.loadedFilter || {}) : this.buildAdminFilter()
      return adminAllTasks(page, this.adminPageSize, kw, [group], filter).then(res => {
        if (seq !== st.reqSeq) return
        const d = res.data || {}
        const rows = d.tasks || []
        st.tasks = append ? st.tasks.concat(rows) : rows
        if (!append) {
          st.loadedKeyword = kw
          st.loadedFilter = filter
          // 数据组工序只回传一次：由第一张表的结果填充
          if (this.isAdmin && group === this.adminGroups()[0]) {
            this.adminDataProcesses = d.dataProcesses || []
            this.dataProcLimit = DATA_PROC_STEP
            this.$nextTick(() => this.bindDataProcScroll())
          }
        }
        st.page = page
        st.noMore = !d.hasMore
      }).catch(() => {
        if (seq !== st.reqSeq) return
        // 失败时不再自动重试，避免滚动到底反复报错；已有结果保留，不清空
        st.noMore = true
      }).finally(() => {
        if (seq !== st.reqSeq) return
        st.loading = false
        st.loadingMore = false
        this.$nextTick(() => {
          this.updateAdminViewport(group)
          if (!append) {
            const el = this.adminScrollEl(group)
            if (el) el.scrollTop = 0
            st.scrollTop = 0
          }
        })
      })
    },
    /** 任务视图：滚动时更新可视区，接近底部自动取下一页 */
    onAdminScroll(group, e) {
      const st = this.adminStateOf(group)
      const el = e.target
      st.scrollTop = el.scrollTop
      if (st.loading || st.loadingMore || st.noMore) return
      // 距底部不足两行时取下一页
      if (el.scrollHeight - el.scrollTop - el.clientHeight < ADMIN_ROW_H * 2) {
        this.loadAdminGroup(group, true)
      }
    },
    /** 重算某组虚拟滚动的可视区高度 */
    updateAdminViewport(group) {
      const el = this.adminScrollEl(group)
      this.adminStateOf(group).viewportH = el ? el.clientHeight : 480
    },
    /** 数据组工序表：绑定内部滚动容器的监听（只绑一次） */
    bindDataProcScroll() {
      const table = this.$refs.dataProcTable
      const wrap = table && table.bodyWrapper
      if (!wrap || wrap.__dataProcBound) return
      wrap.__dataProcBound = true
      wrap.addEventListener('scroll', this.onDataProcScroll)
    },
    /** 数据组工序表：滚到底再多显示 15 条 */
    onDataProcScroll(e) {
      const el = e.target
      if (el.scrollHeight - el.scrollTop - el.clientHeight > 40) return
      if (this.dataProcLimit < this.adminDataProcesses.length) {
        this.dataProcLimit += DATA_PROC_STEP
      }
    }
  }
}
