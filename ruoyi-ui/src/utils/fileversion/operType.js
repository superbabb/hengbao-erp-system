/**
 * 文件/需求模块的操作类型（oper_type）中文映射
 *
 * 【为什么需要】
 *
 * `sys_file_oper_log.oper_type` 存的是英文标识（如 `check_reject`）。
 * 时间线若直接渲染该字段，界面上就会冒出英文 —— 用户看到的是
 * 「check_reject」而不是「审核驳回」。
 *
 * 本模块把标识翻成中文，供「审核中心」「我的提交」等页面的时间线共用。
 *
 * 【取值来源】
 *
 *   - ReqActionEnum（状态机动作）：check_pass / check_reject / resubmit / archive / assign / finish
 *   - 文件与版本操作：upload / upload_version / replace_file / set_tag / move / download ...
 *   - 开发双线（T23、T24）：assign_group / assign_staff / dev_finish / dev_verify ...
 *   - 已下线功能的历史日志：close_lines（原「不再派发」，2026-10-09 按钮已删，日志仍留存）
 *
 * 【与 log/index.vue 的关系】
 *
 * 日志页另有一套映射（除名字外还含图标、配色），暂未合并到此处 ——
 * 那是已验收的功能，不在此次改动范围内。
 * 若后续要统一，把两边的表合并进本文件即可。
 */

/** oper_type → 中文名 */
export const OPER_TYPE_LABELS = {
  // —— 状态机动作（ReqActionEnum）——
  check_pass: '审核通过',
  check_reject: '审核驳回',
  resubmit: '重新提交',
  archive: '归档',
  assign: '派发',
  finish: '完成',

  // —— 文件与版本操作 ——
  upload: '上传',
  upload_version: '上传新版本',
  edit_req: '修改需求',
  verify_reject: '验收退回',
  replace_file: '替换附件',
  // 审核用户在需求表管理页按文件名匹配后替换已归档件（新增版本，旧版本留档）
  replace_archived: '替换归档件',
  set_tag: '设置标签',
  move: '修改路径',
  download: '下载',
  download_version: '下载版本',
  invalid: '作废',
  restore: '取消作废',
  invalid_version: '版本作废',
  restore_version: '版本恢复',
  delete_file: '删除文件',
  delete_version: '删除版本',
  // 2026-10-13 补：库里已有存量日志，原先未登记 → 会回退成「其他操作」
  delete: '删除文件',
  merge_out: '并入需求',

  // —— 开发双线（T23 / T24，部分尚未实现，先登记避免后续漏配）——
  assign_group: '派发到组',
  assign_staff: '派发到人',
  reassign_staff: '更换开发人员',
  rework: '返工',
  close_assign: '关闭派发',
  // 派发人员结束本线：后续工序标为「不适用」并结单
  end_line: '结束本线',
  dev_finish: '开发完成',
  dev_verify: '过程验收',

  // —— 已下线功能的历史日志（功能已删，日志仍在库里，时间线要能看懂）——
  close_lines: '停止派发'
}

/**
 * 取操作类型的中文名。
 * 未登记的类型一律回退为「其他操作」——**不把英文标识暴露给用户**。
 *
 * @param {string} operType 操作类型标识
 * @returns {string} 中文名
 */
export function operTypeLabel(operType) {
  if (!operType) {
    return '操作'
  }
  return OPER_TYPE_LABELS[operType] || '其他操作'
}

export default OPER_TYPE_LABELS
