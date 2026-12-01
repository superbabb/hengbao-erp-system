import request from '@/utils/request'

// 工业化生产单：三要素唯一的流程主体
// 生产单 = 需求表 + 芯片型号 + 数据类型

export function listIndProd(query) {
  return request({
    url: '/system/file/indprod/list',
    method: 'get',
    params: query
  })
}

export function getIndProd(productionId) {
  return request({
    url: '/system/file/indprod/' + productionId,
    method: 'get'
  })
}

// 建单参考：该需求表历史上用过的芯片型号与数据类型
export function indProdOptions(fileId) {
  return request({
    url: '/system/file/indprod/options/' + fileId,
    method: 'get'
  })
}

export function listIndProdByFile(fileId) {
  return request({
    url: '/system/file/indprod/byFile/' + fileId,
    method: 'get'
  })
}

export function createIndProd(data) {
  return request({
    url: '/system/file/indprod',
    method: 'post',
    data: data
  })
}

export function updateIndProd(data) {
  return request({
    url: '/system/file/indprod',
    method: 'put',
    data: data
  })
}

// 休眠管理：只列已休眠的，按三要素查
export function listSleepingProd(query) {
  return request({
    url: '/system/file/indprod/sleeping',
    method: 'get',
    params: query
  })
}

export function sleepIndProd(productionId, reason) {
  return request({
    url: '/system/file/indprod/sleep/' + productionId,
    method: 'put',
    params: { reason: reason }
  })
}

export function resumeIndProd(productionId) {
  return request({
    url: '/system/file/indprod/resume/' + productionId,
    method: 'put'
  })
}

export function saveProdPackage(productionId, packageName) {
  return request({
    url: '/system/file/indprod/package/' + productionId,
    method: 'put',
    params: { packageName: packageName }
  })
}

export function deleteIndProd(productionId) {
  return request({
    url: '/system/file/indprod/' + productionId,
    method: 'delete'
  })
}

// 按生产单派工序：items = [{processCode, devUserId, expectFinishTime}]
export function dispatchIndProd(productionId, items, remark) {
  return request({
    url: '/system/file/indprod/dispatch/' + productionId,
    method: 'post',
    data: { items: items, remark: remark }
  })
}
// 按任务查生产单（任务详情页休眠入口用）
export function indProdByTask(taskId) {
  return request({
    url: '/system/file/indprod/byTask/' + taskId,
    method: 'get'
  })
}