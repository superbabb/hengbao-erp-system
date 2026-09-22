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
 * FileManage 控制器
 *
 * <p>由 FileManageController 按业务域拆分而来（2026-09-19）。
 * 前缀仍为 {@code /system/file}，前端路径不受影响。
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file")
public class FileManageController extends BaseController
{
    private static final Logger log = LoggerFactory.getLogger(FileManageController.class);

    // 本类需要的服务（@Autowired 字段由拆分脚本按组注入）
    @Autowired
    private IFileManageService fileManageService;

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

        // 打包下载（T20：同一个已归档需求时命名成「需求编号-需求名称.zip」）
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
     * 批量下载的 zip 命名（T20，2026-09-21）。
     * <p>
     * 选中的条目**全部属于同一个已归档需求**（`req_code` 相同且非空）时，
     * 命名为「需求编号-需求名称.zip」；否则退回原来的通用名。
     * <p>
     * 为什么不「取第一个的名字」：跨需求批量下载时，用其中某一个的名字命名会误导 ——
     * 打开一看里面是别人的东西。
     * <p>
     * 需求编号在归档时生成（T10），所以没归档过的条目套不上这个命名，走兜底。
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
                // 跨需求：用任何一个的名字都会误导
                return genericBatchZipName();
            }
        }
        if (StringUtils.isEmpty(reqCode)) {
            return genericBatchZipName();
        }
        String safe = safeZipPart(displayName);
        return StringUtils.isEmpty(safe) ? reqCode + ".zip" : reqCode + "-" + safe + ".zip";
    }

    /** 兜底命名：不满足 T20 口径时沿用原来的时间戳名 */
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
     * S7 归档信息区块（2026-09-22 / 按需求文档 §五 规则）。
     * <p>
     * 返回六项：预提交版本（预测值「文件名（版本 x+1）」）、归档版本、归档版本路径、
     * 归档时间、提交人员、提交时间。全部实时算出，不落库。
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
