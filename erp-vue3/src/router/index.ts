import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import MainLayout from '@/layout/MainLayout.vue'
import { useAuthStore } from '@/stores/auth'
import { canOpenRoute } from './access'

export interface AppRouteMeta {
  title: string
  group?: string
  subtitle?: string
  moduleKey?: string
  public?: boolean
  permissions?: string[]
  dataOverview?: boolean
}

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/login/LoginView.vue'),
    meta: {
      title: '登录',
      public: true,
    } satisfies AppRouteMeta,
  },
  {
    path: '/',
    component: MainLayout,
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'Dashboard',
        component: () => import('@/views/dashboard/index.vue'),
        meta: {
          title: '首页总览',
          subtitle: '生产规范、任务进度与派发动态总览',
        } satisfies AppRouteMeta,
      },
      {
        path: 'requirements/manage',
        name: 'RequirementsManage',
        component: () => import('@/views/requirements/ManageView.vue'),
        meta: {
          title: '需求管理',
          subtitle: '需求表台账、版本归档与状态追溯',
        } satisfies AppRouteMeta,
      },
      {
        path: 'requirements/mytask',
        name: 'MyTasks',
        component: () => import('@/views/requirements/MyTaskView.vue'),
        meta: {
          title: '我的任务',
          subtitle: '开发工序清单、待分派派人与一级验收工作台',
          moduleKey: 'mytask',
        } satisfies AppRouteMeta,
      },
      {
        path: 'requirements/mysubmit',
        name: 'MySubmissions',
        component: () => import('@/views/requirements/SubmissionView.vue'),
        meta: { title: '我的提交', permissions: ['system:file:req:mysubmit', 'system:file:req:submit'] } satisfies AppRouteMeta,
      },
      {
        path: 'aux/taskdetail',
        name: 'TaskDetail',
        component: () => import('@/views/requirements/TaskDetailView.vue'),
        meta: { title: '任务详情', permissions: ['system:file:task:list'] } satisfies AppRouteMeta,
      },
      {
        path: 'aux/replacereq',
        name: 'ReplaceArchive',
        component: () => import('@/views/requirements/ReplaceArchiveView.vue'),
        meta: { title: '替换归档件', permissions: ['system:file:check:audit'] } satisfies AppRouteMeta,
      },
      {
        path: 'requirements/log',
        name: 'FileBusinessLog',
        component: () => import('@/views/requirements/FileLogView.vue'),
        meta: { title: '文件业务日志', permissions: ['system:file:operlog:list'] } satisfies AppRouteMeta,
      },
      {
        path: 'aux/processdispatch',
        name: 'ProcessDispatch',
        component: () => import('@/views/requirements/ProcessDispatchView.vue'),
        meta: {
          title: '逐工序派发',
          group: '我的任务',
          subtitle: '按生产组与支线逐工序派人、项目归并及无需求表建任务',
          moduleKey: 'process-dispatch',
        } satisfies AppRouteMeta,
      },
      {
        path: 'requirements/dispatch',
        name: 'RequirementsDispatch',
        component: () => import('@/views/requirements/ProcessDispatchView.vue'),
        meta: {
          title: '需求派发',
          group: '派发管理',
          subtitle: '按生产组与支线逐工序派人、项目归并及无需求表建任务',
          moduleKey: 'dispatch',
        } satisfies AppRouteMeta,
      },
      {
        path: 'requirements/dispatch-overview',
        name: 'DispatchOverview',
        component: () => import('@/views/requirements/DispatchOverviewView.vue'),
        meta: {
          title: '所有派发',
          group: '派发管理',
          subtitle: '全局派发记录追踪、签收状态与关闭台账',
          moduleKey: 'dispatch-overview',
          permissions: ['system:file:dispatch:list'],
          dataOverview: true,
        } satisfies AppRouteMeta,
      },
      {
        path: 'requirements/audit',
        name: 'AuditCenter',
        component: () => import('@/views/requirements/AuditCenterView.vue'),
        meta: {
          title: '审批中心',
          subtitle: '需求归档审核、版本变更复核与放行记录',
          moduleKey: 'audit',
          permissions: ['system:file:audit:center', 'system:file:audit:list'],
        } satisfies AppRouteMeta,
      },
      {
        path: 'project',
        name: 'ProjectManage',
        component: () => import('@/views/requirements/ProjectView.vue'),
        meta: {
          title: '项目管理',
          subtitle: '项目编号、卡型规格与关联需求规范管理',
          moduleKey: 'project',
          permissions: ['system:project:list'],
        } satisfies AppRouteMeta,
      },
      {
        path: 'system/user',
        name: 'SystemUser',
        component: () => import('@/views/common/ModulePlaceholder.vue'),
        meta: {
          title: '用户管理',
          group: '系统管理',
          subtitle: '组织成员、部门归属与账号启用状态维护',
          moduleKey: 'system-user',
        } satisfies AppRouteMeta,
      },
      {
        path: 'system/role',
        name: 'SystemRole',
        component: () => import('@/views/common/ModulePlaceholder.vue'),
        meta: {
          title: '角色管理',
          group: '系统管理',
          subtitle: '菜单功能权限与生产组数据范围配置',
          moduleKey: 'system-role',
        } satisfies AppRouteMeta,
      },
    ],
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/dashboard',
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 }),
})

router.beforeEach(async (to) => {
  const authStore = useAuthStore()
  const isPublic = Boolean(to.meta?.public)

  if (!authStore.isAuthenticated) {
    if (isPublic) return true
    return {
      path: '/login',
      query: to.fullPath && to.fullPath !== '/dashboard' ? { redirect: to.fullPath } : undefined,
    }
  }

  if (to.path === '/login') {
    return '/dashboard'
  }

  if (!authStore.sessionLoaded) {
    try {
      await authStore.initSession()
    } catch {
      authStore.clearSession()
      return {
        path: '/login',
        query: { redirect: to.fullPath },
      }
    }
  }

  if (!canOpenRoute(to.meta, authStore)) return '/dashboard'
  return true
})

router.afterEach((to) => {
  const pageTitle = to.meta?.title as string | undefined
  document.title = pageTitle ? `${pageTitle} · 生产规范星图` : '生产规范星图'
})

export default router
