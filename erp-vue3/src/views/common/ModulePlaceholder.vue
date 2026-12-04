<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  FileSpreadsheet,
  FolderKanban,
  Layers,
  ListTodo,
  Send,
  Settings,
  ShieldCheck,
  Users,
} from 'lucide-vue-next'
import { NButton, NTag } from 'naive-ui'

const route = useRoute()
const router = useRouter()

interface ModulePreset {
  badge: string
  icon: typeof Layers
  highlights: string[]
}

const PRESETS: Record<string, ModulePreset> = {
  mytask: {
    badge: '个人任务工作区',
    icon: ListTodo,
    highlights: ['待编制与待修订任务队列', '按紧急节点优先级排序', '一键直达关联需求表详情'],
  },
  dispatch: {
    badge: '派发协同 · 需求派发',
    icon: Send,
    highlights: ['按生产组勾选多份待派发规范', '统一绑定最新归档版本', '支持一次派发多个需求表'],
  },
  'dispatch-overview': {
    badge: '派发协同 · 全局台账',
    icon: Layers,
    highlights: ['全量派发记录状态总览', '签收进度与关闭线追踪', '替换归档件自动重绑版本'],
  },
  audit: {
    badge: '审批放行中心',
    icon: ShieldCheck,
    highlights: ['规范变更差异对照审核', '审批通过自动生成归档版本', '驳回原因单行精简反馈'],
  },
  project: {
    badge: '项目与卡型目录',
    icon: FolderKanban,
    highlights: ['卡基项目编号全周期索引', '关联客户与芯片规格参数', '项目维度聚合需求版本'],
  },
  'system-user': {
    badge: '系统管理 · 成员权限',
    icon: Users,
    highlights: ['部门与生产组组织架构同步', '账号状态与角色快速绑定', '支持按组别筛选成员'],
  },
  'system-role': {
    badge: '系统管理 · 角色策略',
    icon: Settings,
    highlights: ['菜单与按钮级权限矩阵配置', '数据范围按生产组隔离控制', '角色变更实时生效'],
  },
}

const pageTitle = computed(() => (route.meta?.title as string) || '功能模块')
const pageSubtitle = computed(
  () => (route.meta?.subtitle as string) || '该业务模块已完成路由与 Aura Light 视觉框架接入',
)
const preset = computed(() => {
  const key = (route.meta?.moduleKey as string) || ''
  return (
    PRESETS[key] ?? {
      badge: '业务模块预留壳',
      icon: Layers,
      highlights: ['Aura Light 悬浮卡片容器就绪', '已接入统一导航与页面过渡动画', '等待业务接口迁移接入'],
    }
  )
})
</script>

<template>
  <div class="mx-auto max-w-[920px] py-4">
    <section class="aura-card p-8">
      <div class="flex flex-col gap-6 sm:flex-row sm:items-start sm:justify-between">
        <div class="space-y-3">
          <n-tag size="small" :bordered="false" type="primary">{{ preset.badge }}</n-tag>
          <h2 class="text-[22px] font-semibold tracking-tight text-[var(--text-primary)]">
            {{ pageTitle }}
          </h2>
          <p class="max-w-[560px] text-[13.5px] leading-relaxed text-[var(--text-secondary)]">
            {{ pageSubtitle }}
          </p>
        </div>

        <div
          class="flex h-12 w-12 shrink-0 items-center justify-center rounded-[12px] bg-[var(--brand-tint-bg)] text-[var(--brand-primary)]"
        >
          <component :is="preset.icon" :size="24" />
        </div>
      </div>

      <div class="mt-6 grid grid-cols-1 gap-3 sm:grid-cols-3">
        <div
          v-for="item in preset.highlights"
          :key="item"
          class="rounded-[10px] border border-[var(--border-hairline)] bg-[var(--card-subtle-bg)] px-4 py-3 text-[12.5px] text-[var(--text-secondary)]"
        >
          {{ item }}
        </div>
      </div>

      <div class="mt-7 flex flex-wrap items-center gap-3 border-t border-[var(--border-hairline)] pt-5">
        <n-button secondary type="primary" @click="router.push('/dashboard')">
          返回首页总览
        </n-button>
        <n-button type="primary" @click="router.push('/requirements/manage')">
          <template #icon>
            <FileSpreadsheet :size="15" />
          </template>
          预览需求管理台账
        </n-button>
      </div>
    </section>
  </div>
</template>
