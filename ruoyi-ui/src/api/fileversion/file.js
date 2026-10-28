import request from '@/utils/request'

// 查询文件管理列表
export function listFile(query) {
  return request({
    url: '/system/file/list',
    method: 'get',
    params: query
  })
}

// 全部目录（只含文件夹）—— 归档时选「目标路径」用。
// 不分页、不带状态过滤：前端要组装成树，既要逐层展开，也要在全量范围内模糊搜索。
// 返回 [{ fileId, parentId, fileName, currentPath }]
export function listDirTree() {
  return request({
    url: '/system/file/dirTree',
    method: 'get'
  })
}

// 批量上传文件
export function uploadBatchFiles(data) {
  return request({
    url: '/system/file/upload/batch',
    method: 'post',
    data: data,
    headers: {
      'Content-Type': undefined
    }
  })
}

// 在指定目录下上传文件夹
export function uploadBatchFilesInDirectory(data) {
  return request({
    url: '/system/file/upload/batchInDirectory',
    method: 'post',
    data: data,
    headers: {
      'Content-Type': undefined
    }
  })
}

// 上传文件新版本
export function uploadFileVersion(data) {
  return request({
    url: '/system/file/upload/version',
    method: 'post',
    data: data,
    headers: {
      'Content-Type': undefined
    }
  })
}

// 根据文件ID查询版本列表
export function getFileVersionList(fileId) {
  return request({
    url: '/system/file/version/list/' + fileId,
    method: 'get'
  })
}

// 设置当前版本
export function setCurrentVersion(versionId, fileId) {
  return request({
    url: `/system/file/version/set/${versionId}/${fileId}`,
    method: 'put'
  })
}

// 删除文件
export function delFile(fileIds) {
  return request({
    url: '/system/file/' + fileIds,
    method: 'delete'
  })
}

// 删除文件夹
export function delFolder(folderId) {
  return request({
    url: '/system/file/folder/' + folderId,
    method: 'delete'
  })
}

// 新建文件夹
export function createFolder(data) {
  return request({
    url: '/system/file/folder',
    method: 'post',
    data: data
  })
}

// 作废文件
export function invalidFile(fileIds) {
  return request({
    url: '/system/file/invalid/' + fileIds,
    method: 'put'
  })
}

// 恢复文件（取消作废）
export function restoreFile(fileIds) {
  return request({
    url: '/system/file/restore/' + fileIds,
    method: 'put'
  })
}

// 修改文件路径（移动到目标目录）
export function moveFile(fileId, targetPath) {
  return request({
    url: '/system/file/move/' + fileId,
    method: 'put',
    params: { targetPath }
  })
}

// 查询文件标签
export function getFileTags(fileId) {
  return request({
    url: '/system/file/tag/' + fileId,
    method: 'get'
  })
}

// 设置文件标签（全量覆盖）
export function setFileTags(fileId, tags) {
  return request({
    url: '/system/file/tag/' + fileId,
    method: 'put',
    data: { tags }
  })
}

// 查询版本标签
export function getVersionTags(versionId) {
  return request({
    url: '/system/file/tag/version/' + versionId,
    method: 'get'
  })
}

// 设置版本标签（全量覆盖）
export function setVersionTags(versionId, tags) {
  return request({
    url: '/system/file/tag/version/' + versionId,
    method: 'put',
    data: { tags }
  })
}

// 删除文件版本
export function delFileVersion(versionIds) {
  return request({
    url: '/system/file/version/' + versionIds,
    method: 'delete'
  })
}

// 作废版本
export function invalidFileVersion(versionIds) {
  return request({
    url: '/system/file/version/invalid/' + versionIds,
    method: 'put'
  })
}

// 恢复版本（取消作废）
export function restoreFileVersion(versionIds) {
  return request({
    url: '/system/file/version/restore/' + versionIds,
    method: 'put'
  })
}

// 下载文件
export function downloadFile(fileId) {
  return request({
    url: '/system/file/download/' + fileId,
    method: 'get',
    responseType: 'blob',
    validateStatus: function(status) {
      return status >= 200 && status < 300
    }
  })
}

// 下载指定版本文件
export function downloadVersionFile(versionId) {
  return request({
    url: '/system/file/download/version/' + versionId,
    method: 'get',
    responseType: 'blob',
    validateStatus: function(status) {
      return status >= 200 && status < 300
    }
  })
}

// 获取所有用户列表（用于下拉选择）
export function listUsers() {
  return request({
    url: '/system/file/users',
    method: 'get'
  })
}

// 查询审核列表
export function listAudit(query) {
  return request({
    url: '/system/file/audit/list',
    method: 'get',
    params: query
  })
}

// 新增审核申请
export function addAudit(data) {
  return request({
    url: '/system/file/audit',
    method: 'post',
    data: data
  })
}

// 审核操作
export function auditFile(auditId, auditStatus, auditRemark) {
  return request({
    url: `/system/file/audit/audit/${auditId}`,
    method: 'put',
    params: {
      auditStatus: auditStatus,
      auditRemark: auditRemark
    }
  })
}

// 获取审核人员列表
export function getAuditUsers() {
  return request({
    url: '/system/file/audit/users',
    method: 'get'
  })
}

// 批量下载文件（打包为 zip）
export function downloadBatchFiles(fileIds) {
  return request({
    url: '/system/file/download/batch',
    method: 'post',
    data: { fileIds: fileIds },
    responseType: 'blob',
    validateStatus: function(status) {
      return status >= 200 && status < 300
    }
  })
}

// 批量删除文件（POST + JSON 请求体传 fileIds，避免 ID 过多拼在 URL 导致 414）
export function batchRemoveFile(fileIds) {
  return request({
    url: '/system/file/batchRemove',
    method: 'post',
    data: fileIds,
    timeout: 0
  })
}

// 替换归档件：候选查询（按文件名模糊匹配已归档需求表）
export function replaceCandidates(keyword) {
  return request({
    url: '/system/file/replaceCandidates',
    method: 'get',
    params: { keyword: keyword || undefined }
  })
}

// 替换归档件：上传新文件到指定需求表（fileId 不变，新增版本，旧版本留档）
export function replaceArchivedFile(fileId, formData) {
  return request({
    url: '/system/file/' + fileId + '/replace',
    method: 'post',
    data: formData,
    // 交给 axios 自己设 Content-Type：手写 multipart/form-data 会丢 boundary
    headers: {
      'Content-Type': undefined
    },
    timeout: 0
  })
}
