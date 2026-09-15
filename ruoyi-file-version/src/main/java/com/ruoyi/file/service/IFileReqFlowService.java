package com.ruoyi.file.service;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.file.domain.enums.ReqActionEnum;

/**
 * 需求状态流转服务
 * <p>
 * <b>需求流转状态的唯一写入口。</b>所有状态变更都必须经过这里，以便统一完成：
 * <ol>
 *     <li>合法性校验：按 {@link ReqActionEnum} 规定的起始状态与目标状态判定，非法跳转直接拒绝；</li>
 *     <li>并发与幂等：以「当前状态」为条件做 CAS 更新，重复提交或并发冲突都会被识别；</li>
 *     <li>留痕：写入 {@code sys_file_oper_log}，记录动作、操作人、时间与流转前后状态。</li>
 * </ol>
 *
 * @author ruoyi
 */
public interface IFileReqFlowService {

    /**
     * 查询需求当前的流转状态
     *
     * @param fileId 文件ID
     * @return 状态码（见 {@code ReqStatusEnum}）；文件不存在返回 null
     */
    String getStatus(String fileId);

    /**
     * 执行需求状态流转
     *
     * @param fileId 文件ID
     * @param action 流转动作，决定合法的起始状态与目标状态
     * @param remark 备注，写入业务日志（如审核意见）；可为空
     * @return 成功返回 {@code AjaxResult.success}；失败返回 {@code AjaxResult.error}，
     *         消息中会说明原因（状态不符 / 已被并发修改 / 文件不存在等）
     */
    AjaxResult changeStatus(String fileId, ReqActionEnum action, String remark);
}
