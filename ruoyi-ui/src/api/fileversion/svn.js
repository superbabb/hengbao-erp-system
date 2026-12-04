import request from '@/utils/request'

// SVN 资源代理：工业化组产出物在 VisualSVN，这里走后端代理，凭据不下发前端

export function svnPing() {
  return request({
    url: '/system/file/svn/ping',
    method: 'get'
  })
}

// 从工序备注里抽出地址
export function svnRemark(remark) {
  return request({
    url: '/system/file/svn/remark',
    method: 'get',
    params: { remark }
  })
}

// 列目录
export function svnList(url) {
  return request({
    url: '/system/file/svn/list',
    method: 'get',
    params: { url }
  })
}

// 压缩包清单
export function svnArchive(url) {
  return request({
    url: '/system/file/svn/archive',
    method: 'get',
    params: { url }
  })
}

// 文本预览
export function svnText(url) {
  return request({
    url: '/system/file/svn/text',
    method: 'get',
    params: { url }
  })
}

// 下载 / 内联地址：直接给 <a href> 或 <iframe src> 用，带 token 会由拦截器处理不便，
// 所以前端用 axios 取 blob 再落地，见组件内 downloadBlob
export function svnDownloadBlob(url, inline) {
  return request({
    url: '/system/file/svn/download',
    method: 'get',
    params: { url, inline: inline ? 1 : 0 },
    responseType: 'blob'
  })
}
