package com.ruoyi.file.service;

import java.util.List;

import com.ruoyi.file.domain.SysIndChecklist;
import com.ruoyi.file.domain.SysIndChecklistFile;

/**
 * 工业化检查表 Service
 *
 * @author ruoyi
 */
public interface ISysIndChecklistService
{
    /**
     * 某工业化单下的检查表。
     * 传 paramId 走单 ID；单还没导入时退回按单号查。
     *
     * @param paramId        工业化单 ID
     * @param industrialCode 工业化单号，paramId 为空时使用
     * @return 检查表列表，带文件条目数
     */
    List<SysIndChecklist> selectByOrder(String paramId, String industrialCode);

    /** 某检查表的 SVN 文件条目 */
    List<SysIndChecklistFile> selectFiles(String checklistId);

    /** 某工业化单下全部检查表的 SVN 文件，平铺返回 */
    List<SysIndChecklistFile> selectFilesByOrder(String paramId);

    /**
     * 保存开发人员提交的 SVN 地址。
     * 每个工业化单只保留一条 source=dev 的检查表，重复提交覆盖原列表。
     *
     * @param paramId  工业化单 ID
     * @param svnUrls  开发填写的地址，已拼接完整；空白项忽略
     * @param operBy   操作人账号
     * @return 写入的文件数；无有效地址时返回 0
     */
    int saveDevFiles(String paramId, List<String> svnUrls, String operBy);

    /** 追加一条附件；地址重复时返回 0 */
    int addFile(String paramId, String fileName, String svnUrl, String operBy);

    /** 修改一条附件的文件名与地址 */
    int updateFile(String fileId, String fileName, String svnUrl);

    /** 软删一条附件 */
    int deleteFile(String fileId);
}
