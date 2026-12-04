import request from '@/utils/request'

// 文件夹新旧匹配：把旧需求表（doc/docx）与新需求表（xls/xlsx）手工配对

export function listMatchFolders(query) {
  return request({
    url: '/system/file/filematch/folders',
    method: 'get',
    params: query
  })
}

export function listFolderFiles(folderId) {
  return request({
    url: '/system/file/filematch/folder/' + folderId + '/files',
    method: 'get'
  })
}

export function folderSummary(folderId) {
  return request({
    url: '/system/file/filematch/folder/' + folderId + '/summary',
    method: 'get'
  })
}

/** 1 对 1 匹配：旧文件 + 新文件 */
export function matchFiles(oldFileId, newFileId) {
  return request({
    url: '/system/file/filematch/match',
    method: 'post',
    data: { oldFileId, newFileId }
  })
}

/** 商务标记：选中的文件没有对应版本（左右均可） */
export function markBusiness(fileId) {
  return request({
    url: '/system/file/filematch/business',
    method: 'post',
    data: { fileId }
  })
}

export function unmatch(matchId) {
  return request({
    url: '/system/file/filematch/' + matchId,
    method: 'delete'
  })
}

/** 标新文件：新文件没有旧版需求表 */
export function markNewFile(fileId) {
  return request({
    url: '/system/file/filematch/newfile',
    method: 'post',
    data: { fileId }
  })
}

/** 隐藏配置：根路径下的直接子文件夹 */
export function listHideRoots() {
  return request({
    url: '/system/file/filematch/hide/roots',
    method: 'get'
  })
}

/** 隐藏配置：全量覆盖，folderIds 为空表示全部恢复显示 */
export function saveHide(folderIds) {
  return request({
    url: '/system/file/filematch/hide',
    method: 'post',
    data: { folderIds }
  })
}
