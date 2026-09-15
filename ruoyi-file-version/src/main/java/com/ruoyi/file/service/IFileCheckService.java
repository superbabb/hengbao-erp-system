package com.ruoyi.file.service;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.file.domain.SysFileCheck;

import java.util.List;

/**
 * 上传审核服务
 * <p>
 * 负责「上传审核」环节：审核通过（10 待审核 → 30 审核通过）/ 驳回（10 → 20 已驳回），
 * 并写入 {@code sys_file_check} 留痕（一轮一行，不覆盖历史）。
 * <p>
 * 状态变更本身委托给 {@link IFileReqFlowService#changeStatus}（唯一写入口），
 * 本服务只负责补齐审核记录与参数校验。
 * <p>
 * 注意：这与「作废审核」是两套独立流程，权限标识也不同 ——
 * 本服务用 {@code system:file:check:*}，作废审核用 {@code system:file:audit:*}。
 *
 * @author ruoyi
 */
public interface IFileCheckService
{
    /** 审核结果：通过 */
    String RESULT_PASS = "1";

    /** 审核结果：驳回 */
    String RESULT_REJECT = "2";

    /**
     * 执行上传审核
     *
     * @param fileId      文件ID
     * @param checkResult 审核结果：1 通过 / 2 驳回
     * @param remark      审核意见（必填）
     * @return 结果
     */
    AjaxResult check(String fileId, String checkResult, String remark);

    /**
     * 查询某需求的全部审核记录（按审核时间正序，用于详情页时间线）
     *
     * @param fileId 文件ID
     * @return 审核记录集合
     */
    List<SysFileCheck> listByFileId(String fileId);

    /**
     * 查询某需求最新一条审核记录（用于列表页展示审核人 / 审核时间）
     *
     * @param fileId 文件ID
     * @return 审核记录；无记录返回 null
     */
    SysFileCheck latestByFileId(String fileId);
}
