import request from '@/utils/request'

// 我的提交列表（提交方视角）
// 查本人上传的需求，不做状态可见性过滤 —— 本人能看到自己需求的全部状态。
// 数据范围由后端固定：非管理员只能查到 create_by = 当前登录用户 的记录。
export function listMySubmit(query) {
  return request({
    url: '/system/file/req/mySubmit/list',
    method: 'get',
    params: query
  })
}
