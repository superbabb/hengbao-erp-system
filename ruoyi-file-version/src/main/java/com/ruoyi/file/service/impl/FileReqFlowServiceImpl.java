package com.ruoyi.file.service.impl;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.enums.ReqActionEnum;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.service.IFileOperLogService;
import com.ruoyi.file.service.IFileReqFlowService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 需求状态流转服务实现
 * <p>
 * 设计要点：
 * <ol>
 *     <li><b>单一入口</b>：只暴露 {@link #changeStatus}，不提供"直接设置状态"的方法，
 *         调用方无法绕过校验；</li>
 *     <li><b>CAS 更新</b>：以当前状态为条件更新（{@code where file_id = ? and audit_status = ?}），
 *         并发下只有一方能成功，另一方拿到"状态已变更"提示，天然幂等；</li>
 *     <li><b>日志容错</b>：业务日志写入失败不影响流转结果，仅记录错误日志。</li>
 * </ol>
 *
 * @author ruoyi
 */
@Service
public class FileReqFlowServiceImpl implements IFileReqFlowService {

    private static final Logger log = LoggerFactory.getLogger(FileReqFlowServiceImpl.class);

    /**
     * 历史数据缺少流转状态时的兜底值。
     * 与数据库变更脚本第 5 节的数据迁移口径保持一致 —— 存量文件均视为「已归档」。
     */
    private static final String FALLBACK_STATUS = ReqStatusEnum.ARCHIVED.getCode();

    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private IFileOperLogService fileOperLogService;

    @Override
    public String getStatus(String fileId) {
        if (StringUtils.isEmpty(fileId)) {
            return null;
        }
        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        if (fileManage == null) {
            return null;
        }
        return normalizeStatus(fileManage);
    }

    @Override
    public AjaxResult changeStatus(String fileId, ReqActionEnum action, String remark) {
        if (StringUtils.isEmpty(fileId)) {
            return AjaxResult.error("文件ID不能为空");
        }
        if (action == null) {
            return AjaxResult.error("流转动作不能为空");
        }

        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        if (fileManage == null) {
            return AjaxResult.error("文件不存在");
        }

        String currentStatus = normalizeStatus(fileManage);
        ReqStatusEnum from = action.getFrom();
        ReqStatusEnum to = action.getTo();

        // 前置校验：当前状态必须等于动作允许的起始状态
        if (!from.getCode().equals(currentStatus)) {
            return AjaxResult.error("操作失败：" + action.getLabel()
                    + " 要求当前状态为「" + from.getLabel() + "」，"
                    + "但实际为「" + ReqStatusEnum.labelOf(currentStatus) + "」，状态可能已被变更");
        }

        // CAS 更新：并发场景下若状态已被他人改动，影响行数为 0
        int rows = fileManageMapper.updateAuditStatusCas(fileId, currentStatus, to.getCode());
        if (rows == 0) {
            return AjaxResult.error("操作失败：状态已被他人变更，请刷新后重试");
        }

        /*
         * T28 补丁（2026-09-23）：同步「最新版本」的审核状态。
         *
         * 审核与归档在各自服务里已经双写过，但其余流转（RESUBMIT / ASSIGN /
         * FINISH / REWORK）只经过这里，只改了文件级 —— 于是 RESUBMIT 之后
         * 文件级是 10 而版本级仍是 20，表现为「重新提交后仍列在已驳回池里」。
         *
         * 在这里统一补齐：对已经双写过的动作是幂等的（值相同，不会覆盖成错值）。
         */
        fileManageMapper.updateLatestVersionAuditStatus(fileId, to.getCode());

        writeFlowLog(fileManage, action, currentStatus, to.getCode(), remark);
        return AjaxResult.success(action.getLabel() + "成功");
    }

    /**
     * 读取流转状态。
     * 历史数据若缺少 audit_status（未执行数据迁移），按「已归档」兜底并告警，避免流程整体不可用。
     */
    private String normalizeStatus(FileManage fileManage) {
        String status = fileManage.getAuditStatus();
        if (StringUtils.isEmpty(status)) {
            log.warn("文件 {} 缺少流转状态(audit_status)，已按「已归档」兜底处理，请确认数据迁移是否执行",
                    fileManage.getFileId());
            return FALLBACK_STATUS;
        }
        if (ReqStatusEnum.of(status) == null) {
            log.warn("文件 {} 的流转状态 [{}] 不在字典 req_status 取值范围内",
                    fileManage.getFileId(), status);
        }
        return status;
    }

    /**
     * 写流转业务日志（含流转前后状态）。日志为辅助留痕，失败不影响流转结果。
     */
    private void writeFlowLog(FileManage fileManage, ReqActionEnum action,
                              String beforeStatus, String afterStatus, String remark) {
        try {
            fileOperLogService.insertFileOperLog(fileManage, action.getOperType(), null, null,
                    remark, beforeStatus, afterStatus);
        } catch (Exception e) {
            log.error("写需求流转业务日志失败：fileId={}, action={}",
                    fileManage.getFileId(), action.getOperType(), e);
        }
    }
}
