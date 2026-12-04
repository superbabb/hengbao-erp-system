package com.ruoyi.file.service.impl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.config.RuoYiConfig;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.file.FileUploadUtils;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.domain.vo.FileInfo;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.service.IFileManageService;
import com.ruoyi.file.service.IFileVersionService;
import com.ruoyi.file.util.VersionParser;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文件上传链路：查重、目录建立、记录落库与通知。
 */
@Component
@Slf4j
public class FileUploadHandler {

    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private IFileVersionService fileVersionService;

    /** 站内通知：新需求提交后提醒审核人员 */
    @Autowired
    private com.ruoyi.file.service.ISysUserNoticeService sysUserNoticeService;

    @Autowired
    private FileSupport fileSupport;

    @Autowired
    private FileTagHandler fileTagHandler;

    /**
     * 1.1上传文件并保存记录
     *
     * @param file       上传的文件
     * @param fileManage 文件信息
     * @param startDirId 本次批次的起始目录 ID
     * @return 结果
     */
    public AjaxResult uploadFile(MultipartFile file, FileManage fileManage, String startDirId) {
        try {
            // 1. 解析文件信息
            FileInfo fileInfo = FileInfo.fromMultipartFile(file);

            // 1.1 根目录不允许直接上传裸文件（没有所属文件夹），给出明确提示
            if (fileInfo.getRelativePath() == null || fileInfo.getRelativePath().isEmpty()) {
                return AjaxResult.error("文件缺少所属文件夹，不能直接上传到根目录，请先进入目标文件夹后再上传");
            }

            // 2. 处理相对路径
            processRelativePath(fileInfo, fileManage);

            // 3. 检查是否存在相同文件
            FileManage existingFile = findExistingFile(fileInfo, fileManage);

            // 4. 已存在同名文件时按重复上传处理
            if (existingFile != null) {
                return handleExistingFile(fileManage);
            } else {
                // 5. 不存在相同文件，创建新文件
                return createNewFile(file, fileInfo, fileManage, null, startDirId);
            }
        } catch (Exception e) {
            log.error("文件上传失败：{}", file.getOriginalFilename(), e);
            return AjaxResult.error(e.getMessage());
        }
    }

    /**
     * 在指定目录下上传文件并保存记录
     *
     * @param file       上传的文件
     * @param fileManage 文件信息
     * @param parentId   父目录ID
     * @param parentPath 父目录路径
     * @return 结果
     */
    public AjaxResult uploadFileInDirectory(MultipartFile file, FileManage fileManage, String parentId, String parentPath) {
        try {
            // 1. 解析文件信息
            FileInfo fileInfo = FileInfo.fromMultipartFile(file);

            // 2. 处理 relativePath 为 null 的情况
            String relativePath = fileInfo.getRelativePath();
            if (relativePath == null) {
                relativePath = "";
            }

            // 3. 处理 processedRelativePath，确保永远不为 null
            String processedRelativePath;
            if (parentPath == null || parentPath.equals("/")) {
                processedRelativePath = relativePath;  // relativePath 已经确保不为 null
            } else {
                // 如果 parentPath 以 "/" 开头，去掉开头的 "/"
                String cleanParentPath = parentPath.startsWith("/") ? parentPath.substring(1) : parentPath;
                // 如果 relativePath 为空，直接使用 cleanParentPath
                if (relativePath.isEmpty()) {
                    processedRelativePath = cleanParentPath;
                } else {
                    processedRelativePath = cleanParentPath + "/" + relativePath;
                }
                // 去除多余的空格和斜杠
                processedRelativePath = processedRelativePath.replaceAll("^/", "").replaceAll("/+", "/");
            }

            // 确保 processedRelativePath 不为 null（兜底）
            if (processedRelativePath == null) {
                processedRelativePath = "";
            }

            fileInfo.setProcessedRelativePath(processedRelativePath);

            // 4. 检查是否存在相同文件
            FileManage existingFile = findExistingFile(fileInfo, fileManage);

            // 5. 已存在同名文件时按重复上传处理
            if (existingFile != null) {
                return handleExistingFile(fileManage);
            }

            // 6. 不存在相同文件，创建新文件
            return createNewFile(file, fileInfo, fileManage, null, parentId);
        } catch (Exception e) {
            log.error("文件上传失败：{}", file.getOriginalFilename(), e);
            return AjaxResult.error(e.getMessage());
        }
    }

    /**
     * 1.4 处理相对路径，相对路径原样保留
     *
     * @param fileInfo   文件信息
     * @param fileManage 文件管理信息
     */
    private void processRelativePath(FileInfo fileInfo, FileManage fileManage) {
        String relativePath = fileInfo.getRelativePath();
        // 项目名有独立列 project_name 保存，相对路径原样保留
        fileInfo.setProcessedRelativePath(relativePath == null ? "" : relativePath);
    }

    /**
     * 1.5查找已存在的文件
     *
     * @param fileInfo   文件信息
     * @param fileManage 文件管理信息
     * @return 已存在的文件信息
     */
    private FileManage findExistingFile(FileInfo fileInfo, FileManage fileManage) {
        String projectName = fileManage.getProjectName();
        String fileName = fileInfo.getFullFileName();
        String processedRelativePath = fileInfo.getProcessedRelativePath();
        String currentPath = processedRelativePath.isEmpty() ? "/" : "/" + fileInfo.getProcessedRelativePath();

        FileManage query = new FileManage();
        query.setProjectName(projectName);
        query.setFileName(fileName);
        query.setIsFolder("0");
        query.setCurrentPath(currentPath);

        List<FileManage> fileList = fileManageMapper.selectFileManageList(query);
        return fileList != null && !fileList.isEmpty() ? fileList.get(0) : null;
    }

    /**
     * 1.6 同名文件已存在时的处理：前端自动重试的批次按“已存在跳过”返回，
     * 其余一律返回重复上传错误。
     *
     * @param fileManage 文件管理信息
     * @return 结果
     */
    private AjaxResult handleExistingFile(FileManage fileManage) {
        if (isRetryUpload(fileManage)) {
            AjaxResult skipped = AjaxResult.success("文件已存在，已跳过（自动重试）");
            skipped.put("skipped", true);
            return skipped;
        }
        return AjaxResult.error("文件已存在，请勿重复上传；如需更新文件内容请使用“上传新版本”");
    }

    /**
     * 同系列版本查重：按文件名前缀（V 之前的部分）圈定同系列，再比较版本号；
     * 判重范围是所有人，状态为已驳回(20)的记录跳过。
     *
     * @param prefix       文件名前缀，由 extractNamePrefix 截出
     * @param versionLabel 版本标签，由 extractVersionLabel 解析（如 1.3）
     * @param excludeFileId 需排除的文件ID
     * @return 命中的重复记录；无重复时返回 null
     */
    private FileManage findVersionDuplicate(String prefix, String versionLabel, String excludeFileId) {
        if (StringUtils.isEmpty(prefix) || StringUtils.isEmpty(versionLabel)) {
            // 无版本号时不判重
            return null;
        }
        List<FileManage> series = fileManageMapper.selectSeriesByOriginalNamePrefix(prefix, null);
        if (series == null || series.isEmpty()) {
            return null;
        }
        for (FileManage f : series) {
            /* 重新提交时文件名未变，需排除自身记录 */
            if (!StringUtils.isEmpty(excludeFileId) && excludeFileId.equals(f.getFileId())) {
                continue;
            }
            String other = IFileManageService.extractVersionLabel(f.getCurrentVersionOriginalName());
            if (!versionLabel.equals(other)) {
                continue;
            }
            if (ReqStatusEnum.REJECTED.getCode().equals(f.getAuditStatus())) {
                continue;
            }
            return f;
        }
        return null;
    }

    /**
     * 查重并组装拒绝提示。
     *
     * @param displayName   展示文件名
     * @param excludeFileId 要排除的文件（重新提交时传自身，新建提交传 null）
     * @return 命中重复时返回错误结果；无重复返回 null
     */
    public AjaxResult checkSeriesDuplicate(String displayName, String excludeFileId) {
        String prefix = IFileManageService.extractNamePrefix(displayName);
        String versionLabel = IFileManageService.extractVersionLabel(displayName);
        FileManage dup = findVersionDuplicate(prefix, versionLabel, excludeFileId);
        if (dup == null) {
            return null;
        }
        return AjaxResult.error("您已上传过该文件的 V" + versionLabel + " 版本（「"
                + dup.getCurrentVersionOriginalName() + "」，当前状态："
                + ReqStatusEnum.labelOf(displayStatus(dup.getAuditStatus())) + "），请确认版本号后再提交");
    }

    /**
     * 对提交方展示的状态码：40 及以上（已归档 / 开发中 / 已完成）统一归为已归档，
     * 30 及以下（待审核 / 已驳回 / 审核通过）原样返回。
     *
     * @param code 原始状态码
     * @return 用于展示的状态码
     */
    private String displayStatus(String code) {
        return ReqStatusEnum.isArchivedOrAbove(code)
                ? ReqStatusEnum.ARCHIVED.getCode()
                : code;
    }

    /**
     * 流程发起页预检：返回同系列文件清单及该版本是否已存在
     * （判重与提交时使用 {@link #findVersionDuplicate} 同一方法）；
     * 上传人取自登录态，不接受前端传参。
     *
     * @param fileName 展示文件名
     * @return 结果
     */
    public AjaxResult checkReqSeries(String fileName) {
        String prefix = IFileManageService.extractNamePrefix(fileName);
        String versionLabel = IFileManageService.extractVersionLabel(fileName);
        String loginName = SecurityUtils.getUsername();

        /* 数据放在 AjaxResult 的 data 中返回 */
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("prefix", prefix);
        data.put("versionLabel", versionLabel);

        /* 展示范围：所有上传人的同系列文件，并带出上传人 */
        List<FileManage> all = StringUtils.isEmpty(prefix)
                ? new ArrayList<FileManage>()
                : fileManageMapper.selectSeriesByOriginalNamePrefix(prefix, null);
        // 本人上传的排在前面（SQL 已按时间倒序）
        if (all != null && !StringUtils.isEmpty(loginName)) {
            all.sort((a, b) -> {
                boolean aMine = loginName.equals(a.getCreateBy());
                boolean bMine = loginName.equals(b.getCreateBy());
                if (aMine == bMine) {
                    return 0;
                }
                return aMine ? -1 : 1;
            });
        }
        List<Map<String, Object>> series = new ArrayList<>();
        if (all != null) {
            for (FileManage f : all) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("fileId", f.getFileId());
                row.put("originalName", f.getCurrentVersionOriginalName());
                row.put("versionLabel",
                        IFileManageService.extractVersionLabel(f.getCurrentVersionOriginalName()));
                // 完整展示名（V1.3 / S1.5）：前端不再自己拼字母
                row.put("versionDisplay",
                        VersionParser.parse(f.getCurrentVersionOriginalName()).getDisplay());
                row.put("auditStatus", displayStatus(f.getAuditStatus()));
                row.put("auditStatusLabel", ReqStatusEnum.labelOf(displayStatus(f.getAuditStatus())));
                row.put("reqCode", f.getReqCode());
                row.put("projectName", f.getProjectName());
                row.put("createTime", f.getCreateTime());
                row.put("createBy", f.getCreateBy());
                row.put("mine", !StringUtils.isEmpty(loginName)
                        && loginName.equals(f.getCreateBy()));
                series.add(row);
            }
        }
        data.put("series", series);

        // 判重：所有人范围
        FileManage dup = findVersionDuplicate(prefix, versionLabel, null);
        data.put("duplicated", dup != null);
        if (dup != null) {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("versionLabel", versionLabel);
            d.put("originalName", dup.getCurrentVersionOriginalName());
            d.put("auditStatus", displayStatus(dup.getAuditStatus()));
            d.put("auditStatusLabel", ReqStatusEnum.labelOf(displayStatus(dup.getAuditStatus())));
            d.put("createTime", dup.getCreateTime());
            data.put("duplicatedWith", d);
        }

        return AjaxResult.success(data);
    }

    /**
     * 是否为前端自动重试的批次（params.retryUpload = true）。
     */
    private boolean isRetryUpload(FileManage fileManage) {
        if (fileManage == null || fileManage.getParams() == null) {
            return false;
        }
        return Boolean.TRUE.equals(fileManage.getParams().get("retryUpload"));
    }

    /**
     * 创建文件记录 + 版本记录，并落盘。
     *
     * @param file              上传的文件
     * @param fileInfo          文件信息
     * @param fileManage        文件管理信息
     * @param forcedAuditStatus 强制初始状态；为 null 时按 {@link #resolveInitialAuditStatus()} 决定
     * @param startDirId        本次批次的起始目录 ID（root 或已有目录）；一次请求内所有文件共用
     * @return 结果
     */
    private AjaxResult createNewFile(MultipartFile file, FileInfo fileInfo, FileManage fileManage,
                                     String forcedAuditStatus, String startDirId) throws Exception {
        // 生成新文件名 (99_20260526143704_0001.txt)，无后缀时不加尾点
        String extSuffix = StringUtils.isEmpty(fileInfo.getExtension()) ? "" : "." + fileInfo.getExtension();
        String newFileName = fileInfo.getBaseName() + "_" + fileInfo.getTimestamp() + "_" + "0001" + extSuffix;
        // 上传文件
        String uploadDirPath = RuoYiConfig.getUploadPath() + DateUtils.datePathByWeek() + "/" + fileInfo.getProcessedRelativePath();
        fileInfo.setNewFileName(newFileName);
        fileInfo.setUploadDirPath(uploadDirPath);

        FileUploadUtils.upload(uploadDirPath, file, newFileName);

        // 保存文件信息
        saveFileManageInfo(fileInfo, fileManage, forcedAuditStatus, startDirId);

        // 保存版本信息
        saveFileVersion(fileInfo, fileManage, forcedAuditStatus);

        // 构建返回结果
        return fileSupport.buildResult(fileManage, "成功创建文件");
    }

    /**
     * 上传时的初始审核状态：管理员为已完成(60)，非管理员为待审核(10)。
     */
    private String resolveInitialAuditStatus() {
        return SecurityUtils.isAdmin()
                ? ReqStatusEnum.FINISHED.getCode()
                : ReqStatusEnum.PENDING.getCode();
    }

    /**
     * 1.8保存文件管理信息
     *
     * @param fileInfo          文件信息
     * @param fileManage        文件管理信息
     * @param forcedAuditStatus 强制初始状态
     * @param startDirId        本次批次的起始目录 ID
     */
    private void saveFileManageInfo(FileInfo fileInfo, FileManage fileManage, String forcedAuditStatus,
                                    String startDirId) {
        // 生成唯一ID
        String fileId = String.valueOf(IdUtil.getSnowflake().nextId());
        String processedRelativePath = fileInfo.getProcessedRelativePath();
        //在processedRelativePath最前面加一个“/”
        String currentPath = fileSupport.normalizeDirPath(processedRelativePath);

        String fileType = fileInfo.getExtension();
        long fileSize = fileInfo.getSize();

        String uploadDirPath = fileInfo.getUploadDirPath();
        String newFileName = fileInfo.getNewFileName();

        // 设置文件基本信息
        fileManage.setFileId(fileId);
        // 保存文件所在目录信息
        // 仅“文件夹/批量上传”（relativePath 非空）需要检查同名文件夹；单文件上传（relativePath 空）复用目录即可
        boolean isFolderUpload = fileInfo.getRelativePath() != null && !fileInfo.getRelativePath().isEmpty();
        // 前端在上传任务开始前已统一预检查同名冲突；同一任务的后续批次跳过逐级检查，
        // 直接复用前一批刚创建的目录，避免被误判为“已存在”（分批上传必需）
        boolean skipDuplicateCheck = isSkipDuplicateCheck(fileManage);
        /*
         * 起始目录由调用方显式传入，不再从 fileManage.getParentId() 读。
         * 同一个 fileManage 在一次批量请求里被所有文件共用，
         * 若从它读，上一个文件写回的目录会变成下一个文件的起点，
         * 后续顶层目录就被挂到上一个目录下面（parent_id 与 current_path 不一致）。
         */
        String parentId = determineParentId(processedRelativePath, startDirId, fileManage,
                isFolderUpload && !skipDuplicateCheck);
        fileManage.setParentId(parentId);
        fileManage.setFileName(fileInfo.getFullFileName());
        fileManage.setIsFolder("0");
        // 初始审核状态：forcedAuditStatus 非空时以它为准，为空时取 resolveInitialAuditStatus()
        fileManage.setAuditStatus(forcedAuditStatus != null ? forcedAuditStatus : resolveInitialAuditStatus());
        fileManage.setFileType(fileType);
        fileManage.setFileSize(fileSize);

        fileManage.setCurrentPath(currentPath);
        // 目录与文件名之间补分隔符：uploadDirPath 可能不含尾斜杠
        String filePath = uploadDirPath;
        if (!filePath.endsWith("/") && !filePath.endsWith("\\")) {
            filePath = filePath + "/";
        }
        fileManage.setFilePath(filePath + newFileName);

        log.info("文件路径: {}", fileManage.getFilePath());
        log.info("uploadDirPath: {}", uploadDirPath);
        log.info("newFileName: {}", newFileName);

        // 保存到数据库
        fileSupport.insertFileManage(fileManage);
        fileTagHandler.saveFileTags(fileId, fileManage.getTags());
    }

    /**
     * 1.8.1确定父目录ID
     *
     * @param processedRelativePath 已处理的相对路径
     * @param startDirId            本次批次的起始目录 ID（root 或已有目录）；为空时按 root
     * @param fileManage            文件信息（只读：项目名、备注、本次已建目录集合等）
     * @param checkDuplicate        是否检查同名文件夹（文件夹/批量上传为 true，单文件上传为 false）
     * @return 父目录 ID
     */
    private String determineParentId(String processedRelativePath, String startDirId,
                                     FileManage fileManage, boolean checkDuplicate) {
        // 起点目录只认显式传入的值：一次请求内不能被上一个文件写回的目录污染
        String baseDirId = (startDirId != null && !startDirId.isEmpty()) ? startDirId : "root";
        if (processedRelativePath.isEmpty()) {
            return baseDirId; // 当前目录下的文件
        }

        String currentDirPath = processedRelativePath.startsWith("/") ? "" : "/";
        String[] pathParts = processedRelativePath.split("/");
        String parentId = baseDirId;
        // 本次请求内已创建的目录，用于区分可复用目录与已存在目录
        Set<String> createdDirs = getCreatedDirs(fileManage);

        // 解析相对路径，逐级创建或查找目录
        for (String dirName : pathParts) {
            if (dirName == null || dirName.isEmpty()) {
                continue;
            }

            currentDirPath += dirName + "/";

            // 查找当前目录是否已存在（同名文件夹不分项目，全局同名应拒绝）
            FileManage dir = findDirectoryByPathAndName(currentDirPath, dirName);
            if (dir == null) {
                // 目录不存在，创建新目录
                dir = createDirectory(parentId, currentDirPath, dirName, fileManage);
                createdDirs.add(dir.getFileId());
            } else if (checkDuplicate && !createdDirs.contains(dir.getFileId()) && !dir.getFileId().equals(baseDirId)) {
                // 目录已存在（历史数据，非本次创建、非起点目录本身）：取消拼接项目名后同名应拒绝
                throw new RuntimeException("文件夹 \"" + dirName + "\" 已存在，请勿重复上传同名文件夹");
            }
            parentId = dir.getFileId();
        }

        return parentId;
    }

    /**
     * 获取本次上传已创建的目录 fileId 集合（挂在 params 上，同一请求内多个文件共享）
     */
    @SuppressWarnings("unchecked")
    private Set<String> getCreatedDirs(FileManage fileManage) {
        if (fileManage.getParams() == null) {
            fileManage.setParams(new HashMap<>());
        }
        Object o = fileManage.getParams().get("createdDirs");
        if (o instanceof Set) {
            return (Set<String>) o;
        }
        Set<String> set = new HashSet<>();
        fileManage.getParams().put("createdDirs", set);
        return set;
    }

    /**
     * 是否跳过逐级同名文件夹检查。
     * 前端在上传任务开始前已对本次上传涉及的所有顶层目录名做过一次预检查，
     * 后续批次传 skipDuplicateCheck=true，直接复用前一批创建的目录，避免被误判为“已存在”。
     */
    private boolean isSkipDuplicateCheck(FileManage fileManage) {
        if (fileManage.getParams() == null) {
            return false;
        }
        return Boolean.TRUE.equals(fileManage.getParams().get("skipDuplicateCheck"));
    }

    /**
     * 1.8.2根据路径和名称查询目录
     *
     * @return 目录信息
     */
    private FileManage findDirectoryByPathAndName(String currentPath, String dirName) {
        FileManage query = new FileManage();
        query.setCurrentPath(currentPath);
        query.setFileName(dirName);
        FileManage exist = fileManageMapper.selectDirectoryByPathAndName(query);
        log.debug("查找目录：currentPath={}, dirName={}, 结果：{}", currentPath, dirName, exist != null ? exist.getFileId() : "null");
        return exist;
    }

    /**
     * 1.8.3创建目录
     *
     * @param dirName     目录名称
     * @param parentId    父目录ID
     * @param currentPath 当前路径
     * @param fileManage  创建者
     * @return 创建的目录对象
     */
    private FileManage createDirectory(String parentId, String currentPath, String dirName, FileManage fileManage) {
        FileManage dir = new FileManage();
        dir.setFileId(String.valueOf(IdUtil.getSnowflake().nextId()));
        dir.setParentId(parentId);
        dir.setProjectName(fileManage.getProjectName());
        dir.setFileName(dirName);
        dir.setIsFolder("1");
        // 文件夹不参与需求流转，状态置空
        dir.setAuditStatus(null);
        dir.setFileType("");
        dir.setFileSize(0L);
        dir.setCurrentPath(currentPath);
        dir.setRemark(fileManage.getRemark());
        // 文件夹的 filePath 使用 currentPath
        dir.setFilePath(currentPath);

        dir.setCreateBy(SecurityUtils.getUsername());
        dir.setCreateTime(DateUtils.getNowDate());
        dir.setUpdateBy(SecurityUtils.getUsername());
        dir.setUpdateTime(DateUtils.getNowDate());

        // 插入目录
        fileManageMapper.insertFileManage(dir);
        fileTagHandler.saveFileTags(dir.getFileId(), fileManage.getTags());

        // 添加日志
        log.info("创建目录：{}，路径：{}，ID：{}", dirName, currentPath, dir.getFileId());

        return dir;
    }

    /**
     * 1.9保存文件版本信息
     *
     * @param fileInfo          文件信息
     * @param fileManage        文件管理信息
     * @param forcedAuditStatus 强制初始状态
     */
    private void saveFileVersion(FileInfo fileInfo, FileManage fileManage, String forcedAuditStatus) {
        FileVersion version = new FileVersion();
        version.setVersionId(fileManage.getFileId());
        version.setFileId(fileManage.getFileId());

        version.setFileName(fileInfo.getNewFileName());
        // 原始文件名（上传时的名字，含扩展名），用于列表展示“最新文件名”
        version.setOriginalName(fileInfo.getFullFileName());
        version.setIsCurrent("1");
        // 与主表保持一致：管理员上传直接已完成，其余待审核。
        version.setAuditStatus(forcedAuditStatus != null ? forcedAuditStatus : resolveInitialAuditStatus());

        /* 版本名从原始文件名解析，解析不到时用「版本1」 */
        String parsedName = fileSupport.parseVersionFromFileName(fileInfo.getFullFileName());
        version.setVersionName(StringUtils.isNotEmpty(parsedName) ? parsedName : "版本1");
        version.setVersionNumber("1");
        // versionDesc 留空

        version.setFileSize(fileManage.getFileSize());
        version.setFilePath(fileManage.getFilePath());

        fileVersionService.insertFileVersion(version);
    }

    /**
     * 提交新需求（单文件，不带目录）
     *
     * @param file     上传的文件
     * @param fileName 用户填写的文件名
     * @param remark   备注
     * @return 结果
     */
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult submitNewRequirement(MultipartFile file, String fileName, String remark) {
        if (file == null || file.isEmpty()) {
            return AjaxResult.error("请选择要上传的文件");
        }
        if (StringUtils.isEmpty(fileName)) {
            return AjaxResult.error("请填写文件名");
        }

        String safeName = cleanSubmittedFileName(fileName);
        if (StringUtils.isEmpty(safeName)) {
            return AjaxResult.error("文件名不合法");
        }

        FileInfo fileInfo = FileInfo.fromMultipartFile(file);
        String originalExt = fileInfo.getExtension();

        /*
         * 展示名使用用户输入的名字（未带后缀时补上原文件扩展名），
         * 物理文件后缀始终取原文件的扩展名。
         */
        String baseName = safeName;
        boolean submittedHasExt = false;
        int dot = safeName.lastIndexOf('.');
        if (dot > 0 && dot < safeName.length() - 1) {
            baseName = safeName.substring(0, dot);
            submittedHasExt = true;
        }
        String displayName = (submittedHasExt || StringUtils.isEmpty(originalExt))
                ? safeName
                : safeName + "." + originalExt;

        /* 同系列版本查重：与其它上传入口一致，提交前做一次后端判重 */
        AjaxResult duplicated = checkSeriesDuplicate(displayName, null);
        if (duplicated != null) {
            return duplicated;
        }

        // 单文件、无目录：挂在 root 下，归档时由审核分配正式路径
        fileInfo.setProcessedRelativePath("");
        fileInfo.setBaseName(baseName);
        fileInfo.setExtension(originalExt);
        fileInfo.setFullFileName(displayName);

        FileManage fileManage = new FileManage();
        fileManage.setRemark(remark);
        // 项目名与业务类型在上传时不填，归档时由审核补齐
        fileManage.setTags(new ArrayList<>());

        try {
            // 固定置「待审核」(10)：提交需求入口固定走审核，不使用 resolveInitialAuditStatus()
            // 单文件提交无目录：起始目录固定为 root
            AjaxResult created = createNewFile(file, fileInfo, fileManage, ReqStatusEnum.PENDING.getCode(), "root");
            if (created != null && created.isSuccess()) {
                notifyReqSubmitQuietly(displayName);
            }
            return created;
        } catch (Exception e) {
            log.error("提交需求失败：{}", fileName, e);
            try {
                org.springframework.transaction.interceptor.TransactionAspectSupport
                        .currentTransactionStatus().setRollbackOnly();
            } catch (Exception ignored) {
                // 可能不在事务中
            }
            return AjaxResult.error("上传失败：" + e.getMessage());
        }
    }

    /**
     * 新需求提交后提醒审核人员。通知属于附加能力，异常不能影响提交结果。
     *
     * @param fileName 需求展示名
     */
    private void notifyReqSubmitQuietly(String fileName) {
        try {
            String who;
            try {
                who = SecurityUtils.getLoginUser().getUser().getNickName();
            } catch (Exception ignored) {
                who = SecurityUtils.getUsername();
            }
            sysUserNoticeService.notifyReqSubmit(fileName, fileName, who);
        } catch (Exception e) {
            log.warn("[FileManage] 审核提醒写入失败 fileName={}", fileName, e);
        }
    }

    /**
     * 清理用户提交的文件名：剥掉路径部分，去掉文件系统非法字符。
     *
     * @param raw 用户输入
     * @return 清理后的文件名；不可用时返回 {@code null}
     */
    private String cleanSubmittedFileName(String raw) {
        if (StringUtils.isEmpty(raw)) {
            return null;
        }
        String name = raw.trim();
        // 取最后一段路径（/ 与 \ 都可能是分隔符）
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        // 非法字符 + 控制字符
        name = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "").trim();
        // "." 与 ".." 是目录语义，不能当文件名
        if (name.isEmpty() || ".".equals(name) || "..".equals(name)) {
            return null;
        }
        // file_name 是 nvarchar(800)，但展示名过长没意义，长度上限收在 200
        if (name.length() > 200) {
            name = name.substring(0, 200);
        }
        return name;
    }
}
