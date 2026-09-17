 /**
 * v-hasPermi 操作权限处理
 * Copyright (c) 2019 ruoyi
 *
 * ⚠ 2026-09-17 修复（原实现有缺陷）：
 *
 * 原实现只在 `inserted` 里判断，且无权限时用 `el.parentNode.removeChild(el)`
 * **物理删除 DOM**。问题在于 permissions 是**异步加载**的（登录后由 getInfo 拉取
 * 再写入 vuex），首次 inserted 时可能还没到齐 —— 于是元素被删掉，
 * 但 **Vue 的 vnode 树仍以为它在**。之后 diff 到同一位置会复用那个 vnode，
 * 既不重新 insert、指令也不再执行，元素就**永久消失**了。
 * 表现出来就是「某些按钮时有时无」，且与操作顺序有关（先访问哪个 Tab）。
 *
 * 现在：
 *   1. 不再删 DOM，改用 `display: none` —— 视觉上一致（不占位），
 *      但元素仍在 Vue 的掌控之内；
 *   2. 补 `update` 钩子，权限到位后下一次渲染就能把按钮显示出来。
 *
 * 两者缺一不可：只加 update 不够，因为被 removeChild 删掉的元素
 * 已经脱离 Vue 的掌控，update 不会再作用到它。
 */

import store from '@/store'

function checkPermi(el, binding) {
  const { value } = binding
  const all_permission = '*:*:*'
  const permissions = (store.getters && store.getters.permissions) || []

  if (!(value && value instanceof Array && value.length > 0)) {
    throw new Error('请设置操作权限标签值')
  }

  const hasPermissions = permissions.some(permission => {
    return all_permission === permission || value.includes(permission)
  })

  el.style.display = hasPermissions ? '' : 'none'
}

export default {
  inserted(el, binding) {
    checkPermi(el, binding)
  },
  update(el, binding) {
    checkPermi(el, binding)
  }
}
