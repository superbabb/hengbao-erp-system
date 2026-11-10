import { listCombo, getComboDetail } from '@/api/fileversion/combo'

/**
 * 临时派单 · 按组合整单派。
 *
 * 使用方需提供 `tempGroup`（当前选中的组）与 `myGroups`。
 * 模板中表格需 `ref="tempTable"`。
 */
export default {
  data() {
    return {
      // 工业化组临时派单：按组合整单派
      tempComboId: null,
      tempCombos: [],
      tempCombo: null
    }
  },
  computed: {
    /** 工业化组的临时派单可按组合整单派 */
    canTempPickCombo() {
      return this.tempGroupCode === 'industrial'
    },
    /** 选中组合的成员表，按槽位顺序 */
    tempComboMembers() {
      return (this.tempCombo && this.tempCombo.items) || []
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
        return
      }
      listCombo({ pageNum: 1, pageSize: 200 }).then(res => {
        this.tempCombos = res.rows || []
      }).catch(() => {
        this.tempCombos = []
      })
    },
    /** 选中组合：拉全量成员并清空表格勾选，两者不混用 */
    onTempComboChange(comboId) {
      if (!comboId) {
        this.tempCombo = null
        return
      }
      this.tempSelected = []
      const t = this.$refs.tempTable
      if (t) {
        t.clearSelection()
      }
      getComboDetail(comboId).then(res => {
        this.tempCombo = res.data || null
      }).catch(() => {
        this.tempCombo = null
      })
    }
  }
}
