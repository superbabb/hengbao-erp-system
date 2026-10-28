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
      流程发起入口（整行），位于欢迎横幅与快捷入口之间。
      权限：system:file:req:submit；落点独立页面 /aux/reqlaunch。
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
    /** 当前登录人的角色标识（同步，来自 Vuex） */
    roleKeys() {
      return this.$store.getters.roles || [];
    },
    isAdminUser() {
      return this.roleKeys.indexOf("admin") >= 0;
    },
    /**
     * 身份列表，与后端 resolveIdentities 同口径：按角色标识精确匹配。
     * 不用 checkRole —— 它对超管恒为 true，而后端 SecurityUtils.hasRole 不例外。
     */
    identities() {
      const dict = [
        ["system", "devSystem"],
        ["industrial", "devIndustrial"],
        ["data", "data"],
        ["system_leader", "dispatchSystem"],
        ["industrial_leader", "dispatchIndustrial"]
      ];
      return dict.filter(pair => this.roleKeys.indexOf(pair[0]) >= 0).map(pair => pair[1]);
    },
    /**
     * 首页视角，与后端 resolveHomeRole 同口径：
     * 超管 → 审核；开发类角色 → 开发；audit → 审核；商务/技术 → 提交。
     */
    homeRole() {
      if (this.isAdminUser) return "auditor";
      if (["develop", "system", "industrial", "data"].some(r => this.roleKeys.indexOf(r) >= 0)) {
        return "developer";
      }
      if (this.roleKeys.indexOf("audit") >= 0) return "auditor";
      if (["bussiness", "tech"].some(r => this.roleKeys.indexOf(r) >= 0)) return "submitter";
      return "none";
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
     * 快捷入口卡片：结构由角色同步算出，只有数字来自接口。
     */
    entries() {
      const s = this.summary || {};
      const identityCards = this.buildIdentityEntries(s);
      if (identityCards.length) {
        return identityCards;
      }
      if (this.homeRole === "submitter") {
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
      if (this.homeRole === "auditor") {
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
          },
          {
            key: "toInvalid", name: "作废审核", count: this.num(d.toInvalid),
            desc: "待处理作废申请", icon: "el-icon-document-delete",
            path: "/auditcenter", query: { tab: "invalid" }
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
     * 按身份列表和接口返回的计数生成身份卡。跳转落点统一是「我的任务」页的对应页签。
     */
    buildIdentityEntries(s) {
      const ids = this.identities;
      const c = s.counts || {};
      const M = "/mytask";
      const devCards = [
        { k: "todo", n: "待完成", d: "派给我、还没提交的工序", i: "el-icon-edit-outline", q: { tab: "0" } },
        { k: "toVerify", n: "待验收", d: "我提交后等待验收", i: "el-icon-time", q: { tab: "1" } }
      ];
      const dispatchCards = [
        // 待我验收：数量与页签实际行数同源（系统线数工序行、工业化线数任务行）
        { k: "toVerify", n: "待我验收", d: "组内提交、还没验收的", i: "el-icon-s-check", q: { tab: "verify" } },
        { k: "toAssign", n: "待分派", d: "已派到本组、还没派发", i: "el-icon-s-promotion", q: { tab: "pendingAssign" } },
      ];
      const defs = {
        devSystem: devCards,
        devIndustrial: devCards,
        dispatchSystem: dispatchCards,
        dispatchIndustrial: dispatchCards,
        // 数据组跳转到自己的两个页签（dataTodo / dataDone），不是开发人员的 '0' / '2'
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
     * 流程发起悬浮入口。
     */
    goLaunch() {
      this.$router.push("/aux/reqlaunch").catch(() => {});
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
    background: var(--primary);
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
    color: var(--primary);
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
    color: var(--primary);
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
    border-left: 4px solid var(--primary);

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
    color: var(--primary);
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
