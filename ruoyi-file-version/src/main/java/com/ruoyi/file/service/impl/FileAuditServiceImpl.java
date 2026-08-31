package com.ruoyi.file.service.impl;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.file.domain.FileAudit;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.mapper.FileAuditMapper;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.service.IFileAuditService;
import com.ruoyi.file.service.IFileVersionService;
import com.ruoyi.system.mapper.SysRoleMapper;
import com.ruoyi.system.mapper.SysUserRoleMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;

/**
 * 文件审核Service业务层处理
 *
 * @author ruoyi
 */
@Service
public class FileAuditServiceImpl implements IFileAuditService {
    @Autowired
    private FileAuditMapper fileAuditMapper;

    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private SysRoleMapper sysRoleMapper;

    @Autowired
    private SysUserRoleMapper sysUserRoleMapper;

    @Autowired
    private IFileVersionService fileVersionService;

    @Override
    public FileAudit selectFileAuditById(String auditId) {
        return fileAuditMapper.selectFileAuditById(auditId);
    }

    @Override
    public List<FileAudit> selectFileAuditList(FileAudit fileAudit) {
        Long userId = SecurityUtils.getUserId();
        if (!SecurityUtils.isAdmin(userId)) {
            fileAudit.setAuditUserId(userId);
        }
        return fileAuditMapper.selectFileAuditList(fileAudit);
    }

    @Override
    public int insertFileAudit(FileAudit fileAudit) {
        fileAudit.setAuditId(String.valueOf(IdUtil.getSnowflake().nextId()));
        fileAudit.setAuditStatus("0");
        fileAudit.setCreateBy(SecurityUtils.getUsername());
        fileAudit.setUpdateBy(SecurityUtils.getUsername());
        fileAudit.setCreateTime(new Date());
        fileAudit.setUpdateTime(new Date());
        return fileAuditMapper.insertFileAudit(fileAudit);
    }

    @Override
    public int updateFileAudit(FileAudit fileAudit) {
        fileAudit.setUpdateTime(DateUtils.getNowDate());
        return fileAuditMapper.updateFileAudit(fileAudit);
    }

    @Override
    public int deleteFileAuditById(String auditId) {
        return fileAuditMapper.deleteFileAuditById(auditId);
    }

    @Override
    public int deleteFileAuditByIds(String[] auditIds) {
        return fileAuditMapper.deleteFileAuditByIds(auditIds);
    }

    @Override
    @Transactional
    public int auditFile(String auditId, String auditStatus, String auditRemark) {
        FileAudit audit = fileAuditMapper.selectFileAuditById(auditId);
        if (audit != null && "0".equals(audit.getAuditStatus())) {
            Long userId = SecurityUtils.getUserId();
            if (!SecurityUtils.isAdmin(userId) && !userId.equals(audit.getAuditUserId())) {
                return 0;
            }
            audit.setAuditStatus(auditStatus);
            audit.setAuditRemark(auditRemark);
            audit.setUpdateTime(DateUtils.getNowDate());
            
            com.ruoyi.common.core.domain.entity.SysUser currentUser = SecurityUtils.getLoginUser().getUser();
            audit.setAuditUserId(currentUser.getUserId());
            audit.setAuditUserName(currentUser.getUserName());
            audit.setAuditUserNickName(currentUser.getNickName());
            
            fileAuditMapper.updateFileAudit(audit);

            if ("1".equals(auditStatus)) {
                if (audit.getVersionId() != null && !audit.getVersionId().isEmpty()) {
                    fileVersionService.invalidFileVersionByIds(new String[]{audit.getVersionId()});
                } else {
                    fileManageMapper.invalidFileByIds(new String[]{audit.getFileId()});
                }
            }
            return 1;
        }
        return 0;
    }

    @Override
    public FileAudit selectFileAuditByFileId(String fileId) {
        return fileAuditMapper.selectFileAuditByFileId(fileId);
    }

    @Override
    public List<com.ruoyi.common.core.domain.entity.SysUser> getAuditUsers() {
        return sysRoleMapper.selectUsersByRoleKey("audit");
    }
}