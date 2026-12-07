import type { RouteMeta } from 'vue-router'
import type { useAuthStore } from '@/stores/auth'

type Auth = ReturnType<typeof useAuthStore>

export function canSeeDataOverview(auth: Auth): boolean {
  return auth.hasPermission('system:file:task:list') && auth.roles.some((role) => ['admin', 'data', 'data_leader'].includes(role))
}

export function canOpenRoute(meta: RouteMeta, auth: Auth): boolean {
  const required = meta.requiredPermissions as string[] | undefined
  if (required && !required.every(auth.hasPermission)) return false
  const permissions = meta.permissions as string[] | undefined
  return !permissions?.length || permissions.some(auth.hasPermission)
    || (meta.dataOverview === true && canSeeDataOverview(auth))
}
