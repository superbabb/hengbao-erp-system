import request from '@/utils/request'

// 工业化参数总表：导入历史参数、查询与维护

export function listIndParam(query) {
  return request({
    url: '/system/file/indparam/list',
    method: 'get',
    params: query
  })
}

export function getIndParam(paramId) {
  return request({
    url: '/system/file/indparam/' + paramId,
    method: 'get'
  })
}

export function indParamLogs(paramId) {
  return request({
    url: '/system/file/indparam/logs/' + paramId,
    method: 'get'
  })
}

// 预览：只解析不落库，返回列映射、行数、告警摘要
export function previewIndParamImport(file) {
  const fd = new FormData()
  fd.append('file', file)
  return request({
    url: '/system/file/indparam/import/preview',
    method: 'post',
    data: fd,
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

export function importIndParam(file) {
  const fd = new FormData()
  fd.append('file', file)
  return request({
    url: '/system/file/indparam/import',
    method: 'post',
    data: fd,
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

export function updateIndParam(data) {
  return request({
    url: '/system/file/indparam',
    method: 'put',
    data: data
  })
}

// 建工业化单：需求表 + 模块 + 数据类型 + 单号
export function createIndOrder(data) {
  return request({
    url: '/system/file/indparam/create',
    method: 'post',
    data: data
  })
}

// 待重启列表：只返回休眠中的单
export function listSleepingOrder(query) {
  return request({
    url: '/system/file/indparam/sleeping',
    method: 'get',
    params: query
  })
}

// 派发页查当前单：按派发记录 + 需求表定位
export function getIndOrderByAssign(assignId, fileId) {
  return request({
    url: '/system/file/indparam/byAssign',
    method: 'get',
    params: { assignId, fileId }
  })
}

// 某需求表某版本上挂的单
export function getIndOrderByVersion(fileId, versionId) {
  return request({
    url: '/system/file/indparam/byVersion',
    method: 'get',
    params: { fileId, versionId }
  })
}

// 某需求组合上挂的单
export function getIndOrderByCombo(comboId) {
  return request({
    url: '/system/file/indparam/byCombo',
    method: 'get',
    params: { comboId }
  })
}

// 已绑版本的单：待派发页选单下拉。传 fileId 时只返回该需求表下的单
export function listBoundIndOrder(keyword, fileId) {
  return request({
    url: '/system/file/indparam/bound',
    method: 'get',
    params: { keyword, fileId }
  })
}

// 未绑版本的历史单：为历史数据绑定需求表时用
export function listUnboundIndOrder(keyword) {
  return request({
    url: '/system/file/indparam/unbound',
    method: 'get',
    params: { keyword }
  })
}

// 未结束的工业化单：待分派页工业化组列表
export function listUnfinishedIndOrder() {
  return request({
    url: '/system/file/indparam/unfinished',
    method: 'get'
  })
}

// 该版本在工业化组的组级派发记录
export function getIndOrderGroupAssign(fileId, versionId) {
  return request({
    url: '/system/file/indparam/groupAssign',
    method: 'get',
    params: { fileId, versionId }
  })
}

// 手动挂单：历史单绑到需求表版本，并可一并挂上已有任务
export function bindIndOrder(paramId, data) {
  return request({
    url: '/system/file/indparam/' + paramId + '/bind',
    method: 'post',
    data: data
  })
}

// 休眠：检查表需已上传
export function sleepIndOrder(paramId) {
  return request({
    url: '/system/file/indparam/' + paramId + '/sleep',
    method: 'post'
  })
}

// 重启：恢复后可继续派工序
export function wakeIndOrder(paramId) {
  return request({
    url: '/system/file/indparam/' + paramId + '/wake',
    method: 'post'
  })
}

export function deleteIndParam(paramId) {
  return request({
    url: '/system/file/indparam/' + paramId,
    method: 'delete'
  })
}

// 建议单号：按模块与数据类型生成，模块缺编码时返回空
export function suggestIndCode(chipModel, dataType) {
  return request({
    url: '/system/file/indparam/suggestCode',
    method: 'get',
    params: { chipModel: chipModel, dataType: dataType }
  })
}

// 工业化单详情：基本信息 + 已派工序 + 检查表附件
export function getIndParamDetail(paramId) {
  return request({
    url: '/system/file/indparam/' + paramId + '/detail',
    method: 'get'
  })
}
