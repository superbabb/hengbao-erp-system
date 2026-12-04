<template>
  <div :class="{'hidden':hidden}" class="pagination-container">
    <el-pagination
      :background="background"
      :current-page.sync="currentPage"
      :page-size.sync="pageSize"
      :layout="layout"
      :page-sizes="pageSizes"
      :pager-count="pagerCount"
      :total="safeTotal"
      v-bind="$attrs"
      @size-change="handleSizeChange"
      @current-change="handleCurrentChange"
    />
  </div>
</template>

<script>
import { scrollTo } from '@/utils/scroll-to'

export default {
  name: 'Pagination',
  props: {
    total: {
      required: true,
      type: Number
    },
    page: {
      type: Number,
      default: 1
    },
    limit: {
      type: Number,
      default: 20
    },
    pageSizes: {
      type: Array,
      default() {
        return [10, 20, 30, 50]
      }
    },
    // 移动端页码按钮的数量端默认值5
    pagerCount: {
      type: Number,
      default: document.body.clientWidth < 992 ? 5 : 7
    },
    layout: {
      type: String,
      default: 'total, sizes, prev, pager, next, jumper'
    },
    background: {
      type: Boolean,
      default: true
    },
    autoScroll: {
      type: Boolean,
      default: true
    },
    hidden: {
      type: Boolean,
      default: false
    }
  },
  data() {
    return {
    }
  },
  computed: {
    /**
     * total 必须是有效非负数字。
     * el-pagination 的 internalPageCount 只在 typeof total === 'number' 时才算页码总数，
     * 否则返回 null，next 按钮永远不置灰、页码也不封顶。
     */
    safeTotal() {
      const n = Number(this.total)
      return Number.isFinite(n) && n > 0 ? n : 0
    },
    /**
     * 每页条数必须是正整数。
     * el-pagination 内部用 isNaN(val) ? 10 : val 赋值，而 isNaN(0) 和 isNaN(null) 都是 false，
     * 会把 0 当真值，导致页面总数 = total / 0 = 无穷大，于是能无限翻页。
     */
    safeLimit() {
      const n = Number(this.limit)
      return Number.isFinite(n) && n > 0 ? Math.floor(n) : 10
    },
    currentPage: {
      get() {
        const n = Number(this.page)
        return Number.isFinite(n) && n >= 1 ? Math.floor(n) : 1
      },
      set(val) {
        this.$emit('update:page', val)
      }
    },
    pageSize: {
      get() {
        return this.safeLimit
      },
      set(val) {
        this.$emit('update:limit', val)
      }
    }
  },
  methods: {
    handleSizeChange(val) {
      if (this.currentPage * val > this.safeTotal) {
        this.currentPage = 1
      }
      this.$emit('pagination', { page: this.currentPage, limit: val })
      if (this.autoScroll) {
        scrollTo(0, 800)
      }
    },
    handleCurrentChange(val) {
      this.$emit('pagination', { page: val, limit: this.pageSize })
      if (this.autoScroll) {
        scrollTo(0, 800)
      }
    }
  }
}
</script>

<style scoped>
.pagination-container {
  background: #fff;
}
.pagination-container.hidden {
  display: none;
}
</style>
