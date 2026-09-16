package com.ruoyi.file.service.impl;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.domain.enums.ReqActionEnum;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.mapper.FileVersionMapper;
import com.ruoyi.file.service.IFileManageService;
import com.ruoyi.file.service.IFileOperLogService;
import com.ruoyi.file.service.IFileReqArchiveService;
import com.ruoyi.file.service.IFileReqFlowService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 需求归档服务实现
 *
 * @author ruoyi
 */
@Slf4j
@Service
public class FileReqArchiveServiceImpl implements IFileReqArchiveService
{
    /** 编号前缀 */
    private static final String CODE_PREFIX = "REQ-";

    /** 日期格式（编号中段） */
    private static final String DATE_PATTERN = "yyyyMMdd";

    /** 序号位数 */
    private static final int SEQ_WIDTH = 4;

    /** 撞号重试次数 */
    private static final int MAX_RETRY = 5;

    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private FileVersionMapper fileVersionMapper;

    @Autowired
    private IFileReqFlowService fileReqFlowService;

    @Autowired
    private IFileOperLogService fileOperLogService;

    /**
     * 归档时调整路径复用它 —— 路径规范化与同名冲突检测都已在其中，不重复实现。
     * 它内部的更新走同一个事务（archive 上有 @Transactional），任一步失败会一起回滚。
     */
    @Autowired
    private IFileManageService fileManageService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult archive(String fileId, String remark, String targetPath)
    {
        if (StringUtils.isEmpty(fileId))
        {
            return AjaxResult.error("文件ID不能为空");
        }
        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        if (fileManage == null)
        {
            return AjaxResult.error("需求不存在");
        }
        if ("1".equals(fileManage.getIsFolder()))
        {
            return AjaxResult.error("文件夹不支持归档");
        }

        /*
         * T28：先判断是否存在「审核通过待归档」的**版本**。
         *
         * 已归档需求提交新版本后，新版本审核通过（版本级 30），但其文件级状态仍是 40，
         * 不符合下面「30 → 40」的文件级流转条件。此时应归档**版本**：
         * 把版本置 40 并设为当前版本，同步主表文件名与路径，**文件级状态保持不动**。
         */
        List<FileVersion> passedVersions = fileVersionMapper.selectPassedVersionListByFileId(fileId);
        if (passedVersions != null && !passedVersions.isEmpty())
        {
            return archiveVersion(passedVersions.get(0), fileManage, remark);
        }

        if (StringUtils.isNotEmpty(fileManage.getReqCode()))
        {
            return AjaxResult.error("该需求已归档，编号为 " + fileManage.getReqCode());
        }

        // 1. 先做状态流转。CAS 保证并发下只有一个请求能从 30 走到 40，
        //    状态不符（未审核通过）或已被他人归档都会在此被拦下。
        AjaxResult flowResult = fileReqFlowService.changeStatus(fileId, ReqActionEnum.ARCHIVE, remark);
        if (!isSuccess(flowResult))
        {
            return flowResult;
        }

        // 2. 生成并写入编号。撞号由唯一索引 uk_sys_file_req_code 拦截，捕获后换号重试。
        String reqCode = null;
        for (int attempt = 0; attempt < MAX_RETRY; attempt++)
        {
            String candidate = nextReqCode();
            try
            {
                fileManageMapper.updateReqCode(fileId, candidate);
                reqCode = candidate;
                break;
            }
            catch (Exception e)
            {
                log.warn("需求编号写入冲突，重试 {}/{}，候选编号：{}", attempt + 1, MAX_RETRY, candidate);
            }
        }
        if (reqCode == null)
        {
            // 抛异常让事务回滚：状态退回 30，避免出现「已归档但没有编号」的脏数据
            throw new RuntimeException("需求编号生成失败，请重试");
        }

        // 3. 归档同时调整路径（可选）。
        //    路径改不了就整体回滚 —— 归档是带唯一编号的动作，
        //    留下「已归档但没搬到指定目录」的中间态比直接失败更麻烦：
        //    用户会以为已经搬过了，而编号已占用，重试也无法重来。
        if (StringUtils.isNotEmpty(targetPath))
        {
            AjaxResult moveResult = fileManageService.moveFile(fileId, targetPath);
            if (!isSuccess(moveResult))
            {
                throw new RuntimeException(String.valueOf(moveResult.get("msg")));
            }
        }

        AjaxResult result = AjaxResult.success("归档成功");
        result.put("reqCode", reqCode);
        return result;
    }
    /**
     * 归档「版本」——T28：已归档需求提交并审核通过的新版本。
     * <p>
     * 与首次归档（文件级 30 → 40）的区别：
     * <ul>
     *     <li>流转发生在**版本级**（30 → 40），**文件级状态保持 40 不动**；</li>
     *     <li>**不重新生成需求编号** —— 编号在首次归档时已生成，各版本共享；</li>
     *     <li>归档同时把新版本**设为当前版本**，并同步主表文件名与路径。
     *         这一步必须在归档时才做：待审核期间旧版本必须仍是对外展示的当前版本。</li>
     * </ul>
     *
     * @param version    审核通过待归档的版本
     * @param fileManage 所属需求
     * @param remark     备注
     * @return 结果
     */
    private AjaxResult archiveVersion(FileVersion version, FileManage fileManage, String remark)
    {
        String fileId = fileManage.getFileId();

        // 1. 版本 30 → 40
        fileVersionMapper.updateVersionAuditStatus(version.getVersionId(), ReqStatusEnum.ARCHIVED.getCode());

        // 2. 新版本从此成为当前版本（更新前旧版本一直是当前版本，对外展示不受影响）
        fileVersionMapper.setVersionCurrent(version.getVersionId(), fileId);

        // 3. 同步主表：文件名、物理路径、大小
        //    项目下载页的展示与下载均依据主表，此处同步后即指向新版本
        FileManage update = new FileManage();
        update.setFileId(fileId);
        update.setFileName(version.getOriginalName());
        update.setFilePath(version.getFilePath());
        update.setFileSize(version.getFileSize());
        update.setUpdateBy(SecurityUtils.getUsername());
        update.setUpdateTime(DateUtils.getNowDate());
        fileManageMapper.updateFileManage(update);

        // 4. 文件级状态保持 40，req_code 沿用既有编号

        // 5. 业务日志（带 versionId，时间线可区分版本）
        fileOperLogService.insertFileOperLog(fileManage, "archive", version.getVersionId(),
                version.getVersionNumber(), "新版本归档：" + version.getVersionName()
                        + (StringUtils.isEmpty(remark) ? "" : "，" + remark),
                ReqStatusEnum.PASSED.getCode(), ReqStatusEnum.ARCHIVED.getCode());

        AjaxResult result = AjaxResult.success("新版本已归档");
        result.put("reqCode", fileManage.getReqCode());
        return result;
    }

    /**
     * 生成下一个编号：{@code REQ-yyyyMMdd-0001}
     * <p>
     * 取当天已存在的最大编号并 +1。这里读到的值可能已被其它请求抢先使用，
     * 但写入时的唯一索引会拦住冲突，由调用方重试。
     */
    private String nextReqCode()
    {
        String prefix = CODE_PREFIX + DateUtils.dateTimeNow(DATE_PATTERN) + "-";
        String maxCode = fileManageMapper.selectMaxReqCode(prefix);
        int seq = 1;
        if (StringUtils.isNotEmpty(maxCode) && maxCode.length() > prefix.length())
        {
            try
            {
                seq = Integer.parseInt(maxCode.substring(prefix.length())) + 1;
            }
            catch (NumberFormatException e)
            {
                log.warn("已有需求编号序号无法解析，从 1 重新计数：{}", maxCode);
            }
        }
        return prefix + String.format("%0" + SEQ_WIDTH + "d", seq);
    }

    /**
     * 判断流转服务返回的结果是否成功
     */
    private boolean isSuccess(AjaxResult result)
    {
        if (result == null)
        {
            return false;
        }
        Object code = result.get(AjaxResult.CODE_TAG);
        return code != null && "200".equals(String.valueOf(code));
    }
}
