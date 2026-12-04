import request from '@/utils/request'

// 获取连接池信息
export function getPool() {
  return request({
    url: '/monitor/pool',
    method: 'get'
  })
}
