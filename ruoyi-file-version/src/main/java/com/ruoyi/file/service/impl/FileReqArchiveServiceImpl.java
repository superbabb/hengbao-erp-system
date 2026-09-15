package com.ruoyi.file.service.impl;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.enums.ReqActionEnum;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.service.IFileReqArchiveService;
import com.ruoyi.file.service.IFileReqFlowService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    private IFileReqFlowService fileReqFlowService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult archive(String fileId, String remark)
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

        AjaxResult result = AjaxResult.success("归档成功");
        result.put("reqCode", reqCode);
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
