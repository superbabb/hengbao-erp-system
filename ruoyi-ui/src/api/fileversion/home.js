import request from '@/utils/request'

// 首页统计：按登录角色返回一组数量，供首页快捷入口展示。
// 后端只下发该角色需要的那一组：
//   submitter 商务/技术 → 审核中 / 已驳回 / 已归档 / 已完成（仅本人上传的）
//   auditor   审核/管理员 → 待审核 / 待归档 / 待派发（全局待办池）
//   developer 开发 → 暂无统计（T14/T15 未开发）
//   none      其他角色 → 不渲染入口区
export function getHomeSummary() {
  return request({
    url: '/system/file/home/summary',
    method: 'get'
  })
}
