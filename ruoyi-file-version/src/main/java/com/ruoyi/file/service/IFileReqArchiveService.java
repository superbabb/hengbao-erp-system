package com.ruoyi.file.service;

import com.ruoyi.common.core.domain.AjaxResult;

/**
 * 需求归档服务
 * <p>
 * 归档是「审核通过 → 已归档」的流转（30 → 40）。归档成功后生成唯一需求编号
 * （{@code REQ-yyyyMMdd-0001}），需求进入需求库、内容锁定、可被派发。
 * <p>
 * <b>并发策略</b>：先由 {@link IFileReqFlowService#changeStatus} 做 CAS 状态流转
 * （保证并发下只有一个请求能从 30 到 40），再生成编号；写入时若与其它请求撞号，
 * 由唯一索引 {@code uk_sys_file_req_code} 兜底并重试。
 *
 * @author ruoyi
 */
public interface IFileReqArchiveService
{
    /**
     * 归档需求
     *
     * @param fileId 需求ID
     * @param remark 备注（可选）
     * @return 结果；成功时 data 中带生成的编号
     */
    AjaxResult archive(String fileId, String remark);
}
