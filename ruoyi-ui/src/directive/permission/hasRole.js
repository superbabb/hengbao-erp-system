 /**
 * v-hasRole 角色权限处理
 * Copyright (c) 2019 ruoyi
 *
 * ⚠ 2026-09-17 修复（与 hasPermi.js 同一缺陷，一并处理）：
 * 原实现只用 `inserted` + `removeChild`，而 roles 是异步加载的，
 * 首次渲染时可能还没到齐 —— 元素被删后脱离 Vue 掌控，永久不再出现。
 * 详见 hasPermi.js 顶部的说明。
 *
 * 顺带补了 `roles` 的空值兜底：原实现直接 `roles.some(...)`，
 * roles 为 undefined 时会抛 TypeError 而不是安静地隐藏元素。
 */

import store from '@/store'

function checkRole(el, binding) {
  const { value } = binding
  const super_admin = 'admin'
  const roles = (store.getters && store.getters.roles) || []

  if (!(value && value instanceof Array && value.length > 0)) {
    throw new Error('请设置角色权限标签值')
  }

  const hasRole = roles.some(role => {
    return super_admin === role || value.includes(role)
  })

  el.style.display = hasRole ? '' : 'none'
}

export default {
  inserted(el, binding) {
    checkRole(el, binding)
  },
  update(el, binding) {
    checkRole(el, binding)
  }
}
