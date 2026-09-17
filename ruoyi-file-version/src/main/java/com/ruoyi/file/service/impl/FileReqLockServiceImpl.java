package com.ruoyi.file.service.impl;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.github.pagehelper.PageHelper;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.service.IFileReqLockService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 需求「归档锁定」校验服务实现
 *
 * @author ruoyi
 */
@Slf4j
@Service
public class FileReqLockServiceImpl implements IFileReqLockService
{
    @Autowired
    private FileManageMapper fileManageMapper;

    @Override
    public AjaxResult checkUnlocked(String fileId)
    {
        // ⚠ 过渡期后门（2026-09-17）：管理员不受归档锁限制。
        // 项目下载页与版本管理弹窗的所有按钮均对其放开。
        // 恢复时删掉下面这两行即可（前端 isArchivedLocked 需同步恢复）。
        // 详见 doc/过渡期-管理员后门清单.md
        if (SecurityUtils.isAdmin())
        {
            return null;
        }
        if (StringUtils.isEmpty(fileId))
        {
            return null;
        }
        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        return checkEntityUnlocked(fileManage);
    }

    @Override
    public AjaxResult checkUnlocked(String[] fileIds)
    {
        if (fileIds == null || fileIds.length == 0)
        {
            return null;
        }
        for (String fileId : fileIds)
        {
            AjaxResult result = checkUnlocked(fileId);
            if (result != null)
            {
                return result;
            }
        }
        return null;
    }

    @Override
    public AjaxResult checkFolderUnlocked(String folderId)
    {
        // 过渡期后门：同 checkUnlocked —— 管理员不受限
        if (SecurityUtils.isAdmin())
        {
            return null;
        }
        if (StringUtils.isEmpty(folderId))
        {
            return null;
        }
        FileManage folder = fileManageMapper.selectFileManageById(folderId);
        if (folder == null || !"1".equals(folder.getIsFolder()))
        {
            // 不是文件夹：交给调用方的文件级校验处理
            return null;
        }
        return checkFolderChildrenUnlocked(folderId);
    }

    /**
     * 递归检查文件夹下所有子孙文件；文件夹自身无状态，仅作穿透。
     *
     * @param folderId 文件夹ID
     * @return 发现锁定需求时返回错误结果；否则返回 null
     */
    private AjaxResult checkFolderChildrenUnlocked(String folderId)
    {
        // 复用与下载收集相同的查询路径，需先清除可能残留的分页参数
        PageHelper.clearPage();
        FileManage query = new FileManage();
        query.setParentId(folderId);
        List<FileManage> children = fileManageMapper.selectFileManageList(query);
        if (children == null || children.isEmpty())
        {
            return null;
        }
        for (FileManage child : children)
        {
            if ("1".equals(child.getIsFolder()))
            {
                AjaxResult result = checkFolderChildrenUnlocked(child.getFileId());
                if (result != null)
                {
                    return result;
                }
            }
            else
            {
                AjaxResult result = checkEntityUnlocked(child);
                if (result != null)
                {
                    return result;
                }
            }
        }
        return null;
    }

    /**
     * 单条记录的锁定判定。
     * <p>
     * 以下三类直接放行，由调用方各自负责：
     * <ul>
     *     <li>记录不存在 —— 各接口有自己的「文件不存在」提示；</li>
     *     <li>文件夹 —— 无流转状态，且文件夹删除已由 checkFolderUnlocked 单独把关；</li>
     *     <li>状态低于 40 —— 未归档，可正常修改。</li>
     * </ul>
     *
     * @param fileManage 文件记录
     * @return 锁定时返回错误结果；否则返回 null
     */
    private AjaxResult checkEntityUnlocked(FileManage fileManage)
    {
        if (fileManage == null)
        {
            return null;
        }
        if ("1".equals(fileManage.getIsFolder()))
        {
            return null;
        }
        // 历史数据兜底：与 FileReqFlowServiceImpl 的口径一致，无状态视为已归档
        String status = StringUtils.isEmpty(fileManage.getAuditStatus())
                ? ReqStatusEnum.ARCHIVED.getCode()
                : fileManage.getAuditStatus();
        if (!ReqStatusEnum.isArchivedOrAbove(status))
        {
            return null;
        }

        String name = StringUtils.isEmpty(fileManage.getFileName())
                ? "该需求"
                : "需求「" + fileManage.getFileName() + "」";
        String codePart = StringUtils.isEmpty(fileManage.getReqCode())
                ? ""
                : "（编号 " + fileManage.getReqCode() + "）";
        return AjaxResult.error(name + codePart + "已归档，内容与附件只读，无法修改；如需变更请重新上传");
    }
}
