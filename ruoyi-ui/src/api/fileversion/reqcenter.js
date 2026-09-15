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

// 替换需求附件（仅 10 待审核 / 20 已驳回 状态）
export function replaceReqFile(data) {
  return request({
    url: '/system/file/req/replaceFile',
    method: 'post',
    data: data,
    headers: {
      'Content-Type': undefined
    }
  })
}

// 修改需求标签（仅 10 待审核 / 20 已驳回 状态）
export function updateReqTags(fileId, tags) {
  return request({
    url: '/system/file/req/tags/' + fileId,
    method: 'put',
    data: { tags: tags }
  })
}

// 驳回后重新提交（20 已驳回 → 10 待审核）
export function resubmitReq(fileId, remark) {
  return request({
    url: '/system/file/req/resubmit',
    method: 'post',
    data: { fileId: fileId, remark: remark }
  })
}

// 归档需求（30 审核通过 → 40 已归档），成功后生成需求编号 REQ-yyyyMMdd-0001
export function archiveReq(fileId, remark) {
  return request({
    url: '/system/file/req/archive',
    method: 'post',
    data: { fileId: fileId, remark: remark }
  })
}
