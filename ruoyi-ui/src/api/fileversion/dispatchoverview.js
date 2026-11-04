import request from '@/utils/request'

/**
 * 所有派发接口（系统管理 → 所有派发）
 *
 * 只读：按需求表看派发次数与最新派发时间，展开看每组的派发明细。
 * 权限点 system:file:dispatch:list。
 */

/** 有派发记录的需求表清单（分页）。query: { fileName, pageNum, pageSize } */
export function listDispatchOverview(query) {
  return request({
    url: '/system/file/dispatch-overview/list',
    method: 'get',
    params: query
  })
}

/** 某需求下的组级派发明细 */
export function listDispatchLines(fileId) {
  return request({
    url: '/system/file/dispatch-overview/lines',
    method: 'get',
    params: { fileId: fileId }
  })
}
