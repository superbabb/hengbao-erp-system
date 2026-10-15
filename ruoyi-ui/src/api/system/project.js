import request from '@/utils/request'

/**
 * 项目管理接口（系统管理 → 项目管理）
 *
 * 项目由系统组派发时建立，**允许重名**（project_id 才是稳定标识）。
 * 本页面是只读查阅入口：看项目、看它挂了哪些需求表、看派生出的项目状态。
 * 权限点 system:project:list —— 与派发权限分离，看项目不等于能派发。
 */

/** 项目列表（分页）。query: { projectName, pageNum, pageSize } */
export function listProject(query) {
  return request({
    url: '/system/file/project/list',
    method: 'get',
    params: query
  })
}

/** 项目下的需求表清单。每项 { fileId, fileName, reqCode, auditStatus, dispatched } */
export function listProjectFiles(projectId, groupCode) {
  return request({
    url: '/system/file/project/files',
    method: 'get',
    params: { projectId: projectId, groupCode: groupCode }
  })
}
