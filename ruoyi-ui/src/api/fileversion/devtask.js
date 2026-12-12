import request from '@/utils/request'

// ── 开发任务台账 ────────────────────────
//
// 需求 = 文件从上传到归档的流转；任务 = 开发组有哪些活、给谁、什么时候要。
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

// 预演下一个任务编号（纯预演，不占号）
// category：COMM / SOCIAL / FINANCE / BOXLABEL / OTHER
// lineType：支线编码 —— 工业化线固定 IN，其余按分类 QS / DS
export function nextTaskNo(category, lineType) {
  console.log('[API] → GET /system/file/devtask/nextNo  category=' + category + ' lineType=' + lineType)
  return request({
    url: '/system/file/devtask/nextNo',
    method: 'get',
    params: { category: category, lineType: lineType }
  }).then(res => {
    console.log('[API] ← nextNo =', res.taskNo || (res.data && res.data.taskNo))
    return res
  })
}

// 任务视图（分页） + 每个任务的工序 + 数据组工序。
// 管理员看全部；系统组 / 工业化组的派发人员只看本组线路（组范围由服务端按角色圈定）。
// 任务量大，走分页；dataProcesses 只在第一页回传。keyword 跨列匹配任务编号/需求名称/施工单号。
// filter 可选：categories（逗号分隔串）、developUserId、
//              finishBegin / finishEnd（yyyy-MM-dd，筛任务实际完成时间）、sortBy。
export function adminAllTasks(pageNum, pageSize, keyword, groupCodes, filter) {
  const f = filter || {}
  return request({
    url: '/system/file/devtask/admin/all',
    method: 'get',
    params: {
      pageNum: pageNum,
      pageSize: pageSize,
      keyword: keyword || undefined,
      // 逗号分隔：Spring MVC 绑定 List<String> 的标准写法
      groupCodes: (groupCodes && groupCodes.length) ? groupCodes.join(',') : undefined,
      categories: f.categories || undefined,
      developUserId: f.developUserId || undefined,
      finishBegin: f.finishBegin || undefined,
      finishEnd: f.finishEnd || undefined,
      sortBy: f.sortBy || undefined
    }
  })
}

// ── 派发层 → 任务 ──────────────────────
//
// 「待派发」页签的数据源：已派到本组、但还没建任务的需求。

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

// 临时派单：按关键词搜可派发的需求（已归档 / 开发中 / 已完成）
// groupCode 传当前派发组：本组已在进行中的表不返回
export function searchFiles(keyword, groupCode) {
  return request({
    url: '/system/file/devtask/searchFiles',
    method: 'get',
    params: { keyword: keyword, groupCode: groupCode }
  })
}

// 临时派单：同项目下的其他已归档需求表（逐工序页的「一起派」候选）
export function searchArchivedByProject(projectId, excludeFileId) {
  return request({
    url: '/system/file/devtask/searchArchivedByProject',
    method: 'get',
    params: { projectId: projectId, excludeFileId: excludeFileId || undefined }
  })
}

// 我的任务：按工序负责人筛，每个任务带工序清单
// tab：'0' 待完成 / '1' 待验收 / '2' 已完成 / 其它 全部
export function myDevTasks(tab) {
  return request({
    url: '/system/file/devtask/myTasks',
    method: 'get',
    params: { tab: tab }
  })
}

// 工序级换人：只换这一道工序的开发人员
// data: { processId, devUserId, remark }
export function reassignProcess(data) {
  return request({
    url: '/system/file/devtask/reassignProcess',
    method: 'post',
    data: data
  })
}

// 「我的任务」列表的行（含所属任务号）——我的开发任务

// 某任务关联的需求表清单：{taskNo, projectName, lineType, groupCode, files:[{fileId,fileName,reqCode,auditStatus}]}
// 系统线任务带 projectName（展示「项目 → 需求表」），工业化线为 null。
export function taskFiles(taskId) {
  return request({
    url: '/system/file/devtask/taskFiles/' + taskId,
    method: 'get'
  })
}

// 某任务的历史工序（返工前各轮）：按 reworkRound / seqNo 升序
// 返工会把旧工序整行搬进历史表，主表只留当前轮；从未返工返回空数组。
export function taskProcessHistory(taskId) {
  return request({
    url: '/system/file/devtask/processHistory/' + taskId,
    method: 'get'
  })
}

// 工业化组的「删除重派」：撤掉这条线的整个任务（含其全部工序），该线随之回到「待派人」。
// 传 fileId + lineType（不是 taskId：待派人那行是 DevAssignVo）
export function deleteAndRedispatch(data) {
  return request({
    url: '/system/file/devtask/deleteAndRedispatch',
    method: 'post',
    data: data
  })
}

// 派发人员编辑任务：基本信息 / 增减需求表 / 重算编号
// data: { taskId, taskNo, autoTaskNo, category, projectName, projectType, orderNo,
//         orderTime, expectFinishTime, remark, workerRemark, addFileIds[], removeFileIds[],
//         requirements[] }
export function updateTaskInfo(data) {
  return request({
    url: '/system/file/devtask/updateInfo',
    method: 'post',
    data: data
  })
}

// 编辑任务：「添加需求表」候选（排除已在本任务、及其他未结单任务里的）
export function searchAttachable(taskId, keyword) {
  return request({
    url: '/system/file/devtask/searchAttachable/' + taskId,
    method: 'get',
    params: { keyword: keyword || undefined }
  })
}

// 某任务的编辑变更记录（详情页「修改记录」用）
export function taskChangeLogs(taskId) {
  return request({
    url: '/system/file/devtask/changeLogs/' + taskId,
    method: 'get'
  })
}

// 某条线的工序定义清单（逐工序派人时要知道这条线有几道工序）。
// 来源是后端的 DevLineEnum，与建任务时用的是同一份定义。
// 带 fileId 时每道工序会多出 dispatched / dispatchable 两个标记，
// 前端据此只让「当前可派」的那一道能选人（工序串行）。
// assignId 非空时按该派发记录定任务：工业化组新旧版本并行时各看各的工序。
export function processDefs(lineType, fileId, taskId, comboId, assignId, paramId) {
  return request({
    url: '/system/file/devtask/processDefs',
    method: 'get',
    params: { lineType: lineType, fileId: fileId, taskId: taskId, comboId: comboId, assignId: assignId, paramId: paramId }
  })
}

// 开发需求列表预填：优先取该表在本支线上未结单任务的条目，
// 没有任务时回退到需求表级条目（审核派发时录入的）。
export function reqItems(fileId, lineType) {
  return request({
    url: '/system/file/devtask/reqItems',
    method: 'get',
    params: { fileId: fileId, lineType: lineType }
  })
}

// 打包下载某任务全部工序的附件（直接返回 zip 二进制流）。
// 与 downloadDevTaskAttach 的区别：那个下单个附件，这个打整包。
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

// 打包下载任务的全部附件：关联需求表 + 全部工序附件（zip 二进制流）。
// zip 内分「需求表/」与「工序附件/」两个目录。
export function downloadTaskAllAttachZip(taskId) {
  console.log('[API] → GET /system/file/req/task/allAttachZip/' + taskId)
  return request({
    url: '/system/file/req/task/allAttachZip/' + taskId,
    method: 'get',
    responseType: 'blob'
  })
}

// 下载任务的软件开发任务文档（派发任务时生成）。
// kind: instruction 指示书 / requirements 需求列表
export function downloadSoftwareTaskDoc(taskId, kind) {
  return request({
    url: '/system/file/req/softwareTask/download/' + taskId + '/' + kind,
    method: 'get',
    responseType: 'blob'
  })
}

// 任务休眠：检测表开发完成后才能休眠
export function sleepDevTask(taskId) {
  return request({
    url: '/system/file/devtask/' + taskId + '/sleep',
    method: 'post'
  })
}

// 任务重启：回到可继续派发的状态
export function wakeDevTask(taskId) {
  return request({
    url: '/system/file/devtask/' + taskId + '/wake',
    method: 'post'
  })
}

// 休眠中的任务列表（待重启页）
export function listSleepingTasks(keyword) {
  return request({
    url: '/system/file/devtask/sleeping',
    method: 'get',
    params: { keyword: keyword }
  })
}
