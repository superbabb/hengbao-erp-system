import request from '@/utils/request'

// 工业化模块：工业化单下单时可选的模块型号

export function listIndModule(query) {
  return request({
    url: '/system/file/indmodule/list',
    method: 'get',
    params: query
  })
}

// 下单下拉：只返回启用状态的模块
export function indModuleOptions() {
  return request({
    url: '/system/file/indmodule/options',
    method: 'get'
  })
}

export function getIndModule(moduleId) {
  return request({
    url: '/system/file/indmodule/' + moduleId,
    method: 'get'
  })
}

export function addIndModule(data) {
  return request({
    url: '/system/file/indmodule',
    method: 'post',
    data: data
  })
}

export function updateIndModule(data) {
  return request({
    url: '/system/file/indmodule',
    method: 'put',
    data: data
  })
}

export function deleteIndModule(moduleId) {
  return request({
    url: '/system/file/indmodule/' + moduleId,
    method: 'delete'
  })
}
