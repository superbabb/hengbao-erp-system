package com.ruoyi.file.controller;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import javax.servlet.http.HttpServletResponse;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.framework.config.ServerConfig;
import com.ruoyi.file.service.IFileManageService;
import com.ruoyi.file.service.IFileOperLogService;
import com.ruoyi.file.service.IFileVersionService;
import com.ruoyi.system.mapper.SysUserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.utils.file.FileUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.domain.FileOperLog;
import com.ruoyi.common.utils.ServletUtils;
import com.ruoyi.common.utils.ip.IpUtils;
import org.apache.commons.io.FilenameUtils;

/**
 * 文件管理Controller
 * 
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file")
public class FileManageController extends BaseController
{
    @Autowired
    private IFileManageService fileManageService;

    @Autowired
    private IFileVersionService fileVersionService;

    @Autowired
    private IFileOperLogService fileOperLogService;

    @Autowired
    private ServerConfig serverConfig;

    @Autowired
    private SysUserMapper sysUserMapper;

    private static final Logger log = LoggerFactory.getLogger(FileManageController.class);

    //=======================================================上传下载文件=====================================================

    /**
     * 1.批量上传文件
     */
    @PreAuthorize("@ss.hasPermi('system:file:upload')")
    @PostMapping("/upload/batch")
    @Transactional
    public AjaxResult uploadBatchFiles(MultipartFile[] files, FileManage fileManage) {
        AjaxResult result = new AjaxResult();
        List<AjaxResult> uploadResults = new ArrayList<>();

        for (MultipartFile file : files) {
            AjaxResult uploadResult = fileManageService.uploadFile(file, fileManage);
            //只对新增的和更新的文件维护日志；重复上传（内容相同）会被拒绝
            if (uploadResult.get("code").equals(200)) {
                fileOperLogService.insertFileOperLog(fileManage,"upload",null,"1","上传初始版本");
            } else {
                log.error("文件上传失败：{}，原因：{}", file.getOriginalFilename(), uploadResult.get("msg"));
            }
            uploadResults.add(uploadResult);
        }

        result.put("code", 200);
        result.put("msg", "批量上传成功");
        result.put("data", uploadResults);
        return result;
    }

    /**
     * 1.1 在指定目录下批量上传文件
     */
    @PreAuthorize("@ss.hasPermi('system:file:upload')")
    @PostMapping("/upload/batchInDirectory")
    @Transactional
    public AjaxResult uploadBatchFilesInDirectory(MultipartFile[] files, FileManage fileManage, String parentId, String parentPath) {
        fileManage.setParentId(parentId);

        // 初始化params并设置parentPath
        if (fileManage.getParams() == null) {
            fileManage.setParams(new java.util.HashMap<>());
        }
        fileManage.getParams().put("parentPath", parentPath);


        AjaxResult result = new AjaxResult();
        List<AjaxResult> uploadResults = new ArrayList<>();

        for (MultipartFile file : files) {
            //1.上传文件
            AjaxResult uploadResult = fileManageService.uploadFileInDirectory(file, fileManage, parentId, parentPath);
            //只对新增的和更新的维护日志；重复上传（内容相同）会被拒绝
            if (uploadResult.get("code").equals(200)) {

                //2.添加日志
                fileOperLogService.insertFileOperLog(fileManage,"upload",null,"1","上传初始版本");
            } else {
                log.error("文件上传失败：{}，原因：{}", file.getOriginalFilename(), uploadResult.get("msg"));
            }
            uploadResults.add(uploadResult);
        }

        result.put("code", 200);
        result.put("msg", "批量上传成功");
        result.put("data", uploadResults);
        return result;
    }

    /**
     * 2.下载文件
     */
    @PreAuthorize("@ss.hasPermi('system:file:download')")
    @GetMapping("/download/{fileId}")
    public void downloadFile(@PathVariable String fileId, HttpServletResponse response) {
        try
        {
            FileManage fileManage = fileManageService.selectFileManageById(fileId);
            if (fileManage != null) {
                //检查大版本是否被废弃
                if ("1".equals(fileManage.getDeleteFlag())) {
                    response.setContentType("application/json;charset=utf-8");
                    response.getWriter().write("{\"code\":500,\"msg\":\"文件已作废，无法下载\",\"data\":null}");
                    return;
                }
                FileVersion currentVersion = fileVersionService.selectCurrentVersionByFileId(fileId);
                //检查小版本是否被废弃
                if (currentVersion != null && "1".equals(currentVersion.getDeleteFlag())) {
                    response.setContentType("application/json;charset=utf-8");
                    response.getWriter().write("{\"code\":500,\"msg\":\"当前版本已作废，无法下载\",\"data\":null}");
                    return;
                }else if(currentVersion == null){
                    response.setContentType("application/json;charset=utf-8");
                    response.getWriter().write("{\"code\":500,\"msg\":\"当前文件已无最新版本，无法下载\",\"data\":null}");
                    return;
                }

                //返回文件，先设置响应头
                FileUtils.setAttachmentResponseHeader(response, fileManage.getFileName());
                FileUtils.writeBytes(fileManage.getFilePath(), response.getOutputStream());


                //添加日志
                fileOperLogService.insertFileOperLog(fileManage,"download",currentVersion.getVersionId(),currentVersion.getVersionNumber(),"下载最新版本："+currentVersion.getVersionName());

                //增加对应版本的下载次数
                if (currentVersion != null) {
                    fileVersionService.incrementDownloadCount(currentVersion.getVersionId());}
            }
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
    }

    /**
     * 3.作废文件
     */
    @PreAuthorize("@ss.hasPermi('system:file:invalid')")
    @Log(title = "文件管理", businessType = BusinessType.UPDATE)
    @PutMapping("/invalid/{fileIds}")
    public AjaxResult invalid(@PathVariable String[] fileIds) {
        int result = fileManageService.invalidFileByIds(fileIds);
        // 添加操作日志
        for (String fileId : fileIds) {
            FileManage fileManage = fileManageService.selectFileManageById(fileId);
            if (fileManage != null) {
                fileOperLogService.insertFileOperLog(fileManage,"invalid",null,null,"作废文件");
            }
        }
        return toAjax(result);
    }

    /**
     * 4.取消作废文件
     */
    @PreAuthorize("@ss.hasPermi('system:file:restore')")
    @Log(title = "文件管理", businessType = BusinessType.UPDATE)
    @PutMapping("/restore/{fileIds}")
    public AjaxResult restore(@PathVariable String[] fileIds) {
        int result = fileManageService.restoreFileByIds(fileIds);
        // 添加操作日志
        for (String fileId : fileIds) {
            FileManage fileManage = fileManageService.selectFileManageById(fileId);
            if (fileManage != null) {
                fileOperLogService.insertFileOperLog(fileManage,"restore",null,null,"取消作废文件");
            }
        }
        return toAjax(result);
    }

    /**
     * 删除文件
     */
    @PreAuthorize("@ss.hasPermi('system:file:remove')")
    @Log(title = "文件管理", businessType = BusinessType.DELETE)
    @DeleteMapping("{fileIds}")
    public AjaxResult remove(@PathVariable String[] fileIds) {
        // 先获取文件信息用于记录日志（删除后无法获取）
        List<FileManage> fileList = new ArrayList<>();
        for (String fileId : fileIds) {
            FileManage fileManage = fileManageService.selectFileManageById(fileId);
            if (fileManage != null) {
                fileList.add(fileManage);
            }
        }
        
        int result = fileManageService.deleteFileManageAndFileByIds(fileIds);
        
        // 添加操作日志
        for (FileManage fileManage : fileList) {
            fileOperLogService.insertFileOperLog(fileManage,"delete",null,null,"删除文件");
        }
        
        return toAjax(result);
    }

    /**
     * 删除文件夹
     */
    @PreAuthorize("@ss.hasPermi('system:file:remove')")
    @Log(title = "文件管理", businessType = BusinessType.DELETE)
    @DeleteMapping("folder/{folderId}")
    public AjaxResult removeFolder(@PathVariable String folderId) {
        int result = fileManageService.deleteFolderAndAllContent(folderId);
        if (result == -1) {
            return AjaxResult.error("删除文件夹失败");
        } else if (result > 0) {
            return AjaxResult.success("删除文件夹成功");
        } else {
            return AjaxResult.error("未找到文件夹或文件夹为空");
        }
    }

    /**
     * 新建文件夹
     */
    @PreAuthorize("@ss.hasPermi('system:file:upload')")
    @Log(title = "文件管理", businessType = BusinessType.INSERT)
    @PostMapping("/folder")
    public AjaxResult createFolder(@RequestBody FileManage fileManage) {
        String parentPath = null;
        if (fileManage.getParams() != null && fileManage.getParams().containsKey("parentPath")) {
            parentPath = (String) fileManage.getParams().get("parentPath");
        }
        return fileManageService.createFolder(fileManage, parentPath);
    }

    //=======================================================查询文件=====================================================
    /**
     * .查询文件管理列表
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/list")
    public TableDataInfo list(FileManage fileManage, @RequestParam(defaultValue = "1") Integer pageNum, @RequestParam(defaultValue = "10") Integer pageSize) {
        // 打印分页参数，排查是否接收到前端传递的值
        log.info("分页参数：pageNum={}, pageSize={}", pageNum, pageSize);
        
        // 传递分页参数给Service，在Service内部的主查询前调用startPage()
        List<FileManage> list = fileManageService.selectFileManageList(fileManage, pageNum, pageSize);
        return getDataTable(list);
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
    public AjaxResult uploadFileVersion(MultipartFile file, String fileId, String versionName, String versionDesc) {
        AjaxResult result = fileManageService.uploadFileVersion(file, fileId, versionName, versionDesc);
        if (result.get("code").equals(200)) {
            FileManage fileManage = fileManageService.selectFileManageById(fileId);
            FileOperLog operLog = new FileOperLog();
            operLog.setVersionId((String) result.get("versionId"));
            operLog.setVersionNumber((String) result.get("versionNumber"));
            fileOperLogService.insertFileOperLog(fileManage,"upload_version",(String) result.get("versionId"),(String) result.get("versionNumber"),"上传新版本：" + versionName );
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
                //先设置响应头
                FileUtils.setAttachmentResponseHeader(response, version.getFileName());
                FileUtils.writeBytes(version.getFilePath(), response.getOutputStream());


                FileManage fileManage = fileManageService.selectFileManageById(version.getFileId());
                fileOperLogService.insertFileOperLog(fileManage,"download_version",versionId,version.getVersionNumber(),"下载指定版本：" + version.getVersionName() );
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
        
        int result = fileVersionService.invalidFileVersionByIds(versionIds);
        
        // 添加操作日志
        for (int i = 0; i < versionList.size(); i++) {
            fileOperLogService.insertFileOperLog(fileList.get(i),"invalid_version",versionList.get(i).getVersionId(),versionList.get(i).getVersionNumber(),"作废版本：" + versionList.get(i).getVersionName() );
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
        
        int result = fileVersionService.restoreFileVersionByIds(versionIds);
        
        // 添加操作日志
        for (int i = 0; i < versionList.size(); i++) {
            fileOperLogService.insertFileOperLog(fileList.get(i),"restore_version",versionList.get(i).getVersionId(),versionList.get(i).getVersionNumber(),"取消作废版本：" + versionList.get(i).getVersionName() );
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
        
        int result = fileVersionService.deleteFileVersionAndFileByIds(versionIds);
        
        // 添加操作日志
        for (int i = 0; i < versionList.size(); i++) {
            fileOperLogService.insertFileOperLog(fileList.get(i),"delete_version",versionList.get(i).getVersionId(),versionList.get(i).getVersionNumber(),"删除版本：" + versionList.get(i).getVersionName() );
        }
        
        return toAjax(result);
    }


    //=======================================================上传下载文件版本===============================================
    /**
     * 获取所有用户列表（用于下拉选择，不受数据权限限制）
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/users")
    public AjaxResult getAllUsers() {
        List<com.ruoyi.common.core.domain.entity.SysUser> users = sysUserMapper.selectAllUserList();
        return AjaxResult.success(users);
    }
}
