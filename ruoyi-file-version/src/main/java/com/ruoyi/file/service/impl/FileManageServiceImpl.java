package com.ruoyi.file.service.impl;

import java.io.File;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.*;

import cn.hutool.core.util.IdUtil;
import com.github.pagehelper.PageHelper;
import com.ruoyi.common.config.RuoYiConfig;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.file.FileUploadUtils;
import com.ruoyi.common.utils.file.FileUtils;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.mapper.FileVersionMapper;
import com.ruoyi.file.service.IFileManageService;
import com.ruoyi.file.service.IFileOperLogService;
import com.ruoyi.file.service.IFileVersionService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FilenameUtils;
import com.ruoyi.file.domain.vo.FileInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文件管理Service业务层处理
 *
 * @author ruoyi
 */
@Service
@Slf4j
public class FileManageServiceImpl implements IFileManageService {
    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private FileVersionMapper fileVersionMapper;

    @Autowired
    private IFileVersionService fileVersionService;

    @Autowired
    private IFileOperLogService fileOperLogService;

    // 定义时间戳格式（yyyyMMddHHmmss：年-月-日-时-分-秒，比如20260106134906）
    private static final SimpleDateFormat TIMESTAMP_FORMAT = new SimpleDateFormat("yyyyMMddHHmmss");

    /**
     * 新增文件管理
     *
     * @param fileManage 文件管理
     * @return 结果
     */
    @Override
    public int insertFileManage(FileManage fileManage) {
        fileManage.setCreateBy(SecurityUtils.getUsername());
        fileManage.setCreateTime(DateUtils.getNowDate());

        fileManage.setUpdateBy(SecurityUtils.getUsername());
        fileManage.setUpdateTime(DateUtils.getNowDate());
        return fileManageMapper.insertFileManage(fileManage);
    }

    /**
     * 新建文件夹
     *
     * @param fileManage 文件夹信息
     * @param parentPath 父目录路径
     * @return 结果
     */
    @Override
    public AjaxResult createFolder(FileManage fileManage, String parentPath) {
        String folderName = fileManage.getFileName();
        if (StringUtils.isEmpty(folderName)) {
            return AjaxResult.error("文件夹名称不能为空");
        }
        folderName = folderName.trim();
        if (folderName.isEmpty()) {
            return AjaxResult.error("文件夹名称不能为空");
        }

        // 计算文件夹所在父路径前缀（以 / 开头、以 / 结尾），后面再拼自身名称
        String parentPathPrefix;
        if (StringUtils.isEmpty(parentPath) || "/".equals(parentPath)) {
            parentPathPrefix = "/";
            fileManage.setParentId("root");
        } else {
            String cleanParent = parentPath.startsWith("/") ? parentPath.substring(1) : parentPath;
            parentPathPrefix = "/" + cleanParent + "/";
            if (StringUtils.isEmpty(fileManage.getParentId())) {
                fileManage.setParentId("root");
            }
        }

        // 允许同级重名：自动追加序号后缀，如 文件夹(2)、文件夹(3)，直到不冲突
        String finalFolderName = folderName;
        int seq = 1;
        while (true) {
            FileManage query = new FileManage();
            query.setCurrentPath(parentPathPrefix + finalFolderName + "/");
            query.setFileName(finalFolderName);
            FileManage exist = fileManageMapper.selectDirectoryByPathAndName(query);
            if (exist == null) {
                break;
            }
            seq++;
            finalFolderName = folderName + "(" + seq + ")";
        }
        String currentPath = parentPathPrefix + finalFolderName + "/";

        FileManage folder = new FileManage();
        folder.setFileId(String.valueOf(IdUtil.getSnowflake().nextId()));
        folder.setParentId(fileManage.getParentId());
        folder.setProjectName(fileManage.getProjectName());
        folder.setBusinessType(fileManage.getBusinessType());
        folder.setFileName(finalFolderName);
        folder.setIsFolder("1");
        folder.setFileType("");
        folder.setFileSize(0L);
        folder.setCurrentPath(currentPath);
        folder.setFilePath(currentPath);
        folder.setRemark(fileManage.getRemark());

        folder.setCreateBy(SecurityUtils.getUsername());
        folder.setCreateTime(DateUtils.getNowDate());
        folder.setUpdateBy(SecurityUtils.getUsername());
        folder.setUpdateTime(DateUtils.getNowDate());

        fileManageMapper.insertFileManage(folder);
        return AjaxResult.success("新建文件夹成功：" + finalFolderName);
    }

    /**
     * 批量删除文件管理（包括版本和物理文件）
     *
     * @param fileIds 需要删除的文件管理ID
     * @return 结果
     */
    @Override
    @Transactional
    public int deleteFileManageAndFileByIds(String[] fileIds) {
        int count = 0;
        // 记录所有涉及的文件夹路径，用于后续清理
        Set<String> folderPaths = new HashSet<>();

        for (String fileId : fileIds) {
            // 1. 获取文件信息
            FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
            if (fileManage != null) {
                // 2. 获取该文件的所有版本
                List<FileVersion> versions = fileVersionService.selectFileVersionByFileId(fileId);
                
                // 3. 删除所有版本的物理文件
                for (FileVersion version : versions) {
                    if (version != null && version.getFilePath() != null && !version.getFilePath().isEmpty()) {
                        java.io.File physicalFile = new java.io.File(version.getFilePath());
                        if (physicalFile.exists()) {
                            // 记录父文件夹路径
                            java.io.File parentFolder = physicalFile.getParentFile();
                            if (parentFolder != null) {
                                folderPaths.add(parentFolder.getAbsolutePath());
                            }
                            physicalFile.delete();
                        }
                    }
                }
                
                // 4. 删除版本表数据
                fileVersionService.deleteFileVersionByFileId(fileId);
                
                // 5. 删除文件管理表数据
                fileManageMapper.deleteFileManageById(fileId);
                
                count++;
            }
        }

        // 清理空文件夹
        cleanEmptyFolders(folderPaths);

        return count;
    }

    /**
     * 删除文件夹及其所有内容（包括子文件夹、文件、版本和物理文件）
     * 删除文件 → 记录父文件夹路径 → 删除文件 → 检查文件夹是否为空 → 递归删除空文件夹及父空文件夹
     *
     * @param folderId 文件夹ID
     * @return 结果
     */
    @Override
    @Transactional
    public int deleteFolderAndAllContent(String folderId) {
        return deleteFolderRecursively(folderId);
    }

    /**
     * 递归删除文件夹
     *
     * @param folderId 文件夹ID
     * @return 删除的文件/文件夹数量
     */
    private int deleteFolderRecursively(String folderId) {
        int count = 0;

        // 1. 获取该文件夹下的所有子项（文件和子文件夹）
        FileManage query = new FileManage();
        query.setParentId(folderId);
        List<FileManage> children = fileManageMapper.selectFileManageList(query);

        //如果该文件夹下面查不到文件了，说明该文件夹为空，此时删除文件夹并且记录日志即可
        if (children == null || children.isEmpty()) {
            FileManage folder= fileManageMapper.selectFileManageById(folderId);
            //删除空文件夹，如果非空则报错
            // 删除物理文件夹（如果存在）
            if (folder.getFilePath() != null && !folder.getFilePath().isEmpty()) {
                File physicalFolder = new File(folder.getFilePath());
                if (physicalFolder.exists() && physicalFolder.isDirectory()) {
                    // 检查是否为空文件夹
                    File[] files = physicalFolder.listFiles();
                    if (files == null || files.length == 0) {
                        physicalFolder.delete();
                    }else {
                        return -1;
                    }
                }
            }
            fileManageMapper.deleteFileManageById(folderId);
            fileOperLogService.insertFileOperLog(folder,"delete_file",null,null,"删除空文件夹：" + folder.getCurrentPath());
            return 1;
        }else {
            fileOperLogService.insertFileOperLog(children.get(0),"delete_file",null,null,"删除文件夹及子文件夹：" + children.get(0).getCurrentPath());
        }


        // 2. 递归处理每个子项
        for (FileManage child : children) {
            if ("1".equals(child.getIsFolder())) {
                // 递归删除子文件夹
                count += deleteFolderRecursively(child.getFileId());
            } else {
                // 删除文件（包括版本和物理文件）
                deleteFileWithAllVersions(child.getFileId());
                count++;
            }
        }

        // 3. 删除当前文件夹记录
        fileManageMapper.deleteFileManageById(folderId);
        count++;

        return count;
    }

    /**
     * 删除单个文件及其所有版本和物理文件
     *
     * @param fileId 文件ID
     */
    private void deleteFileWithAllVersions(String fileId) {
        // 获取该文件的所有版本
        List<FileVersion> versions = fileVersionService.selectFileVersionByFileId(fileId);

        // 记录所有涉及的文件夹路径，用于后续清理
        Set<String> folderPaths = new HashSet<>();

        // 删除所有版本的物理文件
        for (FileVersion version : versions) {
            if (version != null && version.getFilePath() != null && !version.getFilePath().isEmpty()) {
                java.io.File physicalFile = new java.io.File(version.getFilePath());
                if (physicalFile.exists()) {
                    // 记录父文件夹路径
                    java.io.File parentFolder = physicalFile.getParentFile();
                    if (parentFolder != null) {
                        folderPaths.add(parentFolder.getAbsolutePath());
                    }
                    physicalFile.delete();
                }
            }
        }

        // 删除版本表数据
        fileVersionService.deleteFileVersionByFileId(fileId);

        // 删除文件管理表数据
        fileManageMapper.deleteFileManageById(fileId);

        // 清理空文件夹
        cleanEmptyFolders(folderPaths);
    }

    /**
     * 删除文件管理信息
     *
     * @param fileId 文件管理ID
     * @return 结果
     */
    @Override
    public int deleteFileManageById(String fileId) {
        return fileManageMapper.deleteFileManageById(fileId);
    }

    /**
     * 清理空文件夹（递归删除空的父文件夹）
     *
     * @param folderPaths 需要检查的文件夹路径集合
     */
    private void cleanEmptyFolders(Set<String> folderPaths) {
        // 将路径按长度排序，确保子目录先被处理
        List<String> sortedPaths = new ArrayList<>(folderPaths);
        sortedPaths.sort((a, b) -> b.length() - a.length()); // 长路径优先（子目录）

        for (String folderPath : sortedPaths) {
            java.io.File folder = new java.io.File(folderPath);
            if (folder.exists() && folder.isDirectory()) {
                // 检查文件夹是否为空
                java.io.File[] files = folder.listFiles();
                if (files == null || files.length == 0) {
                    // 删除空文件夹
                    folder.delete();
                    // 递归检查父文件夹
                    java.io.File parentFolder = folder.getParentFile();
                    if (parentFolder != null) {
                        Set<String> parentPaths = new HashSet<>();
                        parentPaths.add(parentFolder.getAbsolutePath());
                        cleanEmptyFolders(parentPaths);
                    }
                }
            }
        }
    }

    /**
     * 修改文件管理
     *
     * @param fileManage 文件管理
     * @return 结果
     */
    @Override
    public int updateFileManage(FileManage fileManage) {
        fileManage.setUpdateTime(DateUtils.getNowDate());
        fileManage.setUpdateBy(SecurityUtils.getUsername());
        return fileManageMapper.updateFileManage(fileManage);
    }

    /**
     * 查询文件管理
     *
     * @param fileId 文件管理ID
     * @return 文件管理
     */
    @Override
    public FileManage selectFileManageById(String fileId) {
        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        // 验证文件是否属于当前用户
        if (fileManage != null && !com.ruoyi.common.utils.SecurityUtils.getUsername().equals(fileManage.getCreateBy())) {
            return null;
        }
        return fileManage;
    }

    /**
     * 查询文件管理列表
     *
     * @param fileManage 文件管理
     * @return 文件管理集合
     */
    @Override
    public List<FileManage> selectFileManageList(FileManage fileManage, Integer pageNum, Integer pageSize) {
        // 2.特殊处理路径查询 - 优先使用params中的parentPath，否则使用currentPath
        String parentPath = null;
        if (fileManage.getParams() != null && fileManage.getParams().containsKey("parentPath")) {
            parentPath = (String) fileManage.getParams().get("parentPath");
        }

        //3.获取当前文件id
        if (parentPath != null && !parentPath.isEmpty()) {
            if ("/".equals(parentPath)) {
                // 根目录查询时，使用root标识
                fileManage.setParentId("root");
            } else {
                // 非根目录路径，需要解析路径获取目录ID
                String dirId = resolveDirectoryPath(parentPath+"/", fileManage.getCreateBy());
                if (dirId != null) {
                    // 找到目录，使用目录ID作为查询条件
                    fileManage.setParentId(dirId);
                } else {
                    // 目录不存在，返回空列表
                    return java.util.Collections.emptyList();
                }
            }
        }

        //4.在所有辅助查询之后，主查询之前调用startPage()
        PageHelper.startPage(pageNum, pageSize);

        //5.执行主查询，此时会应用分页参数
        return fileManageMapper.selectFileManageList(fileManage);
    }

    @Override
    public List<FileManage> selectFileManageList(FileManage fileManage) {
        // 不带分页的查询方法，直接调用带分页的方法，传入默认值
        return selectFileManageList(fileManage, 1, Integer.MAX_VALUE);
    }


    //=================================================文件上传===========================================================
    /**
     * 1.1上传文件并保存记录
     *
     * @param file       上传的文件
     * @param fileManage 文件信息
     * @return 结果
     */
    @Override
    public AjaxResult uploadFile(MultipartFile file, FileManage fileManage) {
        try {
            // 1. 解析文件信息
            FileInfo fileInfo = FileInfo.fromMultipartFile(file);

            // 2. 处理文件夹命名规则，在最外层目录上加上项目名称(F1452邮储龙年借记卡（adminxm）/来稿/)
            processRelativePath(fileInfo, fileManage);

            // 3. 检查是否存在相同文件
            FileManage existingFile = findExistingFile(fileInfo, fileManage);

            // 4. 存在相同文件则更新版本
            if (existingFile != null) {
                return handleExistingFile(file, fileInfo, existingFile);
            }else {
                // 5. 不存在相同文件，创建新文件
                return createNewFile(file, fileInfo, fileManage);
            }
        }
        catch (Exception e) {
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
    @Override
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

            // 4. 设置父目录ID
            fileManage.setParentId(parentId);

            // 5. 检查是否存在相同文件
            FileManage existingFile = findExistingFile(fileInfo, fileManage);

            // 6. 存在相同文件则更新版本
            if (existingFile != null) {
                return handleExistingFile(file, fileInfo, existingFile);
            }

            // 7. 不存在相同文件，创建新文件
            return createNewFile(file, fileInfo, fileManage);
        }
        catch (Exception e) {
            log.error("文件上传失败：{}", file.getOriginalFilename(), e);
            return AjaxResult.error(e.getMessage());
        }
    }

    /**
     * 1.4处理相对路径，添加项目名后缀
     *
     * @return 处理后的相对路径
     */
    private void processRelativePath(FileInfo fileInfo, FileManage fileManage) {
        String relativePath= fileInfo.getRelativePath();
        String projectName=fileManage.getProjectName();

        if (relativePath == null || relativePath.isEmpty() || projectName == null || projectName.isEmpty()) {
            return ;
        }

        // 分割路径，只处理最顶层目录
        String[] pathParts = relativePath.split("/");
        StringBuilder processedPath = new StringBuilder();

        for (int i = 0; i < pathParts.length; i++) {
            String dirName = pathParts[i];
            if (dirName == null || dirName.isEmpty()) {
                continue;
            }

            if (i == 0) {
                // 只处理最顶层目录，添加项目名后缀（格式：目录名（项目名称））
                String processedDirName = dirName + "（" + projectName + "）";
                processedPath.append(processedDirName).append("/");
            } else {
                // 其他层级目录保持不变
                processedPath.append(dirName).append("/");
            }
        }

        fileInfo.setProcessedRelativePath(processedPath.toString());
    }

    /**
     * 1.5查找已存在的文件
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
     * 1.6处理已存在的文件
     */
    private AjaxResult handleExistingFile(MultipartFile file, FileInfo fileInfo, FileManage existingFile) throws Exception {
        FileVersion currentVersion = fileVersionService.selectCurrentVersionByFileId(existingFile.getFileId());
        if (currentVersion != null) {
            // 比较文件内容
            if (isFileContentSame(file, currentVersion.getFilePath())) {
                // 内容相同视为重复上传：明确拒绝并提示，不静默跳过、不创建新版本
                return AjaxResult.error("文件已存在且内容相同，拒绝重复上传");
            }
            // 文件内容不同，创建新版本
            return uploadNewVersion(file, fileInfo, existingFile);
        }
        return AjaxResult.error("处理已存在文件失败,版本表中丢失数据");
    }

    /**
     * 1.6.1比较文件内容是否相同
     */
    private boolean isFileContentSame(MultipartFile newFile, String existingFilePath) throws Exception {
        File existingFileObj = new File(existingFilePath);
        if (existingFileObj.exists()) {
            byte[] existingContent = Files.readAllBytes(existingFileObj.toPath());
            byte[] newContent = newFile.getBytes();
            return Arrays.equals(existingContent, newContent);
        }
        return false;
    }

    /**
     * 1.6.3上传新版本文件
     *
     * @param file         上传的文件
     * @param existingFile 已存在的文件
     * @return 结果
     * @throws Exception 异常
     */
    private AjaxResult uploadNewVersion(MultipartFile file, FileInfo fileInfo, FileManage existingFile) throws Exception {
        String fileId=existingFile.getFileId();
        // 统计当前文件已存在的版本数量（包括已作废的）
        String maxVersionNumber = fileVersionService.getMaxVersionNumberByFileId(fileId);
        int versionCount = 0;
        if (maxVersionNumber != null && !maxVersionNumber.isEmpty()) {
            try {
                versionCount = Integer.parseInt(maxVersionNumber);
            } catch (NumberFormatException e) {
                versionCount = fileVersionService.countVersionsByFileId(fileId);
            }
        } else {
            versionCount = fileVersionService.countVersionsByFileId(fileId);
        }

        // 生成版本序号（4位数字，前面补0）
        int newVersionSeq = versionCount + 1;
        String versionSeq = String.format("%04d", newVersionSeq);
        // 拼接版本序号生成新文件名（格式：原文件名_时间戳_版本序号.后缀）
        String newFileName = fileInfo.getBaseName() + "_" + fileInfo.getTimestamp() + "_" + versionSeq + "." + fileInfo.getExtension();

        // 上传文件路径：按照 年/月/周 层级存储
        // 2. 获取原有文件路径
        String oldFilePath = existingFile.getFilePath();
        // 3. 核心逻辑：替换最后一个/之后的文件名
        String newFilePath;
        if (StringUtils.hasText(oldFilePath)) {
            // 找到最后一个/的位置
            int lastSlashIndex = oldFilePath.lastIndexOf("/");
            if (lastSlashIndex != -1) {
                // 截取最后一个/之前的部分 + 新文件名
                newFilePath = oldFilePath.substring(0, lastSlashIndex + 1);
            } else {
                // 如果路径中没有/（纯文件名），直接使用新文件名
                newFilePath = RuoYiConfig.getUploadPath() + DateUtils.datePathByWeek();
            }
        }
        else {
            // 如果原路径为空，使用新文件名作为完整路径
            newFilePath = RuoYiConfig.getUploadPath() + DateUtils.datePathByWeek();
        }
        FileUploadUtils.upload(newFilePath, file, newFileName);

        fileInfo.setNewFileName(newFileName);
        fileInfo.setUploadDirPath(newFilePath);
        // 所有旧版本设置为非当前版本
        fileVersionMapper.updateFileVersionToNonCurrent(existingFile.getFileId());

        // 保存新版本信息
        FileVersion version = new FileVersion();
        version.setVersionId(String.valueOf(IdUtil.getSnowflake().nextId()));
        version.setFileId(existingFile.getFileId());

        version.setFileName(newFileName);
        version.setIsCurrent("1");

        version.setVersionName("版本 " + newVersionSeq);
        version.setVersionNumber(String.valueOf(newVersionSeq));
        version.setVersionDesc("文件更新版本");

        version.setFileSize(file.getSize());
        version.setFilePath(newFilePath + newFileName);

        fileVersionService.insertFileVersion(version);

        // 更新文件的最新信息
        existingFile.setFileSize(file.getSize());
        existingFile.setFilePath(version.getFilePath());
        updateFileManage(existingFile);

        return buildResult(existingFile,"文件内容不同，已创建新版本");
    }

    /**
     * 1.7创建新文件
     */
    private AjaxResult createNewFile(MultipartFile file, FileInfo fileInfo, FileManage fileManage) throws Exception {
        // 生成新文件名 (99_20260526143704_0001.txt)
        String newFileName = fileInfo.getBaseName() + "_" + fileInfo.getTimestamp() + "_" + "0001" + "." + fileInfo.getExtension();
        // 上传文件
        String uploadDirPath = RuoYiConfig.getUploadPath() + DateUtils.datePathByWeek() + "/" + fileInfo.getProcessedRelativePath();
        fileInfo.setNewFileName(newFileName);
        fileInfo.setUploadDirPath(uploadDirPath);

        FileUploadUtils.upload(uploadDirPath, file, newFileName);


        // 保存文件信息
        saveFileManageInfo(fileInfo,fileManage);

        // 保存版本信息
        saveFileVersion(fileInfo,fileManage);

        // 构建返回结果
        return buildResult(fileManage,"成功创建文件");
    }

    /**
     * 1.8保存文件管理信息
     */
    private void saveFileManageInfo(FileInfo fileInfo, FileManage fileManage) {
        // 生成唯一ID
        String fileId = String.valueOf(IdUtil.getSnowflake().nextId());
        String processedRelativePath= fileInfo.getProcessedRelativePath();
        //在processedRelativePath最前面加一个“/”
        String currentPath = processedRelativePath.isEmpty() ? "/" : "/" + processedRelativePath;

        String fileType= fileInfo.getExtension();
        long fileSize= fileInfo.getSize();

        String uploadDirPath = fileInfo.getUploadDirPath();
        String newFileName = fileInfo.getNewFileName();

        // 设置文件基本信息
        fileManage.setFileId(fileId);
        //重要：存当前文件的文件夹目录信息到数据库
        fileManage.setParentId(determineParentId(processedRelativePath, fileManage));
        fileManage.setFileName(fileInfo.getFullFileName());
        fileManage.setIsFolder("0");
        fileManage.setFileType(fileType);
        fileManage.setFileSize(fileSize);

        fileManage.setCurrentPath(currentPath);
        fileManage.setFilePath(uploadDirPath + newFileName);

        log.info("文件路径: {}", fileManage.getFilePath());
        log.info("uploadDirPath: {}", uploadDirPath);
        log.info("newFileName: {}", newFileName);

        // 保存到数据库
        insertFileManage(fileManage);
    }

    /**
     * 1.8.1确定父目录ID
     */
    private String determineParentId(String processedRelativePath, FileManage fileManage) {
        if (processedRelativePath.isEmpty()) {
            return "root"; // 根目录下的文件
        }

        String currentDirPath = processedRelativePath.startsWith("/") ? "" : "/";
        String[] pathParts = processedRelativePath.split("/");
        // 如果fileManage已有parentId且不为root，则从该parentId开始；否则从root开始
        String parentId = (fileManage.getParentId() != null && !fileManage.getParentId().isEmpty() && !"root".equals(fileManage.getParentId())) ? fileManage.getParentId() : "root";

        // 解析相对路径，逐级创建或查找目录
        for (String dirName : pathParts) {
            if (dirName == null || dirName.isEmpty()) {
                continue;
            }

            currentDirPath += dirName + "/";

            // 查找当前目录是否已存在
            FileManage dir = findDirectoryByPathAndName(currentDirPath, dirName);
            if (dir == null) {
                // 目录不存在，创建新目录
                dir = createDirectory(parentId, currentDirPath, dirName,  fileManage);
            }
            parentId = dir.getFileId();
        }

        return parentId;
    }

    /**
     * 1.8.2根据路径和名称查找目录
     *
     * @return 目录信息
     */
    private FileManage findDirectoryByPathAndName(String currentPath, String dirName) {
        FileManage query = new FileManage();
        query.setCurrentPath(currentPath);
        query.setFileName(dirName);    log.debug("查找目录：currentPath={}, dirName={}", currentPath, dirName);
        log.debug("查找结果：{}", fileManageMapper.selectDirectoryByPathAndName(query) != null ? fileManageMapper.selectDirectoryByPathAndName(query).getFileId() : "null");
        return fileManageMapper.selectDirectoryByPathAndName(query);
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
        dir.setBusinessType(fileManage.getBusinessType());
        dir.setFileName(dirName);
        dir.setIsFolder("1");
        dir.setFileType("");
        dir.setFileSize(0L);
        dir.setCurrentPath(currentPath);
        dir.setRemark(fileManage.getRemark());
        //为文件夹设置 filePath（使用 currentPath 或空字符串）
        dir.setFilePath(currentPath);  // 或者 dir.setFilePath("");

        dir.setCreateBy(SecurityUtils.getUsername());
        dir.setCreateTime(DateUtils.getNowDate());
        dir.setUpdateBy(SecurityUtils.getUsername());
        dir.setUpdateTime(DateUtils.getNowDate());

        // 插入目录
        fileManageMapper.insertFileManage(dir);

        // 添加日志
        log.info("创建目录：{}，路径：{}，ID：{}", dirName, currentPath, dir.getFileId());

        return dir;
    }

    /**
     * 1.9保存文件版本信息
     */
    private void saveFileVersion(FileInfo fileInfo, FileManage fileManage) {
        FileVersion version = new FileVersion();
        version.setVersionId(fileManage.getFileId());
        version.setFileId(fileManage.getFileId());

        version.setFileName(fileInfo.getNewFileName());
        version.setIsCurrent("1");

        version.setVersionName("版本1");
        version.setVersionNumber("1");
        version.setVersionDesc("文件初始版本");

        version.setFileSize(fileManage.getFileSize());
        version.setFilePath(fileManage.getFilePath());

        fileVersionService.insertFileVersion(version);
    }

    /**
     * 1.10构建新文件的返回结果
     */
    private AjaxResult buildResult(FileManage fileManage,String message) {
        AjaxResult ajax = AjaxResult.success();
        ajax.put("filePath", fileManage.getFilePath());
        ajax.put("message", message);
        return ajax;
    }


    //=======================================================查询文件=====================================================

    /**
     * 2.解析目录路径，获取最终目录ID
     *
     * @param path     目录路径，格式如：/dir1/dir2/dir3/
     * @param createBy 创建者
     * @return 目录ID，如果路径无效返回null
     */
    private String resolveDirectoryPath(String path, String createBy) {
        try {
            // 保存当前分页状态，防止辅助查询消耗分页参数
            ThreadLocal<Boolean> pageLocal = new ThreadLocal<>();
            Boolean isPageEnabled = pageLocal.get();

            // 清除分页状态，确保辅助查询不受影响
            PageHelper.clearPage();

            // 1.构建查询条件
            FileManage dirQuery = new FileManage();
            dirQuery.setIsFolder("1");
            dirQuery.setCurrentPath(path);

            // 查询目录
            List<FileManage> dirList = fileManageMapper.selectFileManageList(dirQuery);

            // 恢复分页状态
            if (isPageEnabled != null && isPageEnabled) {
                // 这里不需要重新设置分页参数，因为主查询前已经调用了startPage()
            }

            if (dirList == null || dirList.isEmpty()) {
                // 目录不存在
                return null;
            }else {
                return dirList.get(0).getFileId();
            }
        } catch (Exception e) {
            // 解析失败
            return null;
        }
    }

    //=======================================================上傳新版本文件=====================================================
    /**
     * 上传文件新版本
     *
     * @param file        上传的文件
     * @param fileId      文件ID
     * @param versionName 版本名称
     * @param versionDesc 版本描述
     * @return 结果
     */
    @Override
    public AjaxResult uploadFileVersion(MultipartFile file, String fileId, String versionName, String versionDesc) {
        try {
            // 查询文件信息
            FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
            if (fileManage == null) {
                return AjaxResult.error("文件不存在");
            }

            // 统计当前文件已存在的版本数量（包括已作废的）
            String maxVersionNumber = fileVersionService.getMaxVersionNumberByFileId(fileId);
            int versionCount = 0;
            if (maxVersionNumber != null && !maxVersionNumber.isEmpty()) {
                try {
                    versionCount = Integer.parseInt(maxVersionNumber);
                } catch (NumberFormatException e) {
                    versionCount = fileVersionService.countVersionsByFileId(fileId);
                }
            } else {
                versionCount = fileVersionService.countVersionsByFileId(fileId);
            }

            // 生成版本序号（4位数字，前面补0）
            int newVersionSeq = versionCount + 1;
            String versionSeq = String.format("%04d", newVersionSeq);
            // 核心修改：重命名文件，拼接版本序号
            // 获取原文件的基本名称（不含后缀）和扩展名
            String originalFileName = file.getOriginalFilename();
            String baseName = FilenameUtils.getBaseName(originalFileName); // 比如"密码_20260106134906A003"
            String extension = FilenameUtils.getExtension(originalFileName); // 比如"txt"
            // 拼接版本序号生成新文件名（格式：原文件名_版本序号.后缀）
            // 示例：密码_20260106134906A003_0001.txt
            // 生成当前时间戳（核心：补充你缺失的时间戳）
            String timestamp = TIMESTAMP_FORMAT.format(new Date()); // 输出示例：20260106134906
            String newFileName = baseName + "_" + timestamp + "_" + versionSeq + "." + extension;
            // 上传并返回新文件名称

            // 上传文件路径：按照 年/月/周 层级存储
            // 上传文件路径：按照 年/月/周 层级存储
            // 2. 获取原有文件路径
            String oldFilePath = fileManage.getFilePath();
            // 3. 核心逻辑：替换最后一个/之后的文件名
            String newFilePath;
            if (StringUtils.hasText(oldFilePath)) {
                // 找到最后一个/的位置
                int lastSlashIndex = oldFilePath.lastIndexOf("/");
                if (lastSlashIndex != -1) {
                    // 截取最后一个/之前的部分 + 新文件名
                    newFilePath = oldFilePath.substring(0, lastSlashIndex + 1);
                } else {
                    // 如果路径中没有/（纯文件名），直接使用新文件名
                    newFilePath = RuoYiConfig.getUploadPath() + DateUtils.datePathByWeek();
                }
            }
            else {
                // 如果原路径为空，使用新文件名作为完整路径
                newFilePath = RuoYiConfig.getUploadPath() + DateUtils.datePathByWeek();
                ;
            }
            FileUploadUtils.upload(newFilePath, file, newFileName);

            // 所有旧版本设置为非当前版本
            fileVersionMapper.updateFileVersionToNonCurrent(fileId);

            // 保存新版本信息
            FileVersion version = new FileVersion();
            // 使用雪花算法生成唯一版本ID
            version.setVersionId(String.valueOf(IdUtil.getSnowflake().nextId()));
            version.setFileId(fileId);

            version.setFileName(newFileName);
            version.setIsCurrent("1");
            version.setVersionName("版本"+newVersionSeq+"("+versionName+")");
            version.setVersionNumber(String.valueOf(newVersionSeq));
            version.setVersionDesc(versionDesc);

            version.setFileSize(file.getSize());
            version.setFilePath(newFilePath + newFileName);
            fileVersionService.insertFileVersion(version);

            // 更新文件的最新信息
            fileManage.setFileSize(file.getSize());
            fileManage.setFilePath(version.getFilePath());
            fileManage.setUpdateTime(DateUtils.getNowDate());
            fileManageMapper.updateFileManage(fileManage);

            AjaxResult result = buildResult(fileManage,"成功创建新版本文件");
            result.put("versionNumber", version.getVersionNumber());
            return result;
        } catch (Exception e) {
            return AjaxResult.error(e.getMessage());
        }
    }

    /**
     * 作废文件
     *
     * @param fileIds 需要作废的文件ID
     * @return 结果
     */
    @Override
    public int invalidFileByIds(String[] fileIds) {
        return fileManageMapper.invalidFileByIds(fileIds);
    }

    /**
     * 恢复文件（取消作废）
     *
     * @param fileIds 需要恢复的文件ID
     * @return 结果
     */
    @Override
    public int restoreFileByIds(String[] fileIds) {
        return fileManageMapper.restoreFileByIds(fileIds);
    }
}
