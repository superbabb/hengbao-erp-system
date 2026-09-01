import request from '@/utils/request'

// 查询模板文件标签列表
export function listTag(query) {
  return request({
    url: '/templete/tag/list',
    method: 'get',
    params: query
  })
}

// 查询模板文件标签详细
export function getTag(tagId) {
  return request({
    url: '/templete/tag/' + tagId,
    method: 'get'
  })
}

// 新增模板文件标签
export function addTag(data) {
  return request({
    url: '/templete/tag',
    method: 'post',
    data: data
  })
}

// 修改模板文件标签
export function updateTag(data) {
  return request({
    url: '/templete/tag',
    method: 'put',
    data: data
  })
}

// 删除模板文件标签
export function delTag(tagId) {
  return request({
    url: '/templete/tag/' + tagId,
    method: 'delete'
  })
}
