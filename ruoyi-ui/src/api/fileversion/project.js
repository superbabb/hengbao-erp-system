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
 * 项目下的需求表清单
 *
 * 每项：{ fileId, fileName, reqCode, auditStatus, dispatched }
 *   - auditStatus：文件级状态（对派发/开发受众是正确口径）
 *   - dispatched ：本组是否已有任务
 *
 * 阶段 5（2026-10-15）启用 —— 任务列表展开行展示「本项目下的需求表 + 各自状态」。
 *
 * @param {string} projectId 项目ID
 * @param {string} groupCode 组编码（系统线固定 system）
 */
export function listProjectFiles(projectId, groupCode) {
  return request({
    url: '/system/file/project/files',
    method: 'get',
    params: { projectId: projectId, groupCode: groupCode }
  })
}

/**
 * 项目状态聚合（阶段 4 / 2026-10-15）
 *
 * 返回 { fileCount, doneCount, unknownCount, projectStatus? }
 *
 * ⚠ **projectStatus 可能缺键** —— MyBatis 默认不把 null 列写进 Map，
 * 无表时该键不存在。取值请用 `?? null`，不要直接与 null 比较。
 *
 * @param {string} projectId 项目ID
 */
export function projectStatus(projectId) {
  return request({
    url: '/system/file/project/status',
    method: 'get',
    params: { projectId: projectId }
  })
}
