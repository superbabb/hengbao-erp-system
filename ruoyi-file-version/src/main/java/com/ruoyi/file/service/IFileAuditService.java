package com.ruoyi.file.service;

import com.ruoyi.file.domain.FileAudit;
import java.util.List;

/**
 * 文件审核Service接口
 * 
 * @author ruoyi
 */
public interface IFileAuditService {
    /**
     * 查询文件审核
     * 
     * @param auditId 审核ID
     * @return 文件审核
     */
    public FileAudit selectFileAuditById(String auditId);

    /**
     * 查询文件审核列表
     * 
     * @param fileAudit 文件审核
     * @return 文件审核集合
     */
    public List<FileAudit> selectFileAuditList(FileAudit fileAudit);

    /**
     * 新增文件审核申请
     * 
     * @param fileAudit 文件审核
     * @return 结果
     */
    public int insertFileAudit(FileAudit fileAudit);

    /**
     * 修改文件审核
     * 
     * @param fileAudit 文件审核
     * @return 结果
     */
    public int updateFileAudit(FileAudit fileAudit);

    /**
     * 删除文件审核
     * 
     * @param auditId 审核ID
     * @return 结果
     */
    public int deleteFileAuditById(String auditId);

    /**
     * 批量删除文件审核
     * 
     * @param auditIds 需要删除的数据ID
     * @return 结果
     */
    public int deleteFileAuditByIds(String[] auditIds);

    /**
     * 审核操作
     */
    public int auditFile(String auditId, String auditStatus, String auditRemark);

    /**
     * 根据文件ID查询审核记录
     */
    public FileAudit selectFileAuditByFileId(String fileId);

    /**
     * 获取审核人员列表
     */
    public List<com.ruoyi.common.core.domain.entity.SysUser> getAuditUsers();
}