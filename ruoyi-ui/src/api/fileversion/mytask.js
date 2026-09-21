import request from '@/utils/request'

// 「我的任务」：当前登录用户的过程清单（含需求展示信息）。
// status：过程状态筛选，0 未开始 / 1 待验收 / 2 已完成；不传则返回全部。
// 数据范围由后端锁死在本人，前端传什么都不影响。
// 调试日志（2026-09-20）：这些 [API] 行用来区分「请求根本没发出去」与「发了但失败」。
// 排查结束后正文检索 "[API]" 即可定位并删除。
export function listMyTasks(status) {
  console.log('[API] → GET /system/file/req/myTasks  status=' + status)
  return request({
    url: '/system/file/req/myTasks',
    method: 'get',
    params: { status: status }
  }).then(res => {
    console.log('[API] ← /system/file/req/myTasks  ' + ((res.data || []).length) + ' 条')
    return res
  }, err => {
    console.warn('[API] ✗ /system/file/req/myTasks', err)
    throw err
  })
}

// 开发人员标记过程完成（提交验收）。
// 完成后状态为「待验收」，不代表流程结束 —— 还要派发人员验收。
// formData：processId / remark / file（需附件的过程必传）
export function completeProcess(formData) {
  console.log('[API] → POST /system/file/req/process/complete  processId='
    + (formData && formData.get && formData.get('processId'))
    + ' file=' + (formData && formData.get && formData.get('file') ? formData.get('file').name : '(无)'))
  return request({
    url: '/system/file/req/process/complete',
    method: 'post',
    data: formData,
    headers: {
      // 显式置 undefined，交给浏览器带上 multipart boundary
      'Content-Type': undefined
    }
  }).then(res => {
    console.log('[API] ← /system/file/req/process/complete', res)
    return res
  }, err => {
    console.warn('[API] ✗ /system/file/req/process/complete', err)
    throw err
  })
}

// ── T27 层层验收（2026-09-20）──────────────────────────────
//
// 验收是两级的：
//   1. 组派发人员验收**过程**（开发人员提交后）
//   2. 该线过程全部验收完毕后，开发组派发组长验收**整条线**
//   两者都通过且所有已派组都做完 → 需求 50 → 60

// 我作为派发人员的待办：{pendingAssign, pendingSubAssign, processes, lines}
//   pendingAssign    —— 叶子组派发人员：**待派人**（本组已派到、还没派人）
//   processes        —— 叶子组派发人员：待验收的过程
//   pendingSubAssign —— 开发组派发组长：待分派（审核已派到开发组、未分到子组）
//   lines            —— 开发组派发组长：待验收的**整条线**
// 按当前登录用户实际持有的角色返回，不是派发人员则四者皆空。
// 派发人员的全部操作都在「我的任务」页完成（需求中心将只对审核开放）。
export function myDispatcherTasks() {
  console.log('[API] → GET /system/file/req/dispatcher/tasks')
  return request({
    url: '/system/file/req/dispatcher/tasks',
    method: 'get'
  }).then(res => {
    console.log('[API] ← /system/file/req/dispatcher/tasks', res)
    return res
  }, err => {
    console.warn('[API] ✗ /system/file/req/dispatcher/tasks', err)
    throw err
  })
}

// 组派发人员验收过程（一级验收）
// pass=true 通过 → 已完成；false 退回 → 未开始（开发人员可重新提交）
export function verifyProcess(processId, pass, remark) {
  console.log('[API] → POST /system/file/req/process/verify  processId=' + processId + ' pass=' + pass)
  return request({
    url: '/system/file/req/process/verify',
    method: 'post',
    data: { processId: processId, pass: pass, remark: remark }
  }).then(res => {
    console.log('[API] ← /system/file/req/process/verify', res)
    return res
  }, err => {
    console.warn('[API] ✗ /system/file/req/process/verify', err)
    throw err
  })
}

// 开发组派发组长验收整条线（二级验收）
// 前置：该线的过程已被组派发人员全部验收完
// 【T13】更换开发人员（2026-09-21）
// 底层派发人员把一条线上的人换成另一个：未开始的过程改派给新人，
// 已提交/已完成的过程保留在原人员名下，并写一条 reassign_staff 业务日志。
// 权限：assign:staff（各叶子组派发人员）
// 【T25】临时派单（返工，2026-09-21）
// 把一条已经跑完的线重开一轮：新建 level='rework' 记录（原记录保留），
// 返工点及之后的过程归零重做，主线 60 → 50。
// 权限：assign:staff 或 assign:team（后端用 or 判定）
export function reworkReqLine(assignId, fromProcessId, newDevUserId, remark) {
  console.log('[API] → POST /system/file/req/assign/rework  assignId=' + assignId
    + ' fromProcessId=' + fromProcessId + ' newDevUserId=' + newDevUserId + ' remark=' + remark)
  return request({
    url: '/system/file/req/assign/rework',
    method: 'post',
    data: {
      assignId: assignId,
      fromProcessId: fromProcessId,
      newDevUserId: newDevUserId,
      remark: remark
    }
  }).then(res => {
    console.log('[API] ← /system/file/req/assign/rework', res)
    return res
  }, err => {
    console.warn('[API] ✗ /system/file/req/assign/rework', err)
    throw err
  })
}

// ── T26 报告汇总视图（2026-09-21）────────────────────────────
//
// 把一个需求下**所有线**的过程与附件汇总起来，验收时一次看完 ——
// 原先 attachments 分散在各条线的过程记录里，得逐个点开。

// 汇总数据：{ fileId, fileName, reqCode, processCount, attachCount, lines:[{ ..., processes:[] }] }
export function getReqReport(fileId) {
  console.log('[API] → GET /system/file/req/report/' + fileId)
  return request({
    url: '/system/file/req/report/' + fileId,
    method: 'get'
  }).then(res => {
    console.log('[API] ← /system/file/req/report/' + fileId, res)
    return res
  }, err => {
    console.warn('[API] ✗ /system/file/req/report/' + fileId, err)
    throw err
  })
}

// 打包下载全部附件（二进制流）。命名由后端定：需求编号-需求名称.zip
export function downloadReqReportBlob(fileId) {
  console.log('[API] → GET /system/file/req/report/download/' + fileId)
  return request({
    url: '/system/file/req/report/download/' + fileId,
    method: 'get',
    responseType: 'blob'
  })
}

// 下载单个过程的附件（二进制流）
export function downloadProcessAttachBlob(processId) {
  console.log('[API] → GET /system/file/req/report/attach/' + processId)
  return request({
    url: '/system/file/req/report/attach/' + processId,
    method: 'get',
    responseType: 'blob'
  })
}

export function reassignReqStaff(assignId, newDevUserId, remark) {
  console.log('[API] → POST /system/file/req/assign/reassign  assignId=' + assignId
    + ' newDevUserId=' + newDevUserId + ' remark=' + remark)
  return request({
    url: '/system/file/req/assign/reassign',
    method: 'post',
    data: { assignId: assignId, newDevUserId: newDevUserId, remark: remark }
  }).then(res => {
    console.log('[API] ← /system/file/req/assign/reassign', res)
    return res
  }, err => {
    console.warn('[API] ✗ /system/file/req/assign/reassign', err)
    throw err
  })
}

export function verifyAssign(assignId, pass, remark) {
  console.log('[API] → POST /system/file/req/assign/verify  assignId=' + assignId + ' pass=' + pass)
  return request({
    url: '/system/file/req/assign/verify',
    method: 'post',
    data: { assignId: assignId, pass: pass, remark: remark }
  }).then(res => {
    console.log('[API] ← /system/file/req/assign/verify', res)
    return res
  }, err => {
    console.warn('[API] ✗ /system/file/req/assign/verify', err)
    throw err
  })
}
