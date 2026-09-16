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

// 派发到组（40 已归档 → 50 开发中）
// lineType：system 系统线 / industrial 工业化线
// 同一需求可各派一条线，同一线路不可重复派发
export function assignReqGroup(fileId, lineType, remark) {
  return request({
    url: '/system/file/req/assignGroup',
    method: 'post',
    data: { fileId: fileId, lineType: lineType, remark: remark }
  })
}

// 组内派人（写人员级派发 + 按线路模板生成全部过程记录）
// 前提：需求已由审核派发到组且主线为 50 开发中
// 派发人员只能派发本人所属线路（system / industrial 角色标记）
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

// 归档需求（30 审核通过 → 40 已归档），成功后生成需求编号 REQ-yyyyMMdd-0001
// remark：归档说明，会写进需求时间线（sys_file_oper_log.remark）
// targetPath：可选。归档同时把文件挪到该目录（以 / 开头、/ 结尾）；
//             留空或 null 表示不改路径。目录必须已存在，否则归档整体失败回滚。
export function archiveReq(fileId, remark, targetPath) {
  return request({
    url: '/system/file/req/archive',
    method: 'post',
    data: { fileId: fileId, remark: remark, targetPath: targetPath }
  })
}
