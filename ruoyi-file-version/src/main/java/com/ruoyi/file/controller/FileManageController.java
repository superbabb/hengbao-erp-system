package com.ruoyi.file.controller;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.servlet.http.HttpServletResponse;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.enums.BusinessType;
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
 * FileManage 控制器，请求前缀 {@code /system/file}。
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file")
public class FileManageController extends BaseController
{
    private static final Logger log = LoggerFactory.getLogger(FileManageController.class);

    // 本类需要的服务
    @Autowired
    private IFileManageService fileManageService;

    @Autowired
    private com.ruoyi.file.mapper.FileManageMapper fileManageMapper;

    @Autowired
    private IFileVersionService fileVersionService;

    @Autowired
    private IFileOperLogService fileOperLogService;

    @Autowired
    private IFileReqLockService fileReqLockService;

    @Autowired
    private ServerConfig serverConfig;

    @Autowired
    private SysUserMapper sysUserMapper;



    //=======================================================上传下载文件=====================================================

    /**
     * 1.批量上传文件
     */
    @PreAuthorize("@ss.hasPermi('system:file:upload')")
    @PostMapping("/upload/batch")
    @Transactional
    public AjaxResult uploadBatchFiles(MultipartFile[] files, FileManage fileManage, Boolean skipDuplicateCheck,
                                       Boolean retryUpload) {
        AjaxResult result = new AjaxResult();
        List<AjaxResult> uploadResults = new ArrayList<>();

        if (fileManage.getParams() == null) {
            fileManage.setParams(new HashMap<>());
        }
        // 跳过逐级同名检查
        if (Boolean.TRUE.equals(skipDuplicateCheck)) {
            fileManage.getParams().put("skipDuplicateCheck", Boolean.TRUE);
        }
        // 自动重试批次：内容相同的“已存在”按跳过处理
        if (Boolean.TRUE.equals(retryUpload)) {
            fileManage.getParams().put("retryUpload", Boolean.TRUE);
        }

        /*
         * 起始目录在整个批次内固定：只在这里取一次。
         * 不能每轮从 fileManage 上读 —— 服务层会把算出的目录写回它，
         * 下一个文件就会从上一个文件所在目录开始解析，
         * 造成第二批及之后的顶层目录被挂到上一个顶层目录下面。
         */
        String startDirId = StringUtils.isEmpty(fileManage.getParentId()) ? "root" : fileManage.getParentId();

        for (MultipartFile file : files) {
            AjaxResult uploadResult = fileManageService.uploadFile(file, fileManage, startDirId);
            //只对新增的和更新的文件维护日志；重复上传（内容相同）会被拒绝
            if (uploadResult.get("code").equals(200)) {
                fileOperLogService.insertFileOperLog(fileManage,"upload",null,"1","上传初始版本");
            } else {
                log.error("文件上传失败：{}，原因：{}", file.getOriginalFilename(), uploadResult.get("msg"));
                recordUploadFailure(file, fileManage, uploadResult.get("msg"));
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
    public AjaxResult uploadBatchFilesInDirectory(MultipartFile[] files, FileManage fileManage, String parentId, String parentPath,
                                                  Boolean skipDuplicateCheck, Boolean retryUpload) {
        fileManage.setParentId(parentId);

        // 初始化params并设置parentPath
        if (fileManage.getParams() == null) {
            fileManage.setParams(new HashMap<>());
        }
        fileManage.getParams().put("parentPath", parentPath);

        // 同上：跳过逐级同名检查
        if (Boolean.TRUE.equals(skipDuplicateCheck)) {
            fileManage.getParams().put("skipDuplicateCheck", Boolean.TRUE);
        }
        // 自动重试批次：内容相同的“已存在”按跳过处理
        if (Boolean.TRUE.equals(retryUpload)) {
            fileManage.getParams().put("retryUpload", Boolean.TRUE);
        }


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
                recordUploadFailure(file, fileManage, uploadResult.get("msg"));
            }
            uploadResults.add(uploadResult);
        }

        result.put("code", 200);
        result.put("msg", "批量上传成功");
        result.put("data", uploadResults);
        return result;
    }


    /**
     * 版本展示名：优先 originalName，其次 fileName。
     */
    /**
     * 上传失败入日志。记失败才看得到原因，前端只把明细打到控制台。
     */
    private void recordUploadFailure(MultipartFile file, FileManage fileManage, Object reason) {
        try {
            fileOperLogService.insertUploadFailLog(fileManage,
                    file == null ? null : file.getOriginalFilename(),
                    reason == null ? null : String.valueOf(reason));
        } catch (Exception e) {
            // 日志写入失败不能影响上传结果返回
            log.warn("记录上传失败日志出错：{}", e.getMessage());
        }
    }

    private static String versionLabel(FileVersion v) {
        if (v == null) {
            return "";
        }
        return StringUtils.isNotEmpty(v.getOriginalName()) ? v.getOriginalName() : v.getFileName();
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
            if (fileManage == null) {
                // 文件不存在
                writeDownloadError(response, "文件不存在或已被删除");
                return;
            }
            // 文件夹：递归打包下载（含所有子文件及目录结构）
            if ("1".equals(fileManage.getIsFolder())) {
                downloadFolderAsZip(fileManage, response);
                return;
            }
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

            // 下载前校验物理文件是否存在
            File physicalFile = new File(fileManage.getFilePath());
            if (!physicalFile.exists() || !physicalFile.isFile()) {
                writeDownloadError(response, "物理文件缺失，无法下载");
                return;
            }

            /*
             * 下载名取当前版本的 originalName。
             */
            String downloadName = (currentVersion != null
                    && StringUtils.isNotEmpty(currentVersion.getOriginalName()))
                    ? currentVersion.getOriginalName()
                    : fileManage.getFileName();
            FileUtils.setAttachmentResponseHeader(response, downloadName);
            FileUtils.writeBytes(fileManage.getFilePath(), response.getOutputStream());


            //添加日志
            fileOperLogService.insertFileOperLog(fileManage,"download",currentVersion.getVersionId(),currentVersion.getVersionNumber(),"下载最新版本："+versionLabel(currentVersion));

            //增加对应版本的下载次数
            if (currentVersion != null) {
                fileVersionService.incrementDownloadCount(currentVersion.getVersionId());}
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
    }


    /**
     * 2.1 批量下载文件（打包为 zip）
     */
    @PreAuthorize("@ss.hasPermi('system:file:batchDownload')")
    @Log(title = "文件管理", businessType = BusinessType.OTHER)
    @PostMapping("/download/batch")
    public void downloadBatchFiles(@RequestBody Map<String, Object> body, HttpServletResponse response) {
        // 解析文件ID列表
        List<String> fileIds = new ArrayList<>();
        Object idsObj = body.get("fileIds");
        if (idsObj instanceof List) {
            for (Object id : (List<?>) idsObj) {
                if (id != null && String.valueOf(id).trim().length() > 0) {
                    fileIds.add(String.valueOf(id).trim());
                }
            }
        }
        if (fileIds.isEmpty()) {
            writeDownloadError(response, "请选择要下载的文件");
            return;
        }

        // 展开条目：文件夹递归收集其子文件（保留目录结构），文件直接加入
        LinkedHashMap<String, FileManage> entries = new LinkedHashMap<>();
        for (String fileId : fileIds) {
            FileManage fm = fileManageService.selectFileManageById(fileId);
            if (fm == null) {
                continue;
            }
            if ("1".equals(fm.getIsFolder())) {
                entries.putAll(fileManageService.collectFolderFilesForDownload(fileId));
            } else {
                entries.put(fm.getFileName(), fm);
            }
        }
        if (entries.isEmpty()) {
            writeDownloadError(response, "所选文件均不可下载（可能为空或已作废）");
            return;
        }

        // 打包下载：同一个已归档需求时命名成「需求编号-需求名称.zip」
        String zipName = resolveBatchZipName(entries);
        response.setContentType("application/zip");
        try {
            FileUtils.setAttachmentResponseHeader(response, zipName);
        } catch (Exception e) {
            log.error("设置下载响应头失败", e);
            return;
        }
        writeZipEntries(entries, response);
    }

    /**
     * 批量下载的 zip 命名
     */
    private String resolveBatchZipName(LinkedHashMap<String, FileManage> entries) {
        String reqCode = null;
        String displayName = null;
        for (FileManage fm : entries.values()) {
            String code = fm.getReqCode();
            if (StringUtils.isEmpty(code)) {
                // 有没归档的（还没有需求编号），套不上需求名
                return genericBatchZipName();
            }
            if (reqCode == null) {
                reqCode = code;
                displayName = fm.getFileName();
            } else if (!reqCode.equals(code)) {
                // 跨需求：回退兜底命名
                return genericBatchZipName();
            }
        }
        if (StringUtils.isEmpty(reqCode)) {
            return genericBatchZipName();
        }
        String safe = safeZipPart(displayName);
        return StringUtils.isEmpty(safe) ? reqCode + ".zip" : reqCode + "-" + safe + ".zip";
    }

    /** 兜底命名：不满足归档需求命名规则时用时间戳名 */
    private String genericBatchZipName() {
        return "文件打包下载_" + System.currentTimeMillis() + ".zip";
    }

    /** 去掉不能出现在 zip 名里的字符 */
    private String safeZipPart(String s) {
        if (StringUtils.isEmpty(s)) {
            return "";
        }
        return s.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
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
    @PreAuthorize("@ss.hasPermi('system:file:invalid')")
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
     * 5.修改文件路径（移动到目标目录）
     */
    @PreAuthorize("@ss.hasPermi('system:file:move')")
    @Log(title = "文件管理", businessType = BusinessType.UPDATE)
    @PutMapping("/move/{fileId}")
    public AjaxResult moveFile(@PathVariable String fileId, @RequestParam String targetPath) {
        // 仅调整目录归属，不改内容与附件；可操作性由菜单/按钮权限控制
        AjaxResult result = fileManageService.moveFile(fileId, targetPath);
        if ((int) result.get("code") == 200) {
            FileManage fileManage = fileManageService.selectFileManageById(fileId);
            if (fileManage != null) {
                fileOperLogService.insertFileOperLog(fileManage, "move", null, null, "修改路径：" + targetPath);
            }
        }
        return result;
    }


    /**
     * 查询文件标签
     */
    @PreAuthorize("@ss.hasPermi('system:file:tag')")
    @GetMapping("/tag/{fileId}")
    public AjaxResult getFileTags(@PathVariable String fileId) {
        return AjaxResult.success(fileManageService.selectFileTags(fileId));
    }


    /**
     * 设置文件标签（全量覆盖）
     */
    @PreAuthorize("@ss.hasPermi('system:file:tag')")
    @Log(title = "文件管理", businessType = BusinessType.UPDATE)
    @PutMapping("/tag/{fileId}")
    public AjaxResult setFileTags(@PathVariable String fileId, @RequestBody Map<String, Object> body) {
        // 标签是元数据，不触碰内容与附件；可操作性由菜单/按钮权限控制
        List<String> tags = extractTags(body);
        FileManage fileManage = fileManageService.selectFileManageById(fileId);
        // 文件夹打标签：记在文件级并级联到所有子项（子文件写入各自当前版本的版本级标签）
        if (fileManage != null && "1".equals(fileManage.getIsFolder())) {
            fileManageService.saveFolderTagsWithCascade(fileId, tags);
        } else {
            // 文件打标签：记在“当前版本”上（版本级）；无当前版本时回退文件级
            FileVersion current = fileVersionService.selectCurrentVersionByFileId(fileId);
            if (current != null) {
                fileManageService.saveVersionTags(current.getVersionId(), fileId, tags);
            } else {
                fileManageService.saveFileTags(fileId, tags);
            }
        }
        if (fileManage != null) {
            fileOperLogService.insertFileOperLog(fileManage, "set_tag", null, null, "设置标签：" + String.join(",", tags));
        }
        return AjaxResult.success("设置标签成功");
    }


    /**
     * 查询指定版本的标签
     */
    @PreAuthorize("@ss.hasPermi('system:file:tag')")
    @GetMapping("/tag/version/{versionId}")
    public AjaxResult getVersionTags(@PathVariable String versionId) {
        return AjaxResult.success(fileManageService.selectVersionTags(versionId));
    }


    /**
     * 设置指定版本的标签（全量覆盖）
     */
    @PreAuthorize("@ss.hasPermi('system:file:tag')")
    @Log(title = "文件管理", businessType = BusinessType.UPDATE)
    @PutMapping("/tag/version/{versionId}")
    public AjaxResult setVersionTags(@PathVariable String versionId, @RequestBody Map<String, Object> body) {
        List<String> tags = extractTags(body);
        // 版本标签同为元数据，不触碰内容与附件
        FileVersion version = fileVersionService.selectFileVersionById(versionId);
        if (version == null) {
            return AjaxResult.error("版本不存在");
        }
        fileManageService.saveVersionTags(versionId, version.getFileId(), tags);
        FileManage fileManage = fileManageService.selectFileManageById(version.getFileId());
        if (fileManage != null) {
            fileOperLogService.insertFileOperLog(fileManage, "set_tag", versionId, version.getVersionNumber(),
                    "设置版本标签：" + String.join(",", tags));
        }
        return AjaxResult.success("设置标签成功");
    }


    /**
     * 从请求体提取标签列表
     */
    private List<String> extractTags(Map<String, Object> body) {
        Object tagsObj = body.get("tags");
        List<String> tags = new ArrayList<>();
        if (tagsObj instanceof List) {
            for (Object t : (List<?>) tagsObj) {
                if (t != null) {
                    tags.add(String.valueOf(t));
                }
            }
        }
        return tags;
    }


    /**
     * 删除文件
     */
    @PreAuthorize("@ss.hasPermi('system:file:remove')")
    @Log(title = "文件管理", businessType = BusinessType.DELETE)
    @DeleteMapping("{fileIds}")
    public AjaxResult remove(@PathVariable String[] fileIds) {
        // 归档锁定：归档需求不可物理删除
        AjaxResult lockGuard = fileReqLockService.checkUnlocked(fileIds);
        if (lockGuard != null) {
            return lockGuard;
        }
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
     * 批量删除文件
     */
    @PreAuthorize("@ss.hasPermi('system:file:remove')")
    @Log(title = "文件管理", businessType = BusinessType.DELETE)
    @PostMapping("/batchRemove")
    public AjaxResult batchRemoveByBody(@RequestBody List<String> fileIds) {
        if (fileIds == null || fileIds.isEmpty()) {
            return AjaxResult.error("请选择要删除的文件");
        }
        AjaxResult lockGuard = fileReqLockService.checkUnlocked(fileIds.toArray(new String[0]));
        if (lockGuard != null) {
            return lockGuard;
        }
        return toAjax(doBatchRemove(fileIds));
    }


    /**
     * 批量删除文件
     */
    @PreAuthorize("@ss.hasPermi('system:file:remove')")
    @Log(title = "文件管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/batch/{fileIds}")
    public AjaxResult batchRemove(@PathVariable String[] fileIds) {
        AjaxResult lockGuard = fileReqLockService.checkUnlocked(fileIds);
        if (lockGuard != null) {
            return lockGuard;
        }
        return toAjax(doBatchRemove(Arrays.asList(fileIds)));
    }


    /**
     * 执行批量删除：文件删文件，文件夹递归删除全部子内容
     */
    private int doBatchRemove(List<String> fileIds) {
        int total = 0;
        for (String fileId : fileIds) {
            int attempt = 0;
            boolean done = false;
            while (!done && attempt < 3) {
                attempt++;
                try {
                    FileManage fm = fileManageService.selectFileManageById(fileId);
                    if (fm == null) {
                        // 已被并发删除，静默跳过
                        done = true;
                        break;
                    }
                    if ("1".equals(fm.getIsFolder())) {
                        int r = fileManageService.deleteFolderAndAllContent(fileId);
                        if (r > 0) {
                            total += r;
                            fileOperLogService.insertFileOperLog(fm, "delete", null, null, "批量删除文件夹：" + fm.getFileName());
                        }
                    } else {
                        int r = fileManageService.deleteFileManageAndFileByIds(new String[]{fileId});
                        if (r > 0) {
                            total += r;
                            fileOperLogService.insertFileOperLog(fm, "delete", null, null, "批量删除文件");
                        }
                    }
                    done = true;
                } catch (DeadlockLoserDataAccessException e) {
                    // SQL Server 死锁牺牲品：等待片刻后重试
                    log.warn("批量删除遭遇死锁，第 {} 次重试，fileId={}", attempt, fileId);
                    if (attempt >= 3) {
                        log.error("批量删除死锁重试耗尽，fileId=" + fileId, e);
                    } else {
                        try {
                            Thread.sleep(300L * attempt);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                } catch (Exception e) {
                    log.error("批量删除失败，fileId=" + fileId, e);
                    done = true;
                }
            }
        }
        return total;
    }


    /**
     * 删除文件夹
     */
    @PreAuthorize("@ss.hasPermi('system:file:remove')")
    @Log(title = "文件管理", businessType = BusinessType.DELETE)
    @DeleteMapping("folder/{folderId}")
    public AjaxResult removeFolder(@PathVariable String folderId) {
        // 归档锁定：级联删除会波及子孙中的归档需求
        AjaxResult lockGuard = fileReqLockService.checkFolderUnlocked(folderId);
        if (lockGuard != null) {
            return lockGuard;
        }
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
    @PreAuthorize("@ss.hasPermi('system:file:new_folder')")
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
     * 全部目录（只含文件夹），归档时选「目标路径」用。
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/dirTree")
    public AjaxResult dirTree() {
        return AjaxResult.success(fileManageService.listAllFolders());
    }


    /**
     * 查询文件管理列表（只含已归档及以上的需求）。
     * <p>
     * 已作废需求表是否展示由前端按角色传 hideInvalid 决定。
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/list")
    public TableDataInfo list(FileManage fileManage) {
        long t0 = System.currentTimeMillis();
        fileManage.getParams().put("minAuditStatus", ReqStatusEnum.ARCHIVED.getCode());
        log.info("[FileList] >>> 入参 parentId={} parentPath={} fileName={} auditTab={} hideInvalid={} pageNum={} pageSize={}",
                fileManage.getParentId(), fileManage.getParams().get("parentPath"),
                fileManage.getFileName(), fileManage.getParams().get("auditTab"),
                fileManage.getParams().get("hideInvalid"),
                fileManage.getParams().get("pageNum"), fileManage.getParams().get("pageSize"));
        long t1 = System.currentTimeMillis();
        List<FileManage> list = fileManageService.selectFileManageList(fileManage);
        long t2 = System.currentTimeMillis();
        int rows = list == null ? -1 : list.size();
        logReturnedRows(list);
        TableDataInfo data = getDataTable(list);
        long t3 = System.currentTimeMillis();
        log.info("[FileList] <<< rows={} total={} 查询={}ms 组装={}ms 合计={}ms",
                rows, data == null ? -1 : data.getTotal(), t2 - t1, t3 - t2, t3 - t0);
        return data;
    }

    /**
     * 打印本次返回的每一行关键字段，不超过 20 行。
     * 排查「后端说有数据、页面却不显示」时，用它确认到底返回了什么。
     */
    private void logReturnedRows(List<FileManage> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        int limit = Math.min(list.size(), 20);
        for (int i = 0; i < limit; i++) {
            FileManage f = list.get(i);
            if (f == null) {
                log.info("[FileList]   [{}] null", i);
                continue;
            }
            log.info("[FileList]   [{}] id={} folder={} status={} del={} type={} size={} name={} verName={} uploader={} verTime={}",
                    i, f.getFileId(), f.getIsFolder(), f.getAuditStatus(), f.getDeleteFlag(),
                    f.getFileType(), f.getFileSize(), f.getFileName(),
                    f.getCurrentVersionOriginalName(), f.getCurrentVersionCreateBy(),
                    f.getCurrentVersionCreateTime());
        }
        if (list.size() > limit) {
            log.info("[FileList]   其余 {} 行略", list.size() - limit);
        }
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

    /**
     * 归档信息区块：返回六项 —— 预提交版本、归档版本、归档版本路径、归档时间、提交人员、提交时间。
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/archiveInfo")
    public AjaxResult archiveInfo(String fileId)
    {
        return AjaxResult.success(fileManageService.getArchiveInfo(fileId));
    }


    /**
     * 写下载失败的错误响应（JSON）
     */
    private void writeDownloadError(HttpServletResponse response, String msg) {
        try {
            response.setContentType("application/json;charset=utf-8");
            response.getWriter().write("{\"code\":500,\"msg\":\"" + msg + "\",\"data\":null}");
        } catch (Exception e) {
            log.error("写入错误响应失败", e);
        }
    }


    /**
     * 计算 zip 内不重复的文件条目名（支持带目录路径），重名时仅给文件名加（1）、（2）…
     */
    private String resolveZipEntryName(String entryName, Set<String> usedNames) {
        String candidate = entryName;
        int index = 1;
        while (usedNames.contains(candidate)) {
            String dir = FilenameUtils.getPathNoEndSeparator(entryName);
            String base = FilenameUtils.getBaseName(entryName);
            String ext = FilenameUtils.getExtension(entryName);
            String newName = base + "（" + index + "）" + (ext == null || ext.isEmpty() ? "" : "." + ext);
            candidate = (dir == null || dir.isEmpty() ? "" : dir + "/") + newName;
            index++;
        }
        usedNames.add(candidate);
        return candidate;
    }


    /**
     * 下载单个文件夹：递归打包所有子文件（保留目录结构）为 zip
     */
    private void downloadFolderAsZip(FileManage folder, HttpServletResponse response) {
        LinkedHashMap<String, FileManage> entries = fileManageService.collectFolderFilesForDownload(folder.getFileId());
        if (entries.isEmpty()) {
            writeDownloadError(response, "文件夹为空或无可下载文件");
            return;
        }
        String zipName = (folder.getFileName() == null || folder.getFileName().isEmpty() ? "文件夹" : folder.getFileName()) + ".zip";
        response.setContentType("application/zip");
        try {
            FileUtils.setAttachmentResponseHeader(response, zipName);
        } catch (Exception e) {
            log.error("设置下载响应头失败", e);
            return;
        }
        writeZipEntries(entries, response);
        // 记录文件夹下载日志
        fileOperLogService.insertFileOperLog(folder, "download", null, null, "下载文件夹：" + folder.getFileName());
    }


    /**
     * 替换归档件：候选查询（按文件名模糊匹配已归档需求表）。
     * <p>
     * 关键词为空时返回最近更新的若干条，便于直接浏览。
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/replaceCandidates")
    public AjaxResult replaceCandidates(@RequestParam(value = "keyword", required = false) String keyword) {
        String kw = keyword == null ? null : keyword.trim();
        int limit = StringUtils.isEmpty(kw) ? 20 : 35;
        List<FileManage> rows = fileManageMapper.selectReplaceCandidates(kw, limit);
        List<Map<String, Object>> out = new ArrayList<>();
        for (FileManage f : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("fileId", f.getFileId());
            item.put("fileName", f.getFileName());
            item.put("originalName", f.getCurrentVersionOriginalName());
            item.put("versionNumber", f.getCurrentVersionNumber());
            item.put("reqCode", f.getReqCode());
            item.put("projectName", f.getProjectName());
            item.put("currentPath", f.getCurrentPath());
            item.put("auditStatus", f.getAuditStatus());
            out.add(item);
        }
        return AjaxResult.success(out);
    }

    /**
     * 替换归档件：执行替换。
     */
    @PreAuthorize("@ss.hasPermi('system:file:check:audit')")
    @Log(title = "文件管理", businessType = BusinessType.UPDATE)
    @PostMapping("/{fileId}/replace")
    public AjaxResult replaceArchived(@PathVariable String fileId,
                                      @RequestParam("file") MultipartFile file) {
        if (StringUtils.isEmpty(fileId)) {
            return AjaxResult.error("缺少需求表 ID");
        }
        return fileManageService.replaceArchivedFile(file, fileId);
    }

    /**
     * 将条目写入 zip 输出流（跳过作废、无当前版本、物理文件丢失的文件），并记录日志与下载次数
     */
    private void writeZipEntries(LinkedHashMap<String, FileManage> entries, HttpServletResponse response) {
        Set<String> usedNames = new HashSet<>();
        try (ZipOutputStream zos = new ZipOutputStream(response.getOutputStream())) {
            for (Map.Entry<String, FileManage> e : entries.entrySet()) {
                FileManage fm = e.getValue();
                if (fm == null || "1".equals(fm.getDeleteFlag())) {
                    continue;
                }
                if (fm.getFilePath() == null || fm.getFilePath().isEmpty()) {
                    continue;
                }
                File physicalFile = new File(fm.getFilePath());
                if (!physicalFile.exists() || !physicalFile.isFile()) {
                    continue;
                }
                FileVersion cv = fileVersionService.selectCurrentVersionByFileId(fm.getFileId());
                if (cv == null || "1".equals(cv.getDeleteFlag())) {
                    continue;
                }
                String entryName = resolveZipEntryName(e.getKey(), usedNames);
                try (FileInputStream fis = new FileInputStream(physicalFile)) {
                    zos.putNextEntry(new ZipEntry(entryName));
                    byte[] buffer = new byte[8192];
                    int len;
                    while ((len = fis.read(buffer)) > 0) {
                        zos.write(buffer, 0, len);
                    }
                    zos.closeEntry();
                }
                // 记录日志并累加下载次数
                fileOperLogService.insertFileOperLog(fm, "download", cv.getVersionId(), cv.getVersionNumber(),
                        "下载：" + versionLabel(cv));
                fileVersionService.incrementDownloadCount(cv.getVersionId());
            }
            zos.finish();
        } catch (Exception e) {
            log.error("下载打包失败", e);
        }
    }
}
