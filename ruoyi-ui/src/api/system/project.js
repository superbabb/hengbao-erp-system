import request from '@/utils/request'

/**
 * 项目管理接口（系统管理 → 项目管理）
 *
 * 项目由系统组派发时建立，允许重名（project_id 才是稳定标识）。
 * 本页面只读：查看项目、项目下的需求表、派生出的项目状态。
 * 权限点 system:project:list。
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
