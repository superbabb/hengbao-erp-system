package com.ruoyi.file.service;

import com.ruoyi.common.core.domain.AjaxResult;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 需求修改服务
 * <p>
 * 覆盖「审核前修改」这一环节：在 <b>10 待审核 / 20 已驳回</b> 状态下，
 * 允许修改元数据（标签）与附件，并支持驳回后重新提交（20 → 10）。
 * <p>
 * 状态一旦离开这两个状态（审核通过及以后），内容即锁定，本服务一律拒绝。
 * <p>
 * <b>为什么替换附件必须走这里</b>：普通上传入口会用
 * {@code findExistingFile} 做同名校验（查 {@code sys_file} 表，与磁盘无关），
 * 驳回后重新上传同名文件会被拦截。因此「重新提交」只能通过替换原记录的附件完成，
 * 不能新建一条记录。
 * <p>
 * 权限：{@code system:file:req:edit}；商务角色仅能修改本人上传的需求，技术角色可改全部。
 *
 * @author ruoyi
 */
public interface IFileReqEditService
{
    /**
     * 替换需求附件（10 / 20 状态下）
     *
     * @param file   新附件
     * @param fileId 需求ID
     * @return 结果
     */
    AjaxResult replaceFile(MultipartFile file, String fileId);

    /**
     * 修改需求标签（10 / 20 状态下）
     *
     * @param fileId 需求ID
     * @param tags   标签（业务类型字典值）
     * @return 结果
     */
    AjaxResult updateTags(String fileId, List<String> tags);

    /**
     * 驳回后重新提交（20 已驳回 → 10 待审核）
     *
     * @param fileId 需求ID
     * @param remark 说明（可选）
     * @return 结果
     */
    AjaxResult resubmit(String fileId, String remark);
}
