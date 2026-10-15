package com.ruoyi.file.service;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.file.domain.vo.ReqArchiveDTO;

/**
 * 需求归档服务
 * <p>
 * 归档是「审核通过 → 已归档」的流转（30 → 40）。归档成功后生成唯一需求编号
 * （{@code REQ-yyyyMMdd-0001}），需求进入需求库、内容锁定、可被派发。
 * <p>
 * 并发策略：先由 {@link IFileReqFlowService#changeStatus} 做 CAS 状态流转，
 * 再生成编号；撞号由唯一索引 {@code uk_sys_file_req_code} 兜底并重试。
 *
 * @author ruoyi
 */
public interface IFileReqArchiveService
{
    /**
     * 归档需求。
     * <p>
     * 新需求要求 {@code targetPath} / {@code projectName} / {@code tags} 必填；
     * 并入已有需求（{@code mergeIntoFileId} 非空）时路径与归属继承目标需求，上述三项不校验。
     *
     * @param dto 归档入参
     * @return 结果；成功时 data 中带需求编号
     */
    AjaxResult archive(ReqArchiveDTO dto);
}
