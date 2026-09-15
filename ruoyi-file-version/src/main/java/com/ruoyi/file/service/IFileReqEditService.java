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
     * 一次性提交修改（标签 + 附件，可选状态流转）
     * <p>
     * 这是「修改需求」弹窗的<b>唯一提交入口</b>。原先的 replaceFile / updateTags /
     * resubmit 三个入口会在被调用的瞬间就落库落盘，导致「未确认就已生效」；
     * 本方法把三步收进同一个事务，由前端二次确认后一次性触发。
     * <p>
     * 规则：
     * <ul>
     *     <li>状态必须是 10 待审核或 20 已驳回；</li>
     *     <li><b>20 已驳回必须提供新附件</b> —— 驳回时物理文件已被删除
     *         （T7 的设计），不换附件会导致「状态可下载但文件不存在」；</li>
     *     <li>10 待审核可以不换附件，只改标签；</li>
     *     <li>状态 20 提交成功后流转为 10 待审核；状态 10 提交后<b>状态不变</b>，
     *         继续等待审核。</li>
     * </ul>
     *
     * @param file   新附件；null 表示不更换附件
     * @param fileId 需求ID
     * @param tags   标签（业务类型字典值）；null 表示不改标签，空列表表示清空
     * @param remark 说明（可选），写入流转日志
     * @return 结果
     */
    AjaxResult submitChange(MultipartFile file, String fileId, List<String> tags, String remark);

    /**
     * 替换需求附件（10 / 20 状态下）
     * <p>
     * 供 {@link #submitChange} 内部复用，不再对外暴露 HTTP 接口。
     *
     * @param file   新附件
     * @param fileId 需求ID
     * @return 结果
     */
    AjaxResult replaceFile(MultipartFile file, String fileId);

    /**
     * 修改需求标签（10 / 20 状态下）
     * <p>
     * 供 {@link #submitChange} 内部复用，不再对外暴露 HTTP 接口。
     *
     * @param fileId 需求ID
     * @param tags   标签（业务类型字典值）
     * @return 结果
     */
    AjaxResult updateTags(String fileId, List<String> tags);

    /**
     * 驳回后重新提交（20 已驳回 → 10 待审核）
     * <p>
     * 供 {@link #submitChange} 内部复用，不再对外暴露 HTTP 接口。
     *
     * @param fileId 需求ID
     * @param remark 说明（可选）
     * @return 结果
     */
    AjaxResult resubmit(String fileId, String remark);
}
