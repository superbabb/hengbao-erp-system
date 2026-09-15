package com.ruoyi.file.service.impl;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.domain.SysFileCheck;
import com.ruoyi.file.domain.enums.ReqActionEnum;
import com.ruoyi.file.mapper.SysFileCheckMapper;
import com.ruoyi.file.service.IFileCheckService;
import com.ruoyi.file.service.IFileReqFlowService;
import com.ruoyi.file.service.IFileVersionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.util.Date;
import java.util.List;

/**
 * 上传审核服务实现
 *
 * @author ruoyi
 */
@Service
public class FileCheckServiceImpl implements IFileCheckService
{
    private static final Logger log = LoggerFactory.getLogger(FileCheckServiceImpl.class);

    @Autowired
    private IFileReqFlowService fileReqFlowService;

    @Autowired
    private SysFileCheckMapper sysFileCheckMapper;

    @Autowired
    private IFileVersionService fileVersionService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult check(String fileId, String checkResult, String remark)
    {
        if (StringUtils.isEmpty(fileId))
        {
            return AjaxResult.error("文件ID不能为空");
        }
        if (!RESULT_PASS.equals(checkResult) && !RESULT_REJECT.equals(checkResult))
        {
            return AjaxResult.error("审核结果不合法");
        }
        // 审核意见必填：前端会校验，后端再兜底一次（需求文档明确要求）
        if (StringUtils.isEmpty(remark))
        {
            return AjaxResult.error("审核意见不能为空");
        }

        ReqActionEnum action = RESULT_PASS.equals(checkResult)
                ? ReqActionEnum.CHECK_PASS
                : ReqActionEnum.CHECK_REJECT;

        // 状态流转：合法性校验（仅 10 待审核可审）、CAS 并发保护、业务日志，均在此完成。
        // 若状态不符或已被并发修改，这里直接返回失败，不再写审核记录。
        AjaxResult flowResult = fileReqFlowService.changeStatus(fileId, action, remark);
        if (!isSuccess(flowResult))
        {
            return flowResult;
        }

        // 追加一行审核记录。同一需求多轮审核会累积多行，历史不丢
        // （驳回后修改并重新提交，再次审核时再追加新行）。
        SysFileCheck record = new SysFileCheck();
        record.setCheckId(IdUtil.getSnowflakeNextIdStr());
        record.setFileId(fileId);
        record.setCheckResult(checkResult);
        record.setCheckRemark(remark);
        record.setBeforeStatus(action.getFrom().getCode());
        record.setAfterStatus(action.getTo().getCode());
        record.setCheckBy(SecurityUtils.getUsername());
        record.setCheckByName(currentNickName());
        record.setCheckTime(new Date());
        record.setCreateBy(SecurityUtils.getUsername());
        sysFileCheckMapper.insertCheck(record);

        // 驳回：删除附件物理文件（需求文档要求）。
        // 目的：① 未通过审核的内容不应继续留存于服务器；② 为 T8「修改需求」替换附件铺路，避免遗留孤儿文件。
        // 注意：这**不能**解除重复上传校验 —— 该校验依据 sys_file 记录（findExistingFile），与磁盘无关；
        // 「重新提交」由 T8 在 20 状态下替换附件完成，不走普通上传入口。
        if (RESULT_REJECT.equals(checkResult))
        {
            removePhysicalFiles(fileId);
        }

        return AjaxResult.success(RESULT_PASS.equals(checkResult) ? "审核通过" : "已驳回");
    }

    @Override
    public List<SysFileCheck> listByFileId(String fileId)
    {
        return sysFileCheckMapper.selectByFileId(fileId);
    }

    @Override
    public SysFileCheck latestByFileId(String fileId)
    {
        return sysFileCheckMapper.selectLatestByFileId(fileId);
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

    /**
     * 当前登录用户昵称（用于冗余存储审核人）
     */
    private String currentNickName()
    {
        try
        {
            SysUser user = SecurityUtils.getLoginUser().getUser();
            return user == null || StringUtils.isEmpty(user.getNickName())
                    ? SecurityUtils.getUsername()
                    : user.getNickName();
        }
        catch (Exception e)
        {
            return SecurityUtils.getUsername();
        }
    }

    /**
     * 删除某需求全部版本的物理文件。
     * <p>
     * 文件系统操作无法随数据库事务回滚，因此这里逐个吞掉异常只记日志：
     * 即使删除失败，「已驳回」的状态流转也必须生效，残留文件留待后续清理。
     *
     * @param fileId 文件ID
     */
    private void removePhysicalFiles(String fileId)
    {
        List<FileVersion> versions;
        try
        {
            versions = fileVersionService.selectFileVersionByFileId(fileId);
        }
        catch (Exception e)
        {
            log.warn("驳回时查询需求版本失败，跳过物理文件删除：fileId={}，原因：{}", fileId, e.getMessage());
            return;
        }
        if (versions == null || versions.isEmpty())
        {
            return;
        }
        for (FileVersion version : versions)
        {
            String path = version.getFilePath();
            if (StringUtils.isEmpty(path))
            {
                continue;
            }
            try
            {
                File physicalFile = new File(path);
                if (!physicalFile.exists())
                {
                    continue;
                }
                if (physicalFile.delete())
                {
                    log.info("驳回时已删除物理文件：{}", path);
                }
                else
                {
                    log.warn("驳回时删除物理文件失败（文件可能被占用）：{}", path);
                }
            }
            catch (Exception e)
            {
                log.warn("驳回时删除物理文件异常：{}，原因：{}", path, e.getMessage());
            }
        }
    }
}
