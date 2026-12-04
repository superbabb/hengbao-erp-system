/**
 * 服务端排序：把 Element 的 sort-change 事件写进分页查询参数。
 *
 * cols 是「列 prop → SQL 列名」白名单，只有登记过的列才上报，
 * 未登记的列一律不参与排序，避免拼出查询里不存在的列。
 * 取消排序（order 为空）时清空参数，让后端回落到 mapper 自带的 order by。
 *
 * @param {Object} query 分页查询对象，需含 pageNum / pageSize
 * @param {Object} sort  el-table sort-change 的事件参数 { prop, order }
 * @param {Object} cols  列白名单，形如 { updateTime: 'sf.update_time' }
 */
export function applyTableSort(query, sort, cols) {
  const col = sort && sort.order ? cols[sort.prop] : null
  query.orderByColumn = col || null
  query.isAsc = col ? (sort.order === 'ascending' ? 'asc' : 'desc') : null
  query.pageNum = 1
}

/** 空值一律排在末尾，不论升降序 */
function isBlank(v) {
  return v === null || v === undefined || v === ''
}

/**
 * 码值比较：状态 / 标志位这类列存的是码值，展示才是中文。
 * 按码值字符串比，空值排末尾。
 */
export function compareCode(a, b) {
  if (isBlank(a) && isBlank(b)) return 0
  if (isBlank(a)) return 1
  if (isBlank(b)) return -1
  return String(a).localeCompare(String(b))
}

/**
 * 内存排序：全部数据都在前端、但表格只渲染其中一段时用它。
 * 必须排源数组再切片，否则只排到已渲染的部分。
 * 数字按数值比，空值固定在末尾。
 *
 * @param {Array} rows  待排序数组，原地修改
 * @param {string} prop 行字段名
 * @param {string} order 'ascending' | 'descending'，其余值不排
 * @returns {Array} rows
 */
export function sortRows(rows, prop, order) {
  if (!Array.isArray(rows) || !prop || !order) {
    return rows
  }
  const dir = order === 'ascending' ? 1 : -1
  rows.sort((a, b) => {
    const va = a ? a[prop] : null
    const vb = b ? b[prop] : null
    if (isBlank(va) && isBlank(vb)) return 0
    if (isBlank(va)) return 1
    if (isBlank(vb)) return -1
    const na = Number(va)
    const nb = Number(vb)
    if (!Number.isNaN(na) && !Number.isNaN(nb)) {
      return (na - nb) * dir
    }
    return String(va).localeCompare(String(vb), 'zh-CN') * dir
  })
  return rows
}
