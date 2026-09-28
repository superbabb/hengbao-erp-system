import request from '@/utils/request'

// ── 开发任务台账（第三阶段 S3，2026-09-22）────────────────────
//
// 与「需求」是两条线：
//   需求 = 文件从上传到归档的流转
//   任务 = 开发组有哪些活、给谁、什么时候要
//
// 流程：建任务(10 待派发) → 派发(20 进行中) → 接受 → 提交完成(30 待结单)
//         → 一级验收（底层派发人员，不占状态）→ 组长确认关闭(40 已结单)

// 列表（分页；排序口径：期望完成时间升序、空值最后）
// query: { taskNo, projectName, category, projectType, taskStatus, groupCode, developUserId,
//          params: { beginTime, endTime, overdue } }
export function listDevTask(query) {
  return request({
    url: '/system/file/devtask/list',
    method: 'get',
    params: query
  })
}

// 详情
export function getDevTask(taskId) {
  return request({
    url: '/system/file/devtask/' + taskId,
    method: 'get'
  })
}

// 预览下一个任务编号（纯预演，不占号）
// category：COMM / SOCIAL / FINANCE / BOXLABEL / OTHER
// 箱盒贴(BOXLABEL) → QS，其余 → DS
export function nextTaskNo(category) {
  console.log('[API] → GET /system/file/devtask/nextNo  category=' + category)
  return request({
    url: '/system/file/devtask/nextNo',
    method: 'get',
    params: { category: category }
  }).then(res => {
    console.log('[API] ← nextNo =', res.taskNo || (res.data && res.data.taskNo))
    return res
  })
}

// 新增任务（任务编号留空时由后端按分类生成）
export function addDevTask(data) {
  return request({
    url: '/system/file/devtask',
    method: 'post',
    data: data
  })
}

// 修改任务（任务编号不可改）
export function updateDevTask(data) {
  return request({
    url: '/system/file/devtask',
    method: 'put',
    data: data
  })
}

// 删除（软删）
export function delDevTask(taskId) {
  return request({
    url: '/system/file/devtask/' + taskId,
    method: 'delete'
  })
}

// 可选开发人员（系统组成员）
export function listDevTaskUsers() {
  return request({
    url: '/system/file/devtask/users',
    method: 'get'
  })
}

// 派发给开发人员（10 → 20）
export function assignDevTask(data) {
  return request({
    url: '/system/file/devtask/assign',
    method: 'post',
    data: data
  })
}

// 接受任务
export function acceptDevTask(taskId) {
  return request({
    url: '/system/file/devtask/accept/' + taskId,
    method: 'post'
  })
}

// 提交完成（20 → 30），formData：taskId / submitRemark / file(可选)
export function finishDevTask(formData) {
  return request({
    url: '/system/file/devtask/finish',
    method: 'post',
    data: formData,
    headers: {
      // 交给浏览器带 multipart boundary，自己写死会缺 boundary
      'Content-Type': undefined
    }
  })
}

// 一级验收（底层派发人员）：pass=true 通过（仍停在 30，等组长关闭）；false 退回 20
export function verifyDevTask(data) {
  return request({
    url: '/system/file/devtask/verify',
    method: 'post',
    data: data
  })
}

// 组长确认关闭（30 → 40）
export function closeDevTask(data) {
  return request({
    url: '/system/file/devtask/close',
    method: 'post',
    data: data
  })
}

// ── S3.5：派发层 → 任务（2026-09-22）──────────────────────────
//
// 「待派发」页签的数据源：已派到本组、但还没建任务的需求。
// 派发时按**工序**逐条选人，每道工序建一个任务。

export function pendingDispatch(groupCode) {
  return request({
    url: '/system/file/devtask/pendingDispatch',
    method: 'get',
    params: { groupCode: groupCode }
  })
}

// 按工序派人建任务
// data: { fileId, assignId, lineType, remark, items: [{ processCode, devUserId, expectFinishTime }] }
export function dispatchTasks(data) {
  console.log('[API] → POST /system/file/devtask/dispatch  body=', JSON.stringify(data))
  return request({
    url: '/system/file/devtask/dispatch',
    method: 'post',
    data: data
  })
}

// 待二级验收（开发组派发组长的「待我验收」）：状态 30 且名下工序全部完成
export function pendingUpperVerify() {
  return request({
    url: '/system/file/devtask/pendingUpperVerify',
    method: 'get'
  })
}

// 临时派单：按关键词搜可派发的需求（已归档）
export function searchFiles(keyword) {
  return request({
    url: '/system/file/devtask/searchFiles',
    method: 'get',
    params: { keyword: keyword }
  })
}

// 我的任务（S3.5 第 2 项）：按工序负责人筛，每个任务带工序清单
// tab：'0' 待完成 / '1' 待验收 / '2' 已完成 / 其它 全部
export function myDevTasks(tab) {
  return request({
    url: '/system/file/devtask/myTasks',
    method: 'get',
    params: { tab: tab }
  })
}

// 工序级换人（S3.5 第 2 项）：只换这一道工序的开发人员
// data: { processId, devUserId, remark }
export function reassignProcess(data) {
  return request({
    url: '/system/file/devtask/reassignProcess',
    method: 'post',
    data: data
  })
}

// 执行备注（开发人员随时可写）
export function updateWorkerRemark(data) {
  return request({
    url: '/system/file/devtask/workerRemark',
    method: 'post',
    data: data
  })
}

// S11：工业化组的「删除重派」——撤掉这条线的整个任务（含其全部工序），
// 该线随之回到「待派人」。传 fileId + lineType（不是 taskId：待派人那行是 DevAssignVo）
export function deleteAndRedispatch(data) {
  return request({
    url: '/system/file/devtask/deleteAndRedispatch',
    method: 'post',
    data: data
  })
}

// 某条线的**工序定义清单**（S3.5：逐工序派人时要知道这条线有几道工序）
// 来源是后端的 DevLineEnum，与建任务时用的是同一份定义，不会两边对不上
export function processDefs(lineType) {
  return request({
    url: '/system/file/devtask/processDefs',
    method: 'get',
    params: { lineType: lineType }
  })
}

// 组长退回工序（2026-09-28）：一次一道，退回到开发人员的「待完成」。
// data: { processId, remark }
// 权限由后端按角色判（开发组派发组长 / 管理员），前端不做拦截。
export function rejectProcessByLeader(data) {
  return request({
    url: '/system/file/req/process/reject',
    method: 'post',
    data: data
  })
}

// 打包下载某**任务**全部工序的附件（2026-09-28），直接返回 zip 二进制流。
// 与 downloadDevTaskAttach 的区别：那个下**单个**附件，这个打**整包** ——
// 组长验收的用法是下载回来逐个看，看到哪道不对再退回。
export function downloadTaskAttachZip(taskId) {
  console.log('[API] → GET /system/file/req/task/attachZip/' + taskId)
  return request({
    url: '/system/file/req/task/attachZip/' + taskId,
    method: 'get',
    responseType: 'blob'
  })
}

// 下载任务的成果附件（二进制流）
export function downloadDevTaskAttach(taskId) {
  console.log('[API] → GET /system/file/devtask/attach/' + taskId)
  return request({
    url: '/system/file/devtask/attach/' + taskId,
    method: 'get',
    responseType: 'blob'
  })
}
