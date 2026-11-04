<template>
  <!--
    右下角提醒浮层：有未读时才渲染，只有点击才消失。
    单一实例，轮询多少次都不会叠加。
  -->
  <transition name="notice-pop">
    <div v-if="visible" class="notice-pop" @click="handleClick">
      <i class="el-icon-bell notice-pop-icon"></i>
      <div class="notice-pop-main">
        <div class="notice-pop-title">{{ title }}</div>
        <div class="notice-pop-desc">{{ desc }}</div>
      </div>
      <i class="el-icon-arrow-right notice-pop-arrow"></i>
    </div>
  </transition>
</template>

<script>
import { getUnreadNotices, markAllNoticesRead } from '@/api/fileversion/notice'

const POLL_INTERVAL = 20000

export default {
  name: 'NoticeBell',
  data() {
    return {
      total: 0,
      items: [],
      timer: null
    }
  },
  computed: {
    visible() {
      return this.total > 0 && this.items.length > 0
    },
    title() {
      return '你有 ' + this.total + ' 条新提醒'
    },
    desc() {
      const first = this.items[0]
      if (!first) {
        return ''
      }
      const text = first.content || first.title || ''
      return this.items.length > 1 ? text + ' 等 ' + this.total + ' 条' : text
    }
  },
  created() {
    this.startPolling()
  },
  beforeDestroy() {
    this.stopPolling()
  },
  methods: {
    startPolling() {
      this.poll()
      this.timer = setInterval(this.poll, POLL_INTERVAL)
    },
    stopPolling() {
      if (this.timer) {
        clearInterval(this.timer)
        this.timer = null
      }
    },
    /** 定时拉取未读；未登录或页面隐藏时跳过 */
    poll() {
      if (!this.$store.getters.token || document.hidden) {
        return
      }
      getUnreadNotices().then(res => {
        const data = res.data || {}
        this.total = Number(data.total) || 0
        this.items = data.items || []
      }).catch(() => {
        // 轮询失败静默，不打扰用户
      })
    },
    /** 点击提醒：清空未读并跳到第一条对应页面 */
    handleClick() {
      const first = this.items[0]
      const path = first && first.linkPath
      // 先本地清空，避免下一次轮询回来又弹
      this.total = 0
      this.items = []
      markAllNoticesRead().catch(() => {})
      if (path) {
        this.$router.push(path).catch(() => {})
      }
    }
  }
}
</script>

<style scoped>
.notice-pop {
  position: fixed;
  right: 24px;
  bottom: 24px;
  z-index: 2000;
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 260px;
  max-width: 360px;
  padding: 12px 16px;
  background: #fff;
  border-left: 4px solid var(--primary, #409eff);
  border-radius: 8px;
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.16);
  cursor: pointer;
  transition: transform 0.2s, box-shadow 0.2s;
}

.notice-pop:hover {
  transform: translateY(-2px);
  box-shadow: 0 6px 20px rgba(0, 0, 0, 0.2);
}

.notice-pop-icon {
  font-size: 22px;
  color: var(--primary, #409eff);
  flex-shrink: 0;
}

.notice-pop-main {
  flex: 1;
  min-width: 0;
}

.notice-pop-title {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 2px;
}

.notice-pop-desc {
  font-size: 12px;
  color: #909399;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.notice-pop-arrow {
  font-size: 14px;
  color: #c0c4cc;
  flex-shrink: 0;
}

.notice-pop-enter-active,
.notice-pop-leave-active {
  transition: opacity 0.2s, transform 0.2s;
}

.notice-pop-enter,
.notice-pop-leave-to {
  opacity: 0;
  transform: translateY(10px);
}
</style>
