package com.ruoyi.file.service;

import com.ruoyi.common.core.domain.AjaxResult;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 需求修改服务
 * <p>
 * 覆盖「审核前修改」：在 10 待审核 / 20 已驳回 状态下允许修改元数据（标签）与附件，
 * 并支持驳回后重新提交（20 → 10）。状态离开这两个状态后内容锁定，一律拒绝。
 * <p>
 * 权限：{@code system:file:req:edit}；商务角色仅能修改本人上传的需求，技术角色可改全部。
 *
 * @author ruoyi
 */
public interface IFileReqEditService
{
    /**
     * 一次性提交修改（标签 + 附件，可选状态流转）——「修改需求」弹窗的唯一提交入口。
     * <p>
     * 状态必须是 10 待审核或 20 已驳回；20 已驳回必须提供新附件，
     * 10 待审核可不换附件；状态 20 提交成功后流转为 10，状态 10 提交后状态不变。
     *
     * @param file   新附件；null 表示不更换附件
     * @param fileId 需求ID
     * @param tags   标签（业务类型字典值）；null 表示不改标签，空列表表示清空
     * @param remark 说明（可选），写入流转日志
     * @return 结果
     */
    AjaxResult submitChange(MultipartFile file, String fileId, List<String> tags, String remark);

    /**
     * 替换需求附件（10 / 20 状态下），供 {@link #submitChange} 内部复用。
     *
     * @param file   新附件
     * @param fileId 需求ID
     * @return 结果
     */
    AjaxResult replaceFile(MultipartFile file, String fileId);

    /**
     * 修改需求标签（10 / 20 状态下），供 {@link #submitChange} 内部复用。
     *
     * @param fileId 需求ID
     * @param tags   标签（业务类型字典值）
     * @return 结果
     */
    AjaxResult updateTags(String fileId, List<String> tags);

    /**
     * 驳回后重新提交（20 已驳回 → 10 待审核），供 {@link #submitChange} 内部复用。
     *
     * @param fileId 需求ID
     * @param remark 说明（可选）
     * @return 结果
     */
    AjaxResult resubmit(String fileId, String remark);
}
