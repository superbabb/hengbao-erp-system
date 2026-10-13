import request from '@/utils/request'

/**
 * 项目相关接口（C-b / 2026-10-13）
 *
 * 项目只在**系统组派发**环节使用：
 *   - 派发时输入项目名称，可模糊检索已有项目
 *   - 命中已有 → 归入；未命中 → 新建（后端按有无 projectId 判断）
 *   - **允许重名**，同名多个时靠候选里的旁证区分
 */

/**
 * 模糊检索已有项目
 *
 * 返回带旁证的候选，供重名时区分：
 *   { projectId, projectName, fileCount, lastAssignTime }
 *
 * @param {string} keyword 名称片段；为空则返回最近建立的项目
 */
export function searchProjects(keyword) {
  console.log('[API] → GET /system/file/project/search  keyword=' + keyword)
  return request({
    url: '/system/file/project/search',
    method: 'get',
    params: { keyword: keyword }
  })
}

/**
 * 项目下的需求表清单（C-d / 2026-10-13）
 *
 * 每项带 dispatched 标记（本组是否已有任务）—— 派发页据此
 * 把「本次会派」与「会跳过」的区分开（C-e 幂等）。
 *
 * @param {string} projectId 项目ID
 * @param {string} groupCode 组编码（系统线固定 system）
 */
export function listProjectFiles(projectId, groupCode) {
  console.log('[API] → GET /system/file/project/files  projectId=' + projectId)
  return request({
    url: '/system/file/project/files',
    method: 'get',
    params: { projectId: projectId, groupCode: groupCode }
  })
}
