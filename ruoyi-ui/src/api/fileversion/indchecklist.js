import request from '@/utils/request'

// 某工业化单下的检查表；paramId 为空时按单号查
export function listChecklistByOrder(paramId, industrialCode) {
  return request({
    url: '/system/file/indchecklist/byOrder',
    method: 'get',
    params: { paramId: paramId, industrialCode: industrialCode }
  })
}

// 某检查表的 SVN 文件条目
export function listChecklistFiles(checklistId) {
  return request({
    url: '/system/file/indchecklist/' + checklistId + '/files',
    method: 'get'
  })
}

// 某工业化单下全部检查表的 SVN 文件，平铺返回
export function listChecklistFilesByOrder(paramId) {
  return request({
    url: '/system/file/indchecklist/filesByOrder',
    method: 'get',
    params: { paramId: paramId }
  })
}

// 追加一条检查表附件
export function addChecklistFile(paramId, fileName, svnUrl) {
  return request({
    url: '/system/file/indchecklist/file/add',
    method: 'post',
    data: { paramId: paramId, fileName: fileName, svnUrl: svnUrl }
  })
}

// 修改一条检查表附件
export function updateChecklistFile(fileId, fileName, svnUrl) {
  return request({
    url: '/system/file/indchecklist/file/' + fileId,
    method: 'put',
    data: { fileName: fileName, svnUrl: svnUrl }
  })
}

// 删除一条检查表附件
export function deleteChecklistFile(fileId) {
  return request({
    url: '/system/file/indchecklist/file/' + fileId,
    method: 'delete'
  })
}
