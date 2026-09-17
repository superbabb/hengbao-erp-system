package com.ruoyi.file.service;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.file.domain.vo.ReqArchiveDTO;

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
     * 归档需求。
     * <p>
     * 2026-09-17 起归档必须落实归属（原来是「带可选路径」）：
     * <ul>
     *   <li>**新需求**：{@code targetPath} / {@code projectName} / {@code tags} 均为必填 ——
     *       提交人在「我的提交」页上传时只填文件名，这些信息只有审核这一关能补；</li>
     *   <li>**并入已有需求**（{@code mergeIntoFileId} 非空）：路径与归属都继承目标需求，
     *       上述三项不校验、也不覆盖目标需求的值。</li>
     * </ul>
     *
     * @param dto 归档入参
     * @return 结果；成功时 data 中带需求编号
     */
    AjaxResult archive(ReqArchiveDTO dto);
}
