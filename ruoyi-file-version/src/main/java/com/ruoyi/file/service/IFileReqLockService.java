package com.ruoyi.file.service;

import com.ruoyi.common.core.domain.AjaxResult;

/**
 * 需求「归档锁定」校验服务
 * <p>
 * <b>规则</b>：需求一旦归档（{@code audit_status &gt;= '40'}），其内容与附件即只读，
 * 想修改只能重新走上传流程。本服务是这条规则的唯一判定入口，供各写操作接口调用。
 * <p>
 * <b>为什么需要它</b>：T8 的「修改需求」服务已在 Service 层校验了 10/20 状态，
 * 但版本、标签、移动、删除等入口绕过了那条校验 —— 归档需求仍能上传新版本、
 * 改标签、删版本。本服务把这些旁路一并堵上。
 * <p>
 * <b>允许的操作</b>：需求级「作废 / 取消作废」不在锁定范围内
 * （方案 3.2 状态表明确 40 已归档允许「作废」）。它改的是 {@code delete_flag}
 * 业务状态，不是内容；而版本级操作属于附件层面的改动，一律锁定。
 * <p>
 * <b>历史数据兜底</b>：{@code audit_status} 为空视为「已归档」，
 * 与 {@code FileReqFlowServiceImpl.normalizeStatus} 的口径保持一致。
 *
 * @author ruoyi
 */
public interface IFileReqLockService
{
    /**
     * 校验单个文件是否可修改
     *
     * @param fileId 文件ID
     * @return 被锁定时返回错误结果（含原因）；可修改或对象不存在时返回 null
     */
    AjaxResult checkUnlocked(String fileId);

    /**
     * 批量校验多个文件
     * <p>
     * 用于删除、批量操作等场景：只要有一个被锁定就整体拒绝，
     * 错误信息中会指明是哪一个需求。
     *
     * @param fileIds 文件ID数组
     * @return 有任一被锁定时返回错误结果；全部可修改返回 null
     */
    AjaxResult checkUnlocked(String[] fileIds);

    /**
     * 校验文件夹是否可删除
     * <p>
     * 文件夹自身没有流转状态（{@code audit_status} 为 null）故被豁免，
     * 但删除文件夹会级联删除其下全部内容，因此需要递归检查子孙文件，
     * 只要其中存在已归档需求就拒绝，避免绕过文件级校验。
     *
     * @param folderId 文件夹ID
     * @return 子孙中存在锁定需求时返回错误结果；否则返回 null
     */
    AjaxResult checkFolderUnlocked(String folderId);
}
