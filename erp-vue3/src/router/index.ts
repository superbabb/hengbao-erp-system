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
  requiredPermissions?: string[]
  dataOverview?: boolean
}

const legacyPaths = [
  'manage',
  'mysubmit',
  'mytask',
  'dispatch',
  'dispatch-overview',
  'audit',
  'log',
]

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
        path: 'manage',
        name: 'RequirementsManage',
        component: () => import('@/views/requirements/ManageView.vue'),
        meta: {
          title: '需求管理',
          subtitle: '需求表台账、版本归档与状态追溯',
        } satisfies AppRouteMeta,
      },
      {
        path: 'mytask',
        name: 'MyTasks',
        component: () => import('@/views/requirements/MyTaskView.vue'),
        meta: {
          title: '我的任务',
          subtitle: '开发工序清单、待分派派人与一级验收工作台',
          moduleKey: 'mytask',
        } satisfies AppRouteMeta,
      },
      {
        path: 'mysubmit',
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
        meta: { title: '替换归档件', requiredPermissions: ['system:file:check:audit', 'system:file:list'] } satisfies AppRouteMeta,
      },
      {
        path: 'log',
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
        path: 'dispatch',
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
        path: 'dispatch-overview',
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
        path: 'audit',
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
        path: 'aux/assignpublish',
        name: 'AssignPublish',
        component: () => import('@/views/requirements/AssignPublishView.vue'),
        meta: {
          title: '单派单与组合派发',
          group: '审批中心',
          subtitle: '按数据组、系统组与工业化组合统一下发',
          permissions: ['system:file:check:audit'],
        } satisfies AppRouteMeta,
      },
      {
        path: 'system/user',
        name: 'SystemUser',
        component: () => import('@/views/system/UserManageView.vue'),
        meta: {
          title: '用户管理',
          group: '系统管理',
          subtitle: '系统账号维护、状态控制与角色分配',
          moduleKey: 'system-user',
          permissions: ['system:user:list'],
        } satisfies AppRouteMeta,
      },
      {
        path: 'system/role',
        name: 'SystemRole',
        component: () => import('@/views/system/RoleManageView.vue'),
        meta: {
          title: '角色管理',
          group: '系统管理',
          subtitle: '角色权限字符维护、权限码核对与成员管理',
          moduleKey: 'system-role',
          permissions: ['system:role:list'],
        } satisfies AppRouteMeta,
      },
    ],
  },
  ...legacyPaths.map((path) => ({
    path: `/requirements/${path}`,
    redirect: `/${path}`,
  })),
  {
    path: '/assignpublish',
    redirect: '/aux/assignpublish',
  },
  {
    path: '/403',
    name: 'Forbidden',
    component: () => import('@/views/common/RouteResultView.vue'),
    props: { status: '403' },
    meta: { title: '无权访问', public: true } satisfies AppRouteMeta,
  },
  {
    path: '/404',
    name: 'NotFound',
    component: () => import('@/views/common/RouteResultView.vue'),
    props: { status: '404' },
    meta: { title: '页面不存在', public: true } satisfies AppRouteMeta,
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/404',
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
  if (isPublic) return to.path === '/login' && authStore.isAuthenticated ? '/dashboard' : true

  if (!authStore.isAuthenticated) {
    return {
      path: '/login',
      query: to.fullPath && to.fullPath !== '/dashboard' ? { redirect: to.fullPath } : undefined,
    }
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

  if (!canOpenRoute(to.meta, authStore)) return '/403'
  return true
})

router.afterEach((to) => {
  const pageTitle = to.meta?.title as string | undefined
  document.title = pageTitle ? `${pageTitle} · 生产规范星图` : '生产规范星图'
})

export default router
