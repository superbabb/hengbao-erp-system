/**
 * 需求模块的通用格式化函数。
 */

/**
 * 开发人员展示：昵称（账号）。
 *
 * 昵称缺失或与账号相同时只显示一次，避免「丰鹏飞（丰鹏飞）」。
 * 两者都缺失时显示 --。
 *
 * @param {string} account 账号
 * @param {string} nick    昵称
 * @returns {string} 形如「汤炳俊（D4164）」
 */
export function devLabel(account, nick) {
  const a = (account || '').trim()
  const n = (nick || '').trim()
  if (!a && !n) {
    return '--'
  }
  if (!n || n === a) {
    return a || n
  }
  return n + (a ? '（' + a + '）' : '')
}

/**
 * 文件大小：1024 进制，保留 3 位有效数字，如「1.23 MB」。
 *
 * @param {number|string} size 字节数
 * @returns {string}
 */
export function formatFileSize(size) {
  if (!size) {
    return '0 B'
  }
  const k = 1024
  const units = ['B', 'KB', 'MB', 'GB']
  const i = Math.floor(Math.log(size) / Math.log(k))
  return (size / Math.pow(k, i)).toPrecision(3) + ' ' + units[i]
}
