import request from '@/utils/request'

// 查询文件操作记录列表
export function listFileOperLog(query) {
  return request({
    url: '/system/file/operlog/list',
    method: 'get',
    params: query
  })
}

// 查询文件操作记录详细
export function getFileOperLog(operId) {
  return request({
    url: '/system/file/operlog/' + operId,
    method: 'get'
  })
}

// 删除文件操作记录
export function delFileOperLog(operId) {
  return request({
    url: '/system/file/operlog/' + operId,
    method: 'delete'
  })
}

// 批量删除文件操作记录
export function delFileOperLogs(operIds) {
  return request({
    url: '/system/file/operlog/' + operIds,
    method: 'delete'
  })
}

// 清空文件操作记录
export function cleanFileOperLog() {
  return request({
    url: '/system/file/operlog/clean',
    method: 'delete'
  })
}

// 统计文件操作记录
export function statsFileOperLog(query) {
  return request({
    url: '/system/file/operlog/stats',
    method: 'get',
    params: query
  })
}
