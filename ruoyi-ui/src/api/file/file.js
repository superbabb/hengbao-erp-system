import request from '@/utils/request'

// 查询模板文件列表
export function listFile(query) {
  return request({
    url: '/templete/file/list',
    method: 'get',
    params: query
  })
}

// 查询模板文件详细
export function getFile(fId) {
  return request({
    url: '/templete/file/' + fId,
    method: 'get'
  })
}

// 新增模板文件
export function addFile(data) {
  return request({
    url: '/templete/file',
    method: 'post',
    data: data,
    headers: {
      'Content-Type': undefined
    }
  })
}

// 修改模板文件
export function updateFile(data) {
  return request({
    url: '/templete/file',
    method: 'put',
    data: data,
    headers: {
      'Content-Type': undefined
    }
  })
}

// 删除模板文件
export function delFile(fId) {
  return request({
    url: '/templete/file/' + fId,
    method: 'delete'
  })
}

// 下载模板文件
export function downloadFile(fId) {
  return request({
    url: '/templete/file/download/' + fId,
    method: 'get',
    responseType: 'blob'
  })
}

// 获取所有文件标签（用于下拉框）
export function listAllTags() {
  return request({
    url: '/templete/tag/allList', // 路径根据你的后端 Controller 确定
    method: 'get'
  })
}