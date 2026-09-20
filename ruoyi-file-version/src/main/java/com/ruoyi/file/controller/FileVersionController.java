package com.ruoyi.file.controller;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.servlet.http.HttpServletResponse;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.ServletUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.file.FileUtils;
import com.ruoyi.common.utils.ip.IpUtils;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.FileOperLog;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.domain.enums.ReqActionEnum;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.domain.vo.ReqArchiveDTO;
import com.ruoyi.file.service.*;
import com.ruoyi.framework.config.ServerConfig;
import com.ruoyi.system.mapper.SysUserMapper;
import org.apache.commons.io.FilenameUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DeadlockLoserDataAccessException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * FileVersion 控制器
 *
 * <p>由 FileManageController 按业务域拆分而来（2026-09-19）。
 * 前缀仍为 {@code /system/file}，前端路径不受影响。
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file")
public class FileVersionController extends BaseController
{
    private static final Logger log = LoggerFactory.getLogger(FileVersionController.class);

    // 本类需要的服务（@Autowired 字段由拆分脚本按组注入）
    @Autowired
    private IFileManageService fileManageService;

    @Autowired
    private IFileVersionService fileVersionService;

    @Autowired
    private IFileOperLogService fileOperLogService;

    @Autowired
    private IFileReqLockService fileReqLockService;



    /**
     * ⚠ 本方法与另一个 Controller 里同名的一份保持一致（当前版本名取值）。
     * 两处共用是为了避免为这点逻辑单建工具类；改一处请同步另一处。
     * 操作日志里指代某个版本时用文件名，不再用 versionName。
     */
    private static String versionLabel(FileVersion v) {
        if (v == null) {
            return "";
        }
        return StringUtils.isNotEmpty(v.getOriginalName()) ? v.getOriginalName() : v.getFileName();
    }


    /**
     * 归档锁定批量校验
     */
    private AjaxResult checkReqUnlockedForVersions(List<FileManage> fileList) {
        for (FileManage fileManage : fileList) {
            AjaxResult guard = fileReqLockService.checkUnlocked(
                    fileManage == null ? null : fileManage.getFileId());
            if (guard != null) {
                return guard;
            }
        }
        return null;
    }


    /**
     * .根据文件ID查询版本列表
     */
    @PreAuthorize("@ss.hasPermi('system:file:version:list')")
    @GetMapping("/version/list/{fileId}")
    public AjaxResult getVersionList(@PathVariable("fileId") String fileId) {
        return AjaxResult.success(fileVersionService.selectFileVersionByFileId(fileId));
    }


    //=======================================================上传下载文件版本===============================================
    /**
     * .上传文件新版本
     */
    @PreAuthorize("@ss.hasPermi('system:file:version')")
    @Log(title = "文件版本", businessType = BusinessType.INSERT)
    @PostMapping("/upload/version")
    public AjaxResult uploadFileVersion(MultipartFile file, String fileId, String versionName, String versionDesc,
                                        String tags) {
        // T28：已归档需求允许提交新版本，但**限上传本人**（决策 B1：商务/技术都仅限本人）。
        // 他人的需求不可追加版本。新版本会进入待审核，不影响归档内容的对外展示。
        FileManage target = fileManageService.selectFileManageById(fileId);
        if (target == null) {
            return AjaxResult.error("文件不存在");
        }
        if (ReqStatusEnum.isArchivedOrAbove(target.getAuditStatus())
                && !SecurityUtils.isAdmin()
                && !SecurityUtils.getUsername().equals(target.getCreateBy())) {
            return AjaxResult.error("仅该需求的上传本人可以提交新版本");
        }
        AjaxResult result = fileManageService.uploadFileVersion(file, fileId, versionName, versionDesc, tags);
        if (result.get("code").equals(200)) {
            FileManage fileManage = fileManageService.selectFileManageById(fileId);
            FileOperLog operLog = new FileOperLog();
            operLog.setVersionId((String) result.get("versionId"));
            operLog.setVersionNumber((String) result.get("versionNumber"));
            fileOperLogService.insertFileOperLog(fileManage,"upload_version",(String) result.get("versionId"),(String) result.get("versionNumber"),"上传新版本：" + fileManage.getFileName() );
        }
        return result;
    }


    /**
     * .下载指定版本文件
     */
    @PreAuthorize("@ss.hasPermi('system:file:version:download')")
    @GetMapping("/download/version/{versionId}")
    public void downloadVersionFile(@PathVariable String versionId, HttpServletResponse response) {
        try {
            FileVersion version = fileVersionService.selectFileVersionById(versionId);
            if (version != null) {
                //判断小版本是否可以下载
                if ("1".equals(version.getDeleteFlag())) {
                    response.setContentType("application/json;charset=utf-8");
                    response.getWriter().write("{\"code\":500,\"msg\":\"版本已作废，无法下载\",\"data\":null}");
                    return;
                }
                /*
                 * 下载给的文件名用 original_name（展示名），**不是 file_name**。
                 *
                 * sys_file_version.file_name 存的是物理文件名
                 * （saveFileVersion 写的是 fileInfo.getNewFileName()，形如
                 * xxx_20260917162924_0001.doc），把它当下载名发出去，
                 * 用户下载后再上传时就会把带时间戳的那串当成展示名，
                 * 于是又拼一层：xxx_20260917162924_0001_20260918134630_0001.doc。
                 */
                String downloadName = StringUtils.isNotEmpty(version.getOriginalName())
                        ? version.getOriginalName()
                        : version.getFileName();
                FileUtils.setAttachmentResponseHeader(response, downloadName);
                FileUtils.writeBytes(version.getFilePath(), response.getOutputStream());


                FileManage fileManage = fileManageService.selectFileManageById(version.getFileId());
                fileOperLogService.insertFileOperLog(fileManage,"download_version",versionId,version.getVersionNumber(),"下载指定版本：" + versionLabel(version) );
                fileVersionService.incrementDownloadCount(versionId);
            }
        }
        catch (Exception e) {
            e.printStackTrace();
        }
    }


    /**
     * .设置当前版本
     */
    @PreAuthorize("@ss.hasPermi('system:file:version:set')")
    @Log(title = "文件版本", businessType = BusinessType.UPDATE)
    @PutMapping("/version/set/{versionId}/{fileId}")
    public AjaxResult setCurrentVersion(@PathVariable String versionId, @PathVariable String fileId) {
        // 归档锁定：切换当前版本会改变展示与下载内容，属于附件层面的变更
        AjaxResult lockGuard = fileReqLockService.checkUnlocked(fileId);
        if (lockGuard != null) {
            return lockGuard;
        }
        return toAjax(fileVersionService.setCurrentVersion(versionId, fileId));
    }


    /**
     * .作废文件版本
     */
    @PreAuthorize("@ss.hasPermi('system:file:version:invalid')")
    @Log(title = "文件版本", businessType = BusinessType.UPDATE)
    @PutMapping("/version/invalid/{versionIds}")
    public AjaxResult invalidVersion(@PathVariable String[] versionIds) {
        // 先获取版本信息用于记录日志
        List<FileVersion> versionList = new ArrayList<>();
        List<FileManage> fileList = new ArrayList<>();
        for (String versionId : versionIds) {
            FileVersion version = fileVersionService.selectFileVersionById(versionId);
            if (version != null) {
                versionList.add(version);
                FileManage fileManage = fileManageService.selectFileManageById(version.getFileId());
                fileList.add(fileManage);
            }
        }
        
        AjaxResult lockGuard = checkReqUnlockedForVersions(fileList);
        if (lockGuard != null) {
            return lockGuard;
        }
        int result = fileVersionService.invalidFileVersionByIds(versionIds);
        // 添加操作日志
        for (int i = 0; i < versionList.size(); i++) {
            fileOperLogService.insertFileOperLog(fileList.get(i),"invalid_version",versionList.get(i).getVersionId(),versionList.get(i).getVersionNumber(),"作废版本：" + versionLabel(versionList.get(i)) );
        }
        
        return toAjax(result);
    }


    /**
     * 取消作废文件版本
     */
    @PreAuthorize("@ss.hasPermi('system:file:version:restore')")
    @Log(title = "文件版本", businessType = BusinessType.UPDATE)
    @PutMapping("/version/restore/{versionIds}")
    public AjaxResult restoreVersion(@PathVariable String[] versionIds) {
        // 先获取版本信息用于记录日志
        List<FileVersion> versionList = new ArrayList<>();
        List<FileManage> fileList = new ArrayList<>();
        for (String versionId : versionIds) {
            FileVersion version = fileVersionService.selectFileVersionById(versionId);
            if (version != null) {
                versionList.add(version);
                FileManage fileManage = fileManageService.selectFileManageById(version.getFileId());
                fileList.add(fileManage);
            }
        }
        
        AjaxResult lockGuard = checkReqUnlockedForVersions(fileList);
        if (lockGuard != null) {
            return lockGuard;
        }
        int result = fileVersionService.restoreFileVersionByIds(versionIds);
        
        // 添加操作日志
        for (int i = 0; i < versionList.size(); i++) {
            fileOperLogService.insertFileOperLog(fileList.get(i),"restore_version",versionList.get(i).getVersionId(),versionList.get(i).getVersionNumber(),"取消作废版本：" + versionLabel(versionList.get(i)) );
        }
        
        return toAjax(result);
    }


    /**
     * .删除文件版本
     */
    @PreAuthorize("@ss.hasPermi('system:file:version:remove')")
    @Log(title = "文件版本", businessType = BusinessType.DELETE)
    @DeleteMapping("/version/{versionIds}")
    public AjaxResult removeVersion(@PathVariable String[] versionIds) {
        // 先获取版本信息用于记录日志（删除后无法获取）
        List<FileVersion> versionList = new ArrayList<>();
        List<FileManage> fileList = new ArrayList<>();
        for (String versionId : versionIds) {
            FileVersion version = fileVersionService.selectFileVersionById(versionId);
            if (version != null) {
                versionList.add(version);
                FileManage fileManage = fileManageService.selectFileManageById(version.getFileId());
                fileList.add(fileManage);
            }
        }
        
        AjaxResult lockGuard = checkReqUnlockedForVersions(fileList);
        if (lockGuard != null) {
            return lockGuard;
        }
        int result = fileVersionService.deleteFileVersionAndFileByIds(versionIds);
        
        // 添加操作日志
        for (int i = 0; i < versionList.size(); i++) {
            fileOperLogService.insertFileOperLog(fileList.get(i),"delete_version",versionList.get(i).getVersionId(),versionList.get(i).getVersionNumber(),"删除版本：" + versionLabel(versionList.get(i)) );
        }
        
        return toAjax(result);
    }
}
