<template>
  <div class="app-container home">
    <!-- 欢迎横幅 -->
    <el-card class="welcome-card" shadow="never">
      <div class="welcome">
        <el-avatar :size="64" class="welcome-avatar">{{ avatarText }}</el-avatar>
        <div class="welcome-text">
          <h2 class="welcome-title">{{ greeting }}，{{ nickname }}</h2>
          <p class="welcome-desc">{{ welcomeDesc }}</p>
        </div>
      </div>
    </el-card>

    <!--
      快捷入口：按登录角色渲染。
      数量来自 /system/file/home/summary（后端按角色下发该视角需要的一组），
      数据范围也在后端锁死 —— 提交方只能统计本人上传的需求。
    -->
    <template v-if="entries.length">
      <h3 class="section-title">快捷入口</h3>
      <el-row v-loading="loading" :gutter="16">
        <el-col v-for="item in entries" :key="item.key" :xs="24" :sm="12" :md="6">
          <el-card :class="['entry-card', { 'is-pending': item.disabled }]" shadow="hover"
            @click.native="go(item)">
            <i :class="['entry-icon', item.icon]"></i>
            <div class="entry-name">{{ item.name }}</div>
            <div class="entry-count">{{ item.count }}</div>
            <div class="entry-desc">{{ item.desc }}</div>
          </el-card>
        </el-col>
      </el-row>
    </template>

    <!-- 系统信息 -->
    <el-card class="info-card" shadow="never">
      <h3 class="section-title">关于系统</h3>
      <el-descriptions :column="1" size="medium">
        <el-descriptions-item label="系统名称">生产规范管理系统</el-descriptions-item>
        <el-descriptions-item label="系统版本">{{ version }}</el-descriptions-item>
        <el-descriptions-item label="当前身份">{{ roleText }}</el-descriptions-item>
      </el-descriptions>
    </el-card>
  </div>
</template>

<script>
import { getHomeSummary } from '@/api/fileversion/home'

/** 与 ruoyi-admin 的 application.yml（ruoyi.version）保持一致 */
const APP_VERSION = '3.9.1'

export default {
  name: "Index",
  data() {
    return {
      version: APP_VERSION,
      loading: false,
      nickname: "",
      roleText: "账号登录用户",
      // 后端返回的角色视角：none / submitter / auditor / developer
      summary: { role: "none" },
      roleNameMap: {
        admin: "超级管理员",
        ghost: "普通用户",
        bussiness: "商务用户",
        tech: "技术用户",
        develop: "开发用户",
        audit: "审核用户",
        system: "系统组",
        industrial: "工业化组"
      }
    };
  },
  computed: {
    avatarText() {
      const name = this.nickname || "用";
      return name.length > 0 ? name.charAt(0) : "用";
    },
    greeting() {
      const h = new Date().getHours();
      if (h < 6) return "夜深了";
      if (h < 12) return "早上好";
      if (h < 14) return "中午好";
      if (h < 18) return "下午好";
      return "晚上好";
    },
    welcomeDesc() {
      return this.entries.length
        ? "欢迎使用本系统，请从下方快捷入口查看您关注的事项。"
        : "欢迎使用本系统。";
    },
    /**
     * 按角色生成快捷入口卡片。
     *
     * 「已归档」对提交方是一个**合并口径**（30 审核通过 + 40 已归档 + 50 开发中）——
     * 这三者对提需求的人没有区别，所以合并成一个数字、一并入口。
     */
    entries() {
      const s = this.summary || {};
      if (s.role === "submitter") {
        const d = s.submitter || {};
        return [
          {
            key: "auditing", name: "审核中", count: this.num(d.auditing),
            desc: "正在审核流程中", icon: "el-icon-time",
            path: "/fileversion/mysubmit", query: { status: "auditing" }
          },
          {
            key: "rejected", name: "已驳回", count: this.num(d.rejected),
            desc: "需修改后重新提交", icon: "el-icon-warning-outline",
            path: "/fileversion/mysubmit", query: { status: "20" }
          },
          {
            key: "archived", name: "已归档", count: this.num(d.archived),
            desc: "审核通过 / 已归档 / 开发中", icon: "el-icon-folder-checked",
            path: "/fileversion/mysubmit", query: { status: "archived" }
          },
          {
            key: "finished", name: "已完成", count: this.num(d.finished),
            desc: "开发已完成", icon: "el-icon-circle-check",
            path: "/fileversion/mysubmit", query: { status: "60" }
          }
        ];
      }
      if (s.role === "auditor") {
        const d = s.auditor || {};
        return [
          {
            key: "pending", name: "待审核", count: this.num(d.pending),
            desc: "等待审核处理", icon: "el-icon-s-check",
            path: "/fileversion/auditcenter", query: { tab: "pending" }
          },
          {
            key: "toArchive", name: "待归档", count: this.num(d.toArchive),
            desc: "审核已通过，待归档入库", icon: "el-icon-folder-add",
            path: "/fileversion/auditcenter", query: { tab: "toArchive" }
          },
          {
            key: "toAssign", name: "待派发", count: this.num(d.toAssign),
            desc: "已归档，待派发开发", icon: "el-icon-s-promotion",
            path: "/fileversion/auditcenter", query: { tab: "toAssign" }
          }
        ];
      }
      if (s.role === "developer") {
        /*
         * 开发视角的两个入口对应的功能尚未开发：
         *   待派发 —— 组内派人（T24 已有后端，但「谁是组长」的组别机制未建，先不动）
         *   待完成 —— 我的任务页（T14）
         * 这里只渲染占位卡片，不做数量统计、不给跳转，
         * 路由规划已写入 doc/上传审核与任务流转-实施方案.md 的 T31，避免后续开发不一致。
         */
        return [
          {
            key: "devAssign", name: "待派发", count: "--", disabled: true,
            desc: "功能开发中", icon: "el-icon-s-promotion", path: null
          },
          {
            key: "devFinish", name: "待完成", count: "--", disabled: true,
            desc: "功能开发中", icon: "el-icon-edit-outline", path: null
          }
        ];
      }
      return [];
    }
  },
  created() {
    const user = this.$store.state.user || {};
    this.nickname = user.nickName || user.name || user.username || "";
    const roles = this.$store.getters.roles || [];
    if (roles.length > 0) {
      this.roleText = roles.map(r => this.roleNameMap[r] || r).join("、");
    }
    this.loadSummary();
  },
  methods: {
    loadSummary() {
      this.loading = true;
      getHomeSummary().then(res => {
        this.summary = res.data || { role: "none" };
      }).catch(() => {
        // 查不到就当没有入口，不影响首页其余内容
        this.summary = { role: "none" };
      }).finally(() => {
        this.loading = false;
      });
    },
    /** 数量兜底：后端 sum 在无数据时已转 0，这里再防一手 null / NaN */
    num(v) {
      const n = Number(v);
      return Number.isFinite(n) ? n : 0;
    },
    go(item) {
      if (!item.path) {
        this.$modal.msgInfo(item.name + "功能尚未开放，请等待后续版本");
        return;
      }
      this.$router.push({ path: item.path, query: item.query || {} }).catch(() => {});
    }
  }
};
</script>

<style scoped lang="scss">
.home {
  font-size: 14px;
  color: #333;

  .welcome-card {
    border-radius: 10px;
    margin-bottom: 20px;
  }

  .welcome {
    display: flex;
    align-items: center;
    gap: 20px;
  }

  .welcome-avatar {
    background: #4f6ef7;
    font-size: 26px;
    flex-shrink: 0;
  }

  .welcome-title {
    margin: 0 0 8px 0;
    font-size: 22px;
    color: #303133;
  }

  .welcome-desc {
    margin: 0;
    font-size: 14px;
    color: #909399;
  }

  .section-title {
    margin: 20px 0 12px 0;
    font-size: 16px;
    font-weight: 600;
    color: #303133;
  }

  .entry-card {
    border-radius: 10px;
    cursor: pointer;
    transition: transform 0.2s, box-shadow 0.2s;
    margin-bottom: 16px;
    text-align: left;

    &:hover {
      transform: translateY(-3px);
    }

    /* 未开放的入口：弱化但仍可见，让人知道后面会有 */
    &.is-pending {
      cursor: not-allowed;
      background: #fafafa;

      &:hover {
        transform: none;
      }

      .entry-count,
      .entry-icon {
        color: #c0c4cc;
      }
    }
  }

  .entry-icon {
    font-size: 30px;
    color: #4f6ef7;
    display: block;
    margin-bottom: 8px;
  }

  .entry-name {
    font-size: 15px;
    font-weight: 600;
    margin-bottom: 4px;
    color: #303133;
  }

  /* 数量：这一区的主信息，给足视觉权重 */
  .entry-count {
    font-size: 30px;
    font-weight: 700;
    line-height: 1.2;
    color: #4f6ef7;
    margin-bottom: 4px;
  }

  .entry-desc {
    font-size: 12px;
    color: #909399;
    line-height: 1.5;
  }

  .info-card {
    border-radius: 10px;
    margin-top: 20px;
  }
}
</style>
