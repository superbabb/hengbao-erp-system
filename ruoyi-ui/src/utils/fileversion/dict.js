/**
 * 需求模块的枚举字典：编码 → 中文名 / 标签配色。
 *
 * 【四套状态码不能混用】
 *
 *   需求  10 待审核 / 20 已驳回 / 30 审核通过 / 40 已归档 / 50 开发中 / 60 已完成
 *   任务  10 待派发 / 20 进行中 / 30 待结单 / 40 已结单
 *   工序  0 待完成 / 1 待验收 / 2 已完成 / 9 不适用或已作废
 *   版本  10 待审核 / 20 已驳回 / 30 待归档 / 40 已归档
 *
 * 取值来源：ReqStatusEnum、FileAssignServiceImpl 的 TASK_* 常量、
 * 工序 sys_file_dev_process.status、sys_file_version.audit_status。
 *
 * 以前各页面各写一个 statusLabel，同名的实际是不同维度，容易读错，
 * 这里按维度分开命名。
 */

/* ================================================================
   支线 / 组 / 分类
   ================================================================ */

/** 支线编码 → 中文名。与后端 DevLineEnum.label 一致 */
export const LINE_LABELS = {
  system: '系统线',
  data: '数据组线',
  industrial_dev: '工业化·开发',
  industrial_test: '工业化·测试'
}

/**
 * 任务表「支线」列专用的一套文案。
 *
 * 与 LINE_LABELS 的差异：这里是按「组」的口径写的，
 * 且 industrial_test 显示为工序名「PPT测试」而非支线名。
 * 两套并存是历史遗留，统一前不要互换使用。
 */
export const TASK_LINE_LABELS = {
  system: '系统组',
  data: '数据组',
  industrial_dev: '工业化开发',
  industrial_test: 'PPT测试'
}

/**
 * 组编码 → 中文名。与后端 DevGroupEnum.label 一致。
 * develop 是已下线的开发组，历史数据仍在引用，保留映射。
 */
export const GROUP_LABELS = {
  data: '数据组',
  develop: '开发组',
  system: '系统组',
  industrial: '工业化组'
}

/** 组 → 下辖支线选项，label 与 LINE_LABELS 同源 */
export const GROUP_LINES = {
  system: [{ lineType: 'system', label: LINE_LABELS.system }],
  industrial: [
    { lineType: 'industrial_dev', label: LINE_LABELS.industrial_dev },
    { lineType: 'industrial_test', label: LINE_LABELS.industrial_test }
  ],
  data: [{ lineType: 'data', label: LINE_LABELS.data }]
}

/** 项目类型。派发页用长文案（下拉框），详情页用短文案（表格列） */
export const PROJECT_TYPES = [
  { value: 'A', label: 'A 类项目' },
  { value: 'B', label: 'B 类项目' },
  { value: 'C', label: 'C 类项目' },
  { value: 'D', label: 'D 类项目' }
]

/** 项目类型短文案，供表格列等空间有限处使用 */
export const PROJECT_TYPES_SHORT = [
  { value: 'A', label: 'A 类' },
  { value: 'B', label: 'B 类' },
  { value: 'C', label: 'C 类' },
  { value: 'D', label: 'D 类' }
]

/**
 * 需求分类。分类决定任务编号前缀：
 * BOXLABEL → QS，其余 → DS（见后端 buildNextTaskNo）。
 */
export const TASK_CATEGORIES = [
  { value: 'COMM', label: '通讯项目' },
  { value: 'SOCIAL', label: '社保项目' },
  { value: 'FINANCE', label: '金融项目' },
  { value: 'BOXLABEL', label: '箱盒贴' },
  { value: 'OTHER', label: '其它' }
]

/** 分类短文案，供表格列等空间有限处使用 */
export const TASK_CATEGORIES_SHORT = [
  { value: 'COMM', label: '通讯' },
  { value: 'SOCIAL', label: '社保' },
  { value: 'FINANCE', label: '金融' },
  { value: 'BOXLABEL', label: '箱盒贴' },
  { value: 'OTHER', label: '其它' }
]

/* ================================================================
   编码 → 中文
   ================================================================ */

/** 支线编码 → 中文名 */
export function lineLabel(code) {
  return LINE_LABELS[code] || code || '--'
}

/**
 * 支线编码 → 任务表「支线」列的中文名（TASK_LINE_LABELS 版）。
 *
 * 与 lineLabel 的区别仅在文案，见 TASK_LINE_LABELS 的说明。
 * 任务列表类页面用它，详情页、派发页用 lineLabel。
 */
export function taskLineLabel(code) {
  return TASK_LINE_LABELS[code] || code || '--'
}

/** 组编码 → 中文名 */
export function groupLabel(code) {
  return GROUP_LABELS[code] || code || '--'
}

/**
 * 分类编码 → 中文名。
 *
 * @param {string} code   分类码
 * @param {boolean} short 用短文案（表格列）
 */
export function categoryLabel(code, short) {
  const list = short ? TASK_CATEGORIES_SHORT : TASK_CATEGORIES
  const hit = list.find(c => c.value === code)
  return hit ? hit.label : (code || '--')
}

/* ================================================================
   四套状态：各自独立的 label / type
   ================================================================ */

/** 需求状态（10~60）→ 中文名 */
export function reqStatusLabel(s) {
  return {
    '10': '待审核', '20': '已驳回', '30': '审核通过',
    '40': '已归档', '50': '开发中', '60': '已完成'
  }[s] || '--'
}

/** 需求状态 → el-tag 类型 */
export function reqStatusType(s) {
  return {
    '10': 'warning', '20': 'danger', '30': 'warning',
    '40': 'info', '50': 'primary', '60': 'success'
  }[s] || 'info'
}

/** 任务状态（10~40）→ 中文名 */
export function taskStatusLabel(s) {
  return { '10': '待派发', '20': '进行中', '30': '待结单', '40': '已结单' }[s] || s || '--'
}

/** 任务状态 → el-tag 类型 */
export function taskStatusType(s) {
  return { '10': 'info', '20': 'primary', '30': 'warning', '40': 'success' }[s] || 'info'
}

/**
 * 工序状态（0/1/2/9）→ 中文名。
 *
 * 9 有两种来源，靠工序备注区分：
 *   派发人员结束本线时补建的占位 —— 「不适用」
 *   历史强行关闭 —— 「已作废」
 *
 * @param {string} s   工序状态
 * @param {object} row 工序记录，用于区分 9 的两种来源；不传时按「已作废」处理
 */
export function processStatusLabel(s, row) {
  if (s === '9') {
    return (row && /^【不适用】/.test(row.devRemark || '')) ? '不适用' : '已作废'
  }
  return { '0': '待完成', '1': '待验收', '2': '已完成' }[s] || s || '--'
}

/** 工序状态 → el-tag 类型 */
export function processStatusType(s, row) {
  if (s === '9') {
    return (row && /^【不适用】/.test(row.devRemark || '')) ? 'info' : 'danger'
  }
  return { '0': 'warning', '1': 'primary', '2': 'success' }[s] || 'info'
}

/** 版本审核状态（10~40）→ 中文名 */
export function versionStatusLabel(status) {
  return { '10': '待审核', '20': '已驳回', '30': '待归档', '40': '已归档' }[status] || status || '--'
}

/** 版本审核状态 → el-tag 类型 */
export function versionStatusType(status) {
  return { '10': 'warning', '20': 'danger', '30': 'primary', '40': 'success' }[status] || 'info'
}
