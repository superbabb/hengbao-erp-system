import request from '@/utils/request'



// 上传审核（通过 / 驳回）
// checkResult：1 通过 / 2 驳回；remark 审核意见必填
export function checkReq(data) {
  return request({
    url: '/system/file/check',
    method: 'post',
    data: data
  })
}

// 查询某需求的审核记录（时间线）
export function listReqCheck(fileId) {
  return request({
    url: '/system/file/check/list/' + fileId,
    method: 'get'
  })
}

// 提交需求（「我的提交」页顶端入口）
// 单个文件；此时还不知道属于哪个需求，先作为独立需求入库（状态 10），
// 项目名称 / 业务类型 / 存放路径均由审核在归档时补齐。
// 归档时审核还可以把它并入某个已有需求作为新版本。
// 注：Content-Type 显式置 undefined，交给浏览器带上 multipart boundary
// （自己写死 multipart/form-data 会缺 boundary，后端解析不到文件）。
export function submitNewRequirement(formData) {
  return request({
    url: '/system/file/req/submitNew',
    method: 'post',
    data: formData,
    headers: {
      'Content-Type': undefined
    }
  })
}

// 流程发起页预检：按文件名圈出「同系列」。
//   series         本人上传过的同系列文件
//   duplicated     该版本是否已存在（范围含所有人）
//   duplicatedWith 命中的那条（版本号、状态、时间）
export function checkReqSeries(fileName) {
  return request({
    url: '/system/file/req/seriesCheck',
    method: 'get',
    params: { fileName: fileName }
  })
}

// 提交需求修改（标签 + 附件，一次性生效）
// 仅 10 待审核 / 20 已驳回 状态可调。二次确认后由前端调用本接口，
// 在此之前不对数据库与物理文件做任何变动。
// tags：逗号分隔字符串，null 表示不改标签，空串表示清空；
// file：可选，不传表示不换附件（但已驳回状态必须传）
export function submitReqChange(formData) {
  return request({
    url: '/system/file/req/submitChange',
    method: 'post',
    data: formData,
    headers: {
      'Content-Type': undefined
    }
  })
}

// ── 派发到组 ────────────────────────────
// 派人（组派发人员 → 具体开发者）走 devtask.js 的 dispatchTasks。

// 审核派发到组（40 已归档 → 50 开发中），可一次多选。
// groupCodes：组编码数组
//   data        数据组（派到即开工，组内任一人完成即结束）
//   system      系统组
//   industrial  工业化组
// 同一个组、同一个版本不可重复派发。
export function assignReqGroup(fileId, groupCodes, remark, requirementList) {
  return request({
    url: '/system/file/req/assignGroup',
    method: 'post',
    data: {
      fileId: fileId,
      groupCodes: groupCodes,
      remark: remark,
      // 勾选系统组时附带：后端保存为需求条目，供派发任务时生成任务书
      requirementList: requirementList || []
    }
  })
}

// 只把需求表推到「开发中」，不写组级派发记录。
// 勾了工业化组但该表属于组合时用：实际派的是组合，表本身没派出去，仍需离场。
export function advanceDeveloping(fileId, remark) {
  return request({
    url: '/system/file/req/advanceDeveloping',
    method: 'post',
    data: { fileId: fileId, remark: remark }
  })
}

// 派发人员验收过程。
// pass=true 通过 → 已完成；false 退回 → 未开始（开发人员可重新提交）
// 全部已派支线都通过后，主线由 50 流转到 60
export function verifyReqProcess(processId, pass, remark) {
  return request({
    url: '/system/file/req/process/verify',
    method: 'post',
    data: { processId: processId, pass: pass, remark: remark }
  })
}

// 审核中心列表（与当前审核人员相关的需求）
// tab：pending 待我审核 / checked 我审核过的 / assigned 我派发的
// 与需求中心不同：不做状态可见性过滤，能看到相关需求的全部状态
export function listAuditCenter(query) {
  return request({
    url: '/system/file/req/auditCenter/list',
    method: 'get',
    params: query
  })
}

// 需求时间线（审核记录 + 操作日志，两个来源分开返回）
export function getReqTimeline(fileId, scope) {
  return request({
    url: '/system/file/req/timeline/' + fileId,
    method: 'get',
    // scope='public'（项目下载页）：后端只下发上传/审核/归档；
    // 不传（审核中心）：额外下发派发/返工/完成。
    params: scope ? { scope } : {}
  })
}

// 按**组**查询可派发的开发人员（后端已过滤：仅该组角色 + 启用用户）
// groupCode：data / system / industrial（开发组是中间层，查它返回空集合）
export function listDevUsers(groupCode) {
  console.log('[API] → GET /system/file/req/devUsers/' + groupCode)
  return request({
    url: '/system/file/req/devUsers/' + groupCode,
    method: 'get'
  }).then(res => {
    console.log('[API] ← /system/file/req/devUsers/' + groupCode
      + '  ' + ((res.data || []).length) + ' 人', res.data)
    return res
  }, err => {
    console.warn('[API] ✗ /system/file/req/devUsers/' + groupCode, err)
    throw err
  })
}

// 查询某需求的过程记录（按线路、序号排序）
export function listReqProcess(fileId) {
  return request({
    url: '/system/file/req/process/list/' + fileId,
    method: 'get'
  })
}

// 查询某需求的派发记录（按派发时间倒序）
export function listReqAssign(fileId) {
  return request({
    url: '/system/file/req/assign/list/' + fileId,
    method: 'get'
  })
}

// 归档时选「并入需求」的候选：某目录下已归档的文件。
// 专用接口 —— /list 会先过 resolveParentId 与 minAuditStatus，
// 两个前置条件都会让“查不到”变成黑盒；这里只需要“按目录列已归档文件”。
export function listMergeTargets(parentId) {
  return request({
    url: '/system/file/req/mergeTargets/' + parentId,
    method: 'get'
  })
}

// 归档时自动填路径：按文件名前缀（截断 V 之前）匹配库里已有的同系列文件。
// 命中返回 { matched, prefix, fileName, targetPath, projectName, tags, reqCode }
// 未命中 matched=false（不是错误）
export function matchReqByName(fileId) {
  return request({
    url: '/system/file/req/matchByName/' + fileId,
    method: 'get'
  })
}

// 归档需求（30 审核通过 → 40 已归档），成功后生成需求编号 REQ-yyyyMMdd-0001。
// 新需求：targetPath / projectName / tags 均必填；
// 并入已有需求：传 mergeIntoFileId，路径与归属继承目标需求，前三项忽略。
// data: { fileId, remark, targetPath, projectName, tags[], mergeIntoFileId }

// 归档信息区块：六项归档信息 + 预提交版本（后端算好的预测值）
export function getArchiveInfo(fileId) {
  return request({
    // 挂在 FileManageController 下，路径里没有 /req
    url: '/system/file/archiveInfo',
    method: 'get',
    params: { fileId: fileId }
  })
}

export function archiveReq(data) {
  return request({
    url: '/system/file/req/archive',
    method: 'post',
    data: data
  })
}
