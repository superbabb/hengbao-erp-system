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

    </el-card>

    <!--
      流程发起（2026-09-24）：**整行入口**，位于欢迎横幅与快捷入口之间。
      权限：「我的提交」页那个「流程发起」按钮用的是同一个 perms，
            没有 req:submit 的角色（审核 / 开发 / 组长 / 数据组）看不到这一条。
      落点：独立页面 /reqlaunch（组件 views/fileversion/mysubmit/launch.vue）。
    -->
    <el-card v-hasPermi="['system:file:req:submit']" class="launch-bar" shadow="hover"
      @click.native="goLaunch">
      <div class="launch-bar-inner">
        <i class="el-icon-upload2 launch-bar-icon"></i>
        <div class="launch-bar-main">
          <div class="launch-bar-name">流程发起</div>
          <div class="launch-bar-desc">提交需求文件，直接进入审核</div>
        </div>
        <i class="el-icon-arrow-right launch-bar-arrow"></i>
      </div>
    </el-card>

    <!--
      快捷入口：按登录角色渲染。
      数量来自 /system/file/home/summary，
    -->
    <template v-if="entries.length">
      <h3 class="section-title">快捷入口</h3>
      <el-row v-loading="loading" :gutter="16">
        <el-col v-for="item in entries" :key="item.key" :xs="24" :sm="12" :md="8">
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
      if (h < 6) return "晚上好";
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
      // S9-a（2026-09-22）：开发 / 派发 / 组长 / 数据组这几个**新身份**的卡片。
      // 有身份卡就只显示身份卡 —— 原 submitter / auditor 两类角色的行为完全不变
      // （管理员仍然归 auditor，走下面那条分支）。
      const identityCards = this.buildIdentityEntries(s);
      if (identityCards.length) {
        return identityCards;
      }
      if (s.role === "submitter") {
        const d = s.submitter || {};
        return [
          {
            key: "auditing", name: "审核中", count: this.num(d.auditing),
            desc: "正在审核流程中", icon: "el-icon-time",
            path: "/mysubmit", query: { status: "auditing" }
          },
          {
            key: "rejected", name: "已驳回", count: this.num(d.rejected),
            desc: "需修改后重新提交", icon: "el-icon-warning-outline",
            path: "/mysubmit", query: { status: "20" }
          },
          {
            key: "archived", name: "已归档", count: this.num(d.archived),
            desc: "审核通过 / 已归档 / 开发中", icon: "el-icon-folder-checked",
            path: "/mysubmit", query: { status: "archived" }
          }
        ];
      }
      if (s.role === "auditor") {
        const d = s.auditor || {};
        return [
          {
            key: "pending", name: "待审核", count: this.num(d.pending),
            desc: "等待审核处理", icon: "el-icon-s-check",
            path: "/auditcenter", query: { tab: "pending" }
          },
          {
            key: "toAssign", name: "待派发", count: this.num(d.toAssign),
            desc: "已归档，待派发开发", icon: "el-icon-s-promotion",
            path: "/auditcenter", query: { tab: "toAssign" }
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
    /**
     * S9-a（2026-09-22）：按后端给的 identities / counts 生成身份卡。
     * <p>
     * 跳转落点统一是「我的任务」页的对应页签 —— 与审核卡跳 auditcenter + tab 同构。
     * 所以「我的任务」页是**落地页**，不再是入口，不在此次删除范围内。
     */
    buildIdentityEntries(s) {
      const ids = s.identities || [];
      const c = s.counts || {};
      // 1137「我的任务」当前是**一级菜单**（parent_id=0，path=mytask）→ 路由就是 /mytask。
      const M = "/mytask";
      const devCards = [
        { k: "todo", n: "待完成", d: "派给我、还没提交的工序", i: "el-icon-edit-outline", q: { tab: "0" } },
        { k: "toVerify", n: "待验收", d: "我提交后等待验收", i: "el-icon-time", q: { tab: "1" } }
      ];
      const dispatchCards = [
        // 待验收（2026-09-28 新增）：派发人员最常用的入口，放最前面
        // 2026-10-15：数量改为与页签**实际行数**同源（系统线数工序行、工业化线数任务行）——
        // 所以描述不再写「工序」，避免与实际显示对不上。
        { k: "toVerify", n: "待我验收", d: "组内提交、还没验收的", i: "el-icon-s-check", q: { tab: "verify" } },
        { k: "toAssign", n: "待分派", d: "已派到本组、还没派发", i: "el-icon-s-promotion", q: { tab: "pendingAssign" } },
      ];
      const defs = {
        devSystem: devCards,
        devIndustrial: devCards,
        dispatchSystem: dispatchCards,
        dispatchIndustrial: dispatchCards,
        // 数据组（2026-09-29 接上真实数字）：跳转目标改成数据组自己的两个页签 ——
        // 数据组走的是「工序版」的 dataTodo / dataDone，而不是开发人员的 '0' / '2'。
        data: [
          { k: "toReceive", n: "待完成", d: "派到数据组、还没做完的工序", i: "el-icon-download", p: "/mytask", q: { tab: "dataTodo" } },
          { k: "received", n: "已完成", d: "数据组已做完的工序", i: "el-icon-folder-checked", p: "/mytask", q: { tab: "dataDone" } }
        ]
      };
      const out = [];
      ids.forEach(id => {
        const group = c[id] || {};
        (defs[id] || []).forEach(t => {
          out.push({
            key: id + ":" + t.k,
            name: t.n,
            count: this.num(group[t.k]),
            desc: t.d,
            icon: t.i,
            path: t.p || (t.q ? M : null),
            query: t.q || {}
          });
        });
      });
      return out;
    },
    go(item) {
      if (!item.path) {
        this.$modal.msg(item.name + "功能尚未开放，请等待后续版本");
        return;
      }
      this.$router.push({ path: item.path, query: item.query || {} }).catch(() => {});
    },
    /**
     * 流程发起悬浮入口（2026-09-24）。
     */
    goLaunch() {
      this.$router.push("/reqlaunch").catch(() => {});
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
    background: #004DA3;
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
    color: #004DA3;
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
    color: #004DA3;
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

  /* 流程发起：整行入口（欢迎横幅与快捷入口之间） */
  .launch-bar {
    border-radius: 10px;
    margin-bottom: 20px;
    cursor: pointer;
    transition: transform 0.2s, box-shadow 0.2s;
    /* 左侧强调色，和右侧的入口卡片区分开 */
    border-left: 4px solid #004DA3;

    &:hover {
      transform: translateY(-3px);
    }
  }

  .launch-bar-inner {
    display: flex;
    align-items: center;
    gap: 16px;
  }

  .launch-bar-icon {
    font-size: 28px;
    color: #004DA3;
    flex-shrink: 0;
  }

  .launch-bar-main {
    flex: 1;
    min-width: 0;
  }

  .launch-bar-name {
    font-size: 15px;
    font-weight: 600;
    color: #303133;
    margin-bottom: 4px;
  }

  .launch-bar-desc {
    font-size: 12px;
    color: #909399;
  }

  .launch-bar-arrow {
    font-size: 18px;
    color: #c0c4cc;
    flex-shrink: 0;
  }
}
</style>
