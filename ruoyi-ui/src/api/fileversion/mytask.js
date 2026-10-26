import request from '@/utils/request'

// 「我的任务」：当前登录用户的过程清单（含需求展示信息）。
// status：过程状态筛选，0 未开始 / 1 待验收 / 2 已完成；不传则返回全部。
// 数据范围由后端锁死在本人。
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

// ── 层层验收 ──────────────────────────
//
// 验收分两级：
//   1. 组派发人员验收过程（开发人员提交后）
//   2. 该线过程全部验收完毕后，开发组派发组长验收整条线
// 两者都通过且所有已派组都做完 → 需求 50 → 60

// 我作为派发人员的待办：{pendingAssign, pendingSubAssign, reassignable, reworkableSystem, reworkableIndustrial, myGroups}
//   pendingAssign        叶子组派发人员：待派人（本组已派到、还没派人）
//   reassignable         已派人、还能换人的线
//   reworkableSystem     可返工的任务（系统组，已结单）
//   reworkableIndustrial 可返工的任务（工业化组，只要工序有已完成即可）
//   reworkable           两者合并，留给其它调用方过渡
//   pendingSubAssign     恒为空（三层派发时代的遗留 key，保留以免前端取值结构变）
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

// 开发组派发组长验收整条线（二级验收）。前置：该线的过程已被组派发人员全部验收完。
//
// 更换开发人员：未开始的过程改派给新人，已提交/已完成的过程保留在原人员名下，
// 并写一条 reassign_staff 业务日志。
// 权限：assign:staff（各叶子组派发人员）
//
// 临时派单（返工）：把一条已经跑完的线重开一轮，新建 level='rework' 记录（原记录保留），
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

// 临时派单（返工·任务级）：把一个已结单的任务整体重开。
// 任务覆盖的每张需求表一起重做：从指定工序起的工序归零改派，主线 60 → 50。
// 权限：assign:staff 或 assign:team（后端用 or 判定）
export function reworkReqTask(taskId, fromProcessCode, newDevUserId, remark) {
  console.log('[API] → POST /system/file/req/assign/reworkTask  taskId=' + taskId
    + ' fromProcessCode=' + fromProcessCode + ' newDevUserId=' + newDevUserId + ' remark=' + remark)
  return request({
    url: '/system/file/req/assign/reworkTask',
    method: 'post',
    data: {
      taskId: taskId,
      fromProcessCode: fromProcessCode,
      newDevUserId: newDevUserId,
      remark: remark
    }
  }).then(res => {
    console.log('[API] ← /system/file/req/assign/reworkTask', res)
    return res
  }, err => {
    console.warn('[API] ✗ /system/file/req/assign/reworkTask', err)
    throw err
  })
}

// ── 报告汇总视图 ─────────────────────────
//
// 传 taskId → 只汇总这一个任务；不传 → 整个需求。

// 汇总数据：{ fileId, fileName, reqCode, processCount, attachCount, lines:[{ ..., processes:[] }] }
export function getReqReport(fileId, taskId) {
  console.log('[API] → GET /system/file/req/report/' + fileId + '?taskId=' + (taskId || ''))
  return request({
    url: '/system/file/req/report/' + fileId,
    method: 'get',
    params: { taskId: taskId }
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



/**
 * 关闭派发（待分派页）：派发人员判定该需求表不需要派到本组。
 * 后端只打标记不删记录；系统组的行按项目展开。
 */
export function closePendingDispatch(assignId, remark) {
  return request({
    url: '/system/file/req/assign/close',
    method: 'post',
    data: { assignId: assignId, remark: remark }
  })
}

/**
 * 终止本线：「这条线到此为止」的统一入口，由后端按有无工序自动分流。
 *
 * 未建任务（没有任何工序）→ 撤回本次派发，需求可能退回已归档；
 * 已建任务（有工序）→ 把后续未派出的工序标记为「不适用」，任务随即结单。
 *
 * @param assignId 组级派发记录 ID
 * @param lineType 支线编码；该表在本组已有任务时必传（工业化组有开发 / 测试两条线）
 * @param remark   终止原因（可空）
 */
export function terminateLine(assignId, lineType, remark) {
  return request({
    url: '/system/file/req/assign/terminate',
    method: 'post',
    data: { assignId: assignId, lineType: lineType, remark: remark }
  })
}

/**
 * 工业化组逐工序返工：从指定已完成工序起重做。
 * 任务仍在进行中时保持原状态，不强制重开。
 */
export function reworkReqProcess(taskId, processCode, newDevUserId, remark) {
  return request({
    url: '/system/file/req/assign/reworkProcess',
    method: 'post',
    data: {
      taskId: taskId,
      processCode: processCode,
      newDevUserId: newDevUserId,
      remark: remark
    }
  })
}
