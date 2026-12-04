import request from '@/utils/request'

// 组合派发：要素配置、按要素选表生成组合、历史组合

export function listComboElem(query) {
  return request({
    url: '/system/file/combo/elem/list',
    method: 'get',
    params: query
  })
}

export function saveComboElem(data) {
  return request({
    url: '/system/file/combo/elem/save',
    method: 'post',
    data: data
  })
}

export function disableComboElem(elemId) {
  return request({
    url: '/system/file/combo/elem/disable/' + elemId,
    method: 'post'
  })
}

export function enableComboElem(elemId) {
  return request({
    url: '/system/file/combo/elem/enable/' + elemId,
    method: 'post'
  })
}

export function deleteComboElem(elemId) {
  return request({
    url: '/system/file/combo/elem/' + elemId,
    method: 'delete'
  })
}

export function listComboCandidates(keyword) {
  return request({
    url: '/system/file/combo/candidates',
    method: 'get',
    params: { keyword: keyword }
  })
}

export function generateCombo(data) {
  return request({
    url: '/system/file/combo/generate',
    method: 'post',
    data: data
  })
}

export function listCombo(query) {
  return request({
    url: '/system/file/combo/list',
    method: 'get',
    params: query
  })
}

export function getComboDetail(comboId) {
  return request({
    url: '/system/file/combo/detail/' + comboId,
    method: 'get'
  })
}

// 批次列表：一次「生成组合」一行
export function listComboBatch(query) {
  return request({
    url: '/system/file/combo/batch/list',
    method: 'get',
    params: query
  })
}

// 批次详情：该批次下的全部具体组合
export function getComboBatchDetail(batchId) {
  return request({
    url: '/system/file/combo/batch/detail/' + batchId,
    method: 'get'
  })
}

export function getComboByFile(fileId) {
  return request({
    url: '/system/file/combo/byFile/' + fileId,
    method: 'get'
  })
}

export function deleteCombo(comboId) {
  return request({
    url: '/system/file/combo/' + comboId,
    method: 'delete'
  })
}

// 按组合派发到组（目前仅工业化组）
export function assignCombo(comboId, groupCode, remark) {
  return request({
    url: '/system/file/combo/assign',
    method: 'post',
    data: { comboId: comboId, groupCode: groupCode || 'industrial', remark: remark }
  })
}

// 多个组合一次派发，返回逐项结果
// 待派发页勾选组合后一次派到多个组（工业化组派组合本身，其余组按成员表逐张派）
export function assignComboWithGroups(comboId, groupCodes, remark) {
  return request({
    url: '/system/file/combo/assignWithGroups',
    method: 'post',
    data: { comboId: comboId, groupCodes: groupCodes || [], remark: remark }
  })
}

export function assignComboBatch(comboIds, remark) {
  return request({
    url: '/system/file/combo/assignBatch',
    method: 'post',
    data: { comboIds: comboIds || [], remark: remark }
  })
}

// 可派发的组合（含成员与阻断原因），组合派发页用
export function listDispatchableCombo(keyword) {
  return request({
    url: '/system/file/combo/dispatchable',
    method: 'get',
    params: { keyword: keyword }
  })
}
