import { listCombo, getComboDetail } from '@/api/fileversion/combo'

/**
 * 临时派单 · 组合与需求表混合检索。
 *
 * 组合只在工业化组有意义：开关与组合行都由 canTempPickCombo 控制。
 * 使用方需提供 `tempGroup`（当前选中的组）、`myGroups`、`tempFiles`、`tempKeyword`。
 * 模板中表格需 `ref="tempTable"`。
 */
export default {
  data() {
    return {
      // 组合检索开关：默认关闭 —— 组合是批量快捷方式，主体仍是需求表
      showTempCombos: false,
      tempCombos: [],
      // 当前勾中的组合行，派发时整单带入
      tempCombo: null
    }
  },
  computed: {
    /** 工业化组的临时派单才能检索组合 */
    canTempPickCombo() {
      return this.tempGroupCode === 'industrial'
    },
    /** 选中组合的成员表，按槽位顺序 */
    tempComboMembers() {
      return (this.tempCombo && this.tempCombo.items) || []
    },
    /**
     * 组合行：关键词本地过滤（组合只有十几个，不必走后端）。
     * combo_label 是成员文件名用 $ 拼接的串，命中任一成员即算命中。
     */
    comboRows() {
      if (!this.canTempPickCombo || !this.showTempCombos) {
        return []
      }
      const k = String(this.tempKeyword || '').trim().toLowerCase()
      const list = this.tempCombos || []
      const hit = !k ? list : list.filter(c => String(c.comboLabel || '').toLowerCase().indexOf(k) >= 0)
      return hit.map(c => Object.assign({}, c, {
        // 组合行没有真实 fileId，用合成键做 row-key
        rowKey: 'C:' + c.comboId,
        rowType: 'combo'
      }))
    },
    /** 表格数据：组合行在前，需求表行在后 */
    tempRows() {
      const files = (this.tempFiles || []).map(f => Object.assign({}, f, {
        rowKey: 'F:' + f.fileId,
        rowType: 'file'
      }))
      return this.comboRows.concat(files)
    },
    /** 底部按钮的派发张数：组合优先，其次表格勾选 */
    tempDispatchCount() {
      if (this.tempCombo) {
        return this.tempComboMembers.length
      }
      return this.tempSelected.length
    }
  },
  methods: {
    /** 可选组合：全部未删除组合。已派发的也要列，临时派单本身就是为了返工 */
    loadTempCombos() {
      if (!this.canTempPickCombo) {
        this.tempCombos = []
        return
      }
      listCombo({ pageNum: 1, pageSize: 200 }).then(res => {
        this.tempCombos = res.rows || []
      }).catch(() => {
        this.tempCombos = []
      })
    },
    /** 勾中组合行：拉全量成员，供下方列清单与整单派发 */
    fetchTempCombo(comboId) {
      if (!comboId) {
        this.tempCombo = null
        return
      }
      getComboDetail(comboId).then(res => {
        this.tempCombo = res.data || null
      }).catch(() => {
        this.tempCombo = null
      })
    },
    /** 组合行标题：成员名用 $ 拼接，取首段 + 「等 N 张」 */
    comboRowTitle(row) {
      const name = String((row && row.comboLabel) || '').split('$')[0] || '--'
      const n = (row && row.elemCount) || 1
      return n > 1 ? name + ' 等 ' + n + ' 张' : name
    }
  }
}
