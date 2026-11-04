import request from '@/utils/request'

// 拉取本人未读通知
export function getUnreadNotices() {
  return request({
    url: '/system/notice/unread',
    method: 'get'
  })
}

// 按ID标记已读
export function markNoticesRead(ids) {
  return request({
    url: '/system/notice/read',
    method: 'put',
    data: { ids }
  })
}

// 全部标记已读
export function markAllNoticesRead() {
  return request({
    url: '/system/notice/readAll',
    method: 'put'
  })
}
