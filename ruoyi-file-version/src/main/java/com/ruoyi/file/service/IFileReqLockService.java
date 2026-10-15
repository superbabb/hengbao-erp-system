package com.ruoyi.file.service;

import com.ruoyi.common.core.domain.AjaxResult;

/**
 * 需求「归档锁定」校验服务
 * <p>
 * 规则：需求一旦归档（{@code audit_status &gt;= '40'}），其内容与附件即只读，
 * 想修改只能重新走上传流程。本服务是该规则的唯一判定入口，供各写操作接口调用。
 * <p>
 * 需求级「作废 / 取消作废」不在锁定范围内，它改的是 {@code delete_flag} 业务状态；
 * 版本级操作属于附件层面的改动，一律锁定。
 * <p>
 * {@code audit_status} 为空时视为「已归档」。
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
     * 批量校验多个文件：只要有一个被锁定就整体拒绝，错误信息指明是哪一个需求。
     *
     * @param fileIds 文件ID数组
     * @return 有任一被锁定时返回错误结果；全部可修改返回 null
     */
    AjaxResult checkUnlocked(String[] fileIds);

    /**
     * 校验文件夹是否可删除：递归检查子孙文件，子孙中存在已归档需求即拒绝。
     *
     * @param folderId 文件夹ID
     * @return 子孙中存在锁定需求时返回错误结果；否则返回 null
     */
    AjaxResult checkFolderUnlocked(String folderId);
}
