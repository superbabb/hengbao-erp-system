import request from '@/utils/request'

// 工业化参数总表：导入历史参数、查询与维护

export function listIndParam(query) {
  return request({
    url: '/system/file/indparam/list',
    method: 'get',
    params: query
  })
}

export function indParamStats() {
  return request({
    url: '/system/file/indparam/stats',
    method: 'get'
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

export function deleteIndParam(paramId) {
  return request({
    url: '/system/file/indparam/' + paramId,
    method: 'delete'
  })
}
