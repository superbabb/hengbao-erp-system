import request from '@/utils/request'

// 查询需求中心列表（扁平分页，不含文件夹）
// 可见状态与数据范围由后端按登录角色决定：审核 / 商务 / 技术 / 管理员各不同
export function listReqCenter(query) {
  return request({
    url: '/system/file/req/list',
    method: 'get',
    params: query
  })
}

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

// 派发到组（40 已归档 → 50 开发中）——可一次多选
// lineTypes：线路编码数组
//   system           系统线
//   data             数据组（V1.4 新增）
//   industrial_dev   工业化线·开发（V1.4 从 industrial 拆出）
//   industrial_test  工业化线·测试（V1.4 从 industrial 拆出）
// 注：同一条线路仍不可重复派发（补开另一条线是允许的）；
//     “已全部完成后再开新线要走临时派单”属于 T25 的范围。
export function assignReqGroup(fileId, lineTypes, remark) {
  return request({
    url: '/system/file/req/assignGroup',
    method: 'post',
    data: { fileId: fileId, lineTypes: lineTypes, remark: remark }
  })
}

// 组内派人（写人员级派发 + 按线路模板生成全部过程记录）
// 前提：需求已由审核派发到组且主线为 50 开发中
// 派发人员只能派发本人所属线路（system / industrial / data 角色标记）
export function assignReqStaff(fileId, lineType, devUserId, remark) {
  return request({
    url: '/system/file/req/assignStaff',
    method: 'post',
    data: { fileId: fileId, lineType: lineType, devUserId: devUserId, remark: remark }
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
export function getReqTimeline(fileId) {
  return request({
    url: '/system/file/req/timeline/' + fileId,
    method: 'get'
  })
}

// 按线路查询可派发的开发人员（后端已过滤：仅该线路角色 + 启用用户）
export function listDevUsers(lineType) {
  return request({
    url: '/system/file/req/devUsers/' + lineType,
    method: 'get'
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

// 归档需求（30 审核通过 → 40 已归档），成功后生成需求编号 REQ-yyyyMMdd-0001
// 2026-09-17 起归档必须落实归属：
//   新需求：targetPath / projectName / tags 均必填
//           （提交人在「我的提交」页上传时只填文件名，这些只有审核这一关能补）；
//   并入已有需求：传 mergeIntoFileId，路径与归属继承目标需求，前三项忽略。
// data: { fileId, remark, targetPath, projectName, tags[], mergeIntoFileId }
export function archiveReq(data) {
  return request({
    url: '/system/file/req/archive',
    method: 'post',
    data: data
  })
}
