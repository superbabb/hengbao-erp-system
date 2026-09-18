package com.ruoyi.file.controller;

import java.io.File;
import java.io.FileInputStream;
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
import com.ruoyi.framework.config.ServerConfig;
import com.ruoyi.file.service.IFileManageService;
import com.ruoyi.file.service.IFileOperLogService;
import com.ruoyi.file.service.IFileVersionService;
import com.ruoyi.system.mapper.SysUserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DeadlockLoserDataAccessException;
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
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.domain.FileOperLog;
import com.ruoyi.file.domain.enums.ReqActionEnum;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.domain.vo.ReqArchiveDTO;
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
    private com.ruoyi.file.service.IFileCheckService fileCheckService;

    @Autowired
    private com.ruoyi.file.service.IFileReqEditService fileReqEditService;

    @Autowired
    private com.ruoyi.file.service.IFileReqArchiveService fileReqArchiveService;

    @Autowired
    private com.ruoyi.file.service.IFileReqLockService fileReqLockService;

    @Autowired
    private com.ruoyi.file.service.IFileAssignService fileAssignService;

    @Autowired
    private ServerConfig serverConfig;

    @Autowired
    private SysUserMapper sysUserMapper;

    private static final Logger log = LoggerFactory.getLogger(FileManageController.class);

    //=======================================================上传下载文件=====================================================

    /**
     * 1.批量上传文件
     */
    @PreAuthorize("@ss.hasPermi('system:file:upload_batch')")
    @PostMapping("/upload/batch")
    @Transactional
    public AjaxResult uploadBatchFiles(MultipartFile[] files, FileManage fileManage, Boolean skipDuplicateCheck,
                                       Boolean retryUpload) {
        AjaxResult result = new AjaxResult();
        List<AjaxResult> uploadResults = new ArrayList<>();

        if (fileManage.getParams() == null) {
            fileManage.setParams(new java.util.HashMap<>());
        }
        // 上传文件夹/批量上传：前端已在上传任务开始前统一做过同名冲突预检查，
        // 这里跳过逐级同名检查，避免同一任务的后续批次把前一批刚创建的目录误判为“已存在”
        if (Boolean.TRUE.equals(skipDuplicateCheck)) {
            fileManage.getParams().put("skipDuplicateCheck", Boolean.TRUE);
        }
        // 请求级失败后的自动重试批次：内容相同的“已存在”说明上一次请求已成功，按跳过处理
        if (Boolean.TRUE.equals(retryUpload)) {
            fileManage.getParams().put("retryUpload", Boolean.TRUE);
        }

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
    public AjaxResult uploadBatchFilesInDirectory(MultipartFile[] files, FileManage fileManage, String parentId, String parentPath,
                                                  Boolean skipDuplicateCheck, Boolean retryUpload) {
        fileManage.setParentId(parentId);

        // 初始化params并设置parentPath
        if (fileManage.getParams() == null) {
            fileManage.setParams(new java.util.HashMap<>());
        }
        fileManage.getParams().put("parentPath", parentPath);

        // 同上：前端已做过同名冲突预检查，后续批次跳过逐级同名检查以复用本次任务已创建的目录
        if (Boolean.TRUE.equals(skipDuplicateCheck)) {
            fileManage.getParams().put("skipDuplicateCheck", Boolean.TRUE);
        }
        // 请求级失败后的自动重试批次：内容相同的“已存在”说明上一次请求已成功，按跳过处理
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
            }
            uploadResults.add(uploadResult);
        }

        result.put("code", 200);
        result.put("msg", "批量上传成功");
        result.put("data", uploadResults);
        return result;
    }

    /**
     * 操作日志里指代某个版本时用文件名，不要再用 versionName。
     *
     * versionName / versionDesc 已不再对用户展示、也不再要求填写
     * （每次上传都写死成不到位的默认值，反而是在误导），
     * 所以日志文本改用真正的文件名：original_name 优先，回退物理名。
     */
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
                // 文件不存在，返回明确错误，避免空响应导致前端下载空文件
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

            // 下载前校验物理文件是否存在，避免因路径错误/文件被删导致返回空文件
            File physicalFile = new File(fileManage.getFilePath());
            if (!physicalFile.exists() || !physicalFile.isFile()) {
                writeDownloadError(response, "物理文件缺失，无法下载");
                return;
            }

            /*
             * 同 downloadVersionFile：用 original_name（展示名），不用 file_name。
             *
             * 主表 file_name 在「归档新版本」时会同步成模板的 originalName，
             * 但它是最初上传那个名字的副本 —— 连续传版本时未必跟得上；
             * 当前版本的 original_name 才是准确的那个。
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

        // 打包下载
        String zipName = "文件打包下载_" + System.currentTimeMillis() + ".zip";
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
     * 5.修改文件路径（移动到目标目录）
     */
    @PreAuthorize("@ss.hasPermi('system:file:move')")
    @Log(title = "文件管理", businessType = BusinessType.UPDATE)
    @PutMapping("/move/{fileId}")
    public AjaxResult moveFile(@PathVariable String fileId, @RequestParam String targetPath) {
        // 归档不锁「修改路径」：仅调整目录归属，不改内容与附件。
        // 可见性与可操作性交由菜单/按钮权限控制（目前限管理与审核）。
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
        // 归档不锁「设置标签」：标签是元数据，不触碰内容与附件。
        // 可见性与可操作性交由菜单/按钮权限控制（目前限管理与审核）。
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
        // 归档不锁「版本标签」：同为元数据，不触碰内容与附件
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
        // 归档锁定：归档需求不可物理删除（需求级「作废」才是允许的软删除）。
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
    @PreAuthorize("@ss.hasPermi('system:file:batchRemove')")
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
    @PreAuthorize("@ss.hasPermi('system:file:batchRemove')")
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
                        // 已被删除（可能被并发的另一次删除处理掉），静默跳过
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
                    // SQL Server 死锁牺牲品：等待片刻后自动重试（并发重复删除时的典型现象）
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
        // 归档锁定：文件夹自身无状态，但级联删除会波及子孙中的归档需求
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
     * .全部目录（只含文件夹）—— 归档时选「目标路径」用。
     * 归档时自动搜索
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/dirTree")
    public AjaxResult dirTree() {
        return AjaxResult.success(fileManageService.listAllFolders());
    }

    /**
     * .查询文件管理列表
     * 对所有用户开放，公示「已归档及以上」的需求**。
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/list")
    public TableDataInfo list(FileManage fileManage) {
        fileManage.getParams().put("minAuditStatus", ReqStatusEnum.ARCHIVED.getCode());
        List<FileManage> list = fileManageService.selectFileManageList(fileManage);
        return getDataTable(list);
    }

    /**
     * .需求中心列表（扁平分页，不含文件夹）
     * 按登录角色决定可见状态与数据范围。
     */
    @PreAuthorize("@ss.hasPermi('system:file:check:list')")
    @GetMapping("/req/list")
    public TableDataInfo reqList(FileManage fileManage) {
        startPage();
        List<FileManage> list = fileManageService.selectReqList(fileManage);
        return getDataTable(list);
    }

    /**
     * .上传审核（通过 / 驳回）
     * 仅「待审核」状态的需求可审；审核意见必填。每次审核追加一行 {@code sys_file_check}，
     */
    @PreAuthorize("@ss.hasPermi('system:file:check:audit')")
    @Log(title = "上传审核", businessType = BusinessType.UPDATE)
    @PostMapping("/check")
    public AjaxResult check(@RequestBody Map<String, Object> body) {
        String fileId = body.get("fileId") == null ? null : String.valueOf(body.get("fileId"));
        String checkResult = body.get("checkResult") == null ? null : String.valueOf(body.get("checkResult"));
        String remark = body.get("remark") == null ? null : String.valueOf(body.get("remark"));
        return fileCheckService.check(fileId, checkResult, remark);
    }

    /**
     * .查询某需求的审核记录（详情页时间线用，按审核时间正序）
     */
    @PreAuthorize("@ss.hasPermi('system:file:check:list')")
    @GetMapping("/check/list/{fileId}")
    public AjaxResult checkList(@PathVariable("fileId") String fileId) {
        return AjaxResult.success(fileCheckService.listByFileId(fileId));
    }

    /**
     * 提交需求（「我的提交」页顶端入口）——直接进审核。
     */
    @PreAuthorize("@ss.hasPermi('system:file:req:submit')")
    @Log(title = "提交需求", businessType = BusinessType.INSERT)
    @PostMapping("/req/submitNew")
    public AjaxResult submitNewReq(MultipartFile file, String fileName, String remark) {
        return fileManageService.submitNewRequirement(file, fileName, remark);
    }

    /**
     * .替换需求附件（仅 10 待审核 / 20 已驳回 状态）
     * <p>
     * 驳回后重新上传同名文件会被普通上传入口的同名校验拦截，因此「重新提交」
     * 通过本接口替换原记录的附件完成。
     */
    @PreAuthorize("@ss.hasPermi('system:file:req:edit')")
    @Log(title = "需求修改", businessType = BusinessType.UPDATE)
    @PostMapping("/req/submitChange")
    public AjaxResult submitReqChange(MultipartFile file, String fileId, String tags, String remark) {
        // tags 以逗号分隔传递；null 表示本次不改标签，空字符串表示清空
        List<String> tagList = null;
        if (tags != null) {
            tagList = new ArrayList<>();
            for (String t : tags.split(",")) {
                String v = t.trim();
                if (!v.isEmpty() && !tagList.contains(v)) {
                    tagList.add(v);
                }
            }
        }
        return fileReqEditService.submitChange(file, fileId, tagList, remark);
    }

    /**
     * .审核中心列表（与当前审核人员相关的需求）
     * 审核能看到相关需求的全部状态。
     */
    @PreAuthorize("@ss.hasPermi('system:file:audit:center')")
    @GetMapping("/req/auditCenter/list")
    public TableDataInfo auditCenterList(FileManage fileManage, String auditTab) {
        // auditTab 不是 FileManage 的属性，Spring 不会自动绑到 params 里，
        // 必须显式接收再放入 —— 否则 SQL 里的 <if> 全部跳过，三个 Tab 都返回全部数据
        fileManage.getParams().put("auditTab", auditTab);
        startPage();
        List<FileManage> list = fileManageService.selectAuditCenterList(fileManage);
        return getDataTable(list);
    }

    /**
     * .我的提交列表（提交方视角）
     * 查「本人上传」的需求，<b>不做状态可见性过滤</b> ——
     * 提交方对自己的提交物应看到全部状态（含 40 已归档，
     */
    @PreAuthorize("@ss.hasPermi('system:file:req:mysubmit')")
    @GetMapping("/req/mySubmit/list")
    public TableDataInfo mySubmitList(FileManage fileManage) {
        startPage();
        List<FileManage> list = fileManageService.selectMySubmitList(fileManage);
        return getDataTable(list);
    }

    /**
     * .首页统计（快捷入口的数量一览）
     * <p>
     * 按登录角色返回**一组**数据，前端据此渲染卡片：
     * <p>
     * <b>不加权限注解</b>：首页是每个登录用户都会看到的，
     * 不应要求某个业务权限。数据范围与角色判定均在 Service 层完成，
     * 提交方只能拿到本人（create_by 锁死）的统计。
     */
    @GetMapping("/home/summary")
    public AjaxResult homeSummary() {
        return AjaxResult.success(fileManageService.homeSummary());
    }

    /**
     * .需求时间线（审核记录 + 操作日志）
     * <p>
     * 两个来源分开返回，由前端合并排序后展示：
     * {@code checks} 是结构化审核记录（含审核意见），{@code logs} 是通用操作流水。
     * <p>
     * <b>去重</b>：审核动作两处都会写，时间线只保留 {@code checks} 那一条，
     * 否则会出现「审核驳回」与「check_reject」两个重复节点。
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/req/timeline/{fileId}")
    public AjaxResult timeline(@PathVariable("fileId") String fileId) {
        Map<String, Object> data = new LinkedHashMap<>();
        try {
            data.put("checks", fileCheckService.listByFileId(fileId));
        } catch (Exception e) {
            log.error("查询审核记录失败：fileId={}", fileId, e);
            data.put("checks", new ArrayList<>());
        }
        try {
            FileOperLog logQuery = new FileOperLog();
            logQuery.setFileId(fileId);
            List<FileOperLog> allLogs = fileOperLogService.selectFileOperLogList(logQuery);
            // 审核动作会**同时**写两处：
            //   sys_file_check    —— 结构化审核记录（含审核意见），信息更完整
            //   sys_file_oper_log —— 通用操作流水（changeStatus 的职责）
            // 两者都并入时间线会导致同一动作出现两个节点（一个中文、一个英文 oper_type）。
            // 这里剔除操作日志中的审核类型，只保留 sys_file_check 那一条。
            List<FileOperLog> logs = new ArrayList<>();
            if (allLogs != null) {
                String passType = ReqActionEnum.CHECK_PASS.getOperType();
                String rejectType = ReqActionEnum.CHECK_REJECT.getOperType();
                for (FileOperLog item : allLogs) {
                    String operType = item.getOperType();
                    if (passType.equals(operType) || rejectType.equals(operType)) {
                        continue;
                    }
                    logs.add(item);
                }
            }
            data.put("logs", logs);
        } catch (Exception e) {
            log.error("查询操作日志失败：fileId={}", fileId, e);
            data.put("logs", new ArrayList<>());
        }
        return AjaxResult.success(data);
    }

    /**
     * .派发到组（40 已归档 → 50 开发中）——**可一次多选**
     * <p>
     * 请求体：
     * <pre>
     * {
     *   "fileId":     "...",
     *   "lineTypes":  ["system", "industrial_dev"],
     *   "remark":     "可选"
     * }
     * </pre>
     * 线路取值（V1.4）：{@code system} 系统线 / {@code data} 数据组 /
     * {@code industrial_dev} 工业化线·开发 / {@code industrial_test} 工业化线·测试。
     * <p>
     * 一次提交的多条线在同一个事务里写入；任一条不合法（无权限 / 重复派发）
     * 则整个请求失败，不做“部分成功”。
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:group')")
    @Log(title = "需求派发", businessType = BusinessType.UPDATE)
    @PostMapping("/req/assignGroup")
    @SuppressWarnings("unchecked")
    public AjaxResult assignGroup(@RequestBody Map<String, Object> body) {
        String fileId = body == null || body.get("fileId") == null ? null : String.valueOf(body.get("fileId"));
        String remark = body == null || body.get("remark") == null ? null : String.valueOf(body.get("remark"));
        Object raw = body == null ? null : body.get("lineTypes");
        List<String> lineTypes = raw instanceof List ? (List<String>) raw : new ArrayList<>();
        return fileAssignService.assignToGroups(fileId, lineTypes, remark);
    }

    /**
     * .组内派人（写人员级派发 + 按线路模板生成全部过程记录）
     * <p>
     * 前提：需求已由审核派发到组且主线为 50 开发中。
     * 派发人员只能派发本人所属线路（system / industrial / data 角色标记，
     * 数据组由 T32 建立）。
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    @Log(title = "需求派发", businessType = BusinessType.UPDATE)
    @PostMapping("/req/assignStaff")
    public AjaxResult assignStaff(@RequestBody Map<String, Object> body) {
        String fileId = body == null || body.get("fileId") == null ? null : String.valueOf(body.get("fileId"));
        String lineType = body == null || body.get("lineType") == null ? null : String.valueOf(body.get("lineType"));
        String remark = body == null || body.get("remark") == null ? null : String.valueOf(body.get("remark"));
        Long devUserId = null;
        Object devObj = body == null ? null : body.get("devUserId");
        if (devObj != null && StringUtils.isNotEmpty(String.valueOf(devObj))) {
            try {
                devUserId = Long.valueOf(String.valueOf(devObj));
            } catch (NumberFormatException e) {
                return AjaxResult.error("开发人员ID格式不正确");
            }
        }
        return fileAssignService.assignToStaff(fileId, lineType, devUserId, remark);
    }

    /**
     * .按线路查询可派发的开发人员（后端过滤，不依赖前端）
     * <p>
     * 只返回持有该线路角色标记且启用、未删除的用户。
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    @GetMapping("/req/devUsers/{lineType}")
    public AjaxResult devUsers(@PathVariable("lineType") String lineType) {
        return AjaxResult.success(fileAssignService.listDevUsers(lineType));
    }

    /**
     * .「我的任务」：当前登录用户的过程清单（含需求展示信息）。
     * <p>
     * 数据范围由后端锁死在本人（用 dev_user_id），前端传什么都不影响。
     */
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    @GetMapping("/req/myTasks")
    public AjaxResult myTasks(String status) {
        return AjaxResult.success(fileAssignService.listMyTasks(status));
    }

    /**
     * .开发人员标记过程完成（提交验收）。
     * <p>
     * 完成后状态为「待验收」(1)，**不代表流程结束** —— 要派发人员验收后才是完成。
     * 需附件的过程必须一并上传附件。
     */
    @PreAuthorize("@ss.hasPermi('system:file:finish')")
    @Log(title = "开发任务", businessType = BusinessType.UPDATE)
    @PostMapping("/req/process/complete")
    public AjaxResult completeProcess(MultipartFile file, String processId, String remark) {
        return fileAssignService.completeProcess(processId, file, remark);
    }

    /**
     * .查询某需求的过程记录（按线路、序号排序）
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/req/process/list/{fileId}")
    public AjaxResult processList(@PathVariable("fileId") String fileId) {
        return AjaxResult.success(fileAssignService.listProcesses(fileId));
    }

    /**
     * .查询某需求的派发记录（按派发时间倒序）
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/req/assign/list/{fileId}")
    public AjaxResult assignList(@PathVariable("fileId") String fileId) {
        return AjaxResult.success(fileAssignService.listByFileId(fileId));
    }

    /**
     * .归档需求（30 审核通过 → 40 已归档）
     * <p>
     * 归档后生成唯一需求编号（{@code REQ-yyyyMMdd-0001}），需求进入需求库、内容锁定、可被派发。
     * 编号唯一性由索引 {@code uk_sys_file_req_code} 兜底，并发归档时允许跳号。
     * <p>
     * 请求体可带：
     * <ul>
     *     <li>{@code remark} —— 归档说明，记入需求时间线（可选）</li>
     *     <li>{@code targetPath} —— 归档同时把文件挪到该目录，如 {@code /项目A/业务1/}；
     *         **必填**；目录不存在时会自动逐级创建</li>
     * </ul>
     */
    /**
     * .归档时选「并入需求」的候选：按目录ID列出已归档的文件。
     * <p>
     * 不复用 /list —— 那条路会过 resolveParentId 与 minAuditStatus，
     * 两个前置条件都会让“查不到”变成黑盒。这里按 parentId 直查，只认已归档。
     */
    @PreAuthorize("@ss.hasPermi('system:file:archive')")
    @GetMapping("/req/mergeTargets/{parentId}")
    public AjaxResult mergeTargets(@PathVariable("parentId") String parentId) {
        return AjaxResult.success(fileManageService.listMergeTargets(parentId));
    }

    /**
     * .归档自动填路径：按文件名前缀（截断 V 之前）匹配库里已有的同系列文件。
     * <p>
     * 命中时返回那个文件所在目录与归属信息，让审核不必手找；
     * 未命中返回 {@code matched=false}，不是错误。
     */
    @PreAuthorize("@ss.hasPermi('system:file:archive')")
    @GetMapping("/req/matchByName/{fileId}")
    public AjaxResult matchByName(@PathVariable("fileId") String fileId) {
        return AjaxResult.success(fileManageService.matchExistingByName(fileId));
    }

    /**
     * .需求归档
     * 项目名称与业务类型继承targetPath目录（2026-09-18）：
     */
    @PreAuthorize("@ss.hasPermi('system:file:archive')")
    @Log(title = "需求归档", businessType = BusinessType.UPDATE)
    @PostMapping("/req/archive")
    public AjaxResult archiveReq(@RequestBody ReqArchiveDTO dto) {
        return fileReqArchiveService.archive(dto);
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
