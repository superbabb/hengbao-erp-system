<template>
  <div class="app-container home">
    <!-- 欢迎横幅 -->
    <el-card class="welcome-card" shadow="never">
      <div class="welcome">
        <el-avatar :size="64" class="welcome-avatar">{{ avatarText }}</el-avatar>
        <div class="welcome-text">
          <h2 class="welcome-title">{{ greeting }}，{{ nickname }}</h2>
          <p class="welcome-desc">欢迎使用本系统，请从下方快捷入口开始工作。</p>
        </div>
      </div>
    </el-card>

    <!-- 快捷入口 -->
    <h3 class="section-title">快捷入口</h3>
    <el-row :gutter="16">
      <el-col v-for="item in entries" :key="item.path" :xs="24" :sm="12" :md="8">
        <el-card class="entry-card" shadow="hover" @click.native="go(item.path)">
          <i :class="['entry-icon', item.icon]"></i>
          <div class="entry-name">{{ item.name }}</div>
          <div class="entry-desc">{{ item.desc }}</div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 系统信息 -->
    <el-card class="info-card" shadow="never">
      <h3 class="section-title">关于系统</h3>
      <el-descriptions :column="1" size="medium">
        <el-descriptions-item label="系统名称">生产规范管理系统</el-descriptions-item>
        <el-descriptions-item label="系统版本"></el-descriptions-item>
        <el-descriptions-item label="当前身份">{{ roleText }}</el-descriptions-item>
      </el-descriptions>
    </el-card>
  </div>
</template>

<script>
export default {
  name: "Index",
  data() {
    return {
      nickname: "",
      roleText: "账号登录用户",
      entries: [
        {
          name: "项目管理",
          desc: "文件下载、目录管理与多版本控制",
          icon: "el-icon-folder-opened",
          path: "/fileversion/manage"
        },
        {
          name: "模板文件",
          desc: "公共模板文件",
          icon: "el-icon-document",
          path: "/templete/file"
        },
        {
          name: "模板标签",
          desc: "维护模板文件的分类标签",
          icon: "el-icon-collection-tag",
          path: "/templete/templete/tag"
        }
      ]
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
    }
  },
  created() {
    const user = this.$store.state.user || {};
    this.nickname = user.nickName || user.name || user.username || "";
    const roles = this.$store.getters.roles || [];
    const nameMap = {
      admin: "超级管理员",
      ghost: "普通用户",
      bussiness: "商务用户",
      tech: "技术用户",
      develop: "开发用户"
    };
    if (roles.length > 0) {
      this.roleText = roles.map(r => nameMap[r] || r).join("、");
    }
  },
  methods: {
    go(path) {
      this.$router.push({ path }).catch(() => {})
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
    margin-bottom: 8px;

    &:hover {
      transform: translateY(-3px);
    }
  }

  .entry-icon {
    font-size: 34px;
    color: #4f6ef7;
    display: block;
    margin-bottom: 10px;
  }

  .entry-name {
    font-size: 16px;
    font-weight: 600;
    margin-bottom: 6px;
    color: #303133;
  }

  .entry-desc {
    font-size: 13px;
    color: #909399;
    line-height: 1.5;
  }

  .info-card {
    border-radius: 10px;
    margin-top: 20px;
  }
}
</style>
