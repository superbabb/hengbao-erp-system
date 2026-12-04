package com.ruoyi.file.service.impl;

import java.io.File;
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
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.domain.FileDict;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.mapper.FileDictMapper;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.mapper.FileVersionMapper;
import com.ruoyi.file.service.IFileManageService;
import com.ruoyi.file.service.IFileOperLogService;
import com.ruoyi.file.service.IFileVersionService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FilenameUtils;
import com.ruoyi.file.domain.vo.FileInfo;
import com.ruoyi.file.util.VersionParser;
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
    private FileDictMapper fileDictMapper;

    @Autowired
    private FileVersionMapper fileVersionMapper;

    @Autowired
    private IFileVersionService fileVersionService;

    @Autowired
    private IFileOperLogService fileOperLogService;

    /** 首页身份卡计数使用的任务体系查询 */
    @Autowired
    private com.ruoyi.file.mapper.SysDevTaskMapper sysDevTaskMapper;

    @Autowired
    private com.ruoyi.file.mapper.FileAssignMapper fileAssignMapper;

    @Autowired
    private com.ruoyi.file.mapper.FileDevProcessMapper fileDevProcessMapper;

    /** 站内通知：新需求提交后提醒审核人员 */
    @Autowired
    private com.ruoyi.file.service.ISysUserNoticeService sysUserNoticeService;

    // 定义时间戳格式（yyyyMMddHHmmss：年-月-日-时-分-秒，比如20260106134906）
    private static final SimpleDateFormat TIMESTAMP_FORMAT = new SimpleDateFormat("yyyyMMddHHmmss");

    // 批量回填标签时单次 IN 查询的最大 fileId 数量（SQL Server 单语句参数上限 2100，留足余量）
    private static final int TAG_QUERY_BATCH = 1000;

    // 定义日期格式（yyyyMMdd），用于搜索日期范围内的内存比较
    private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyyMMdd");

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
        folder.setFileName(finalFolderName);
        folder.setIsFolder("1");
        // 文件夹不参与需求流转，状态置空（区别于文件的「待审核」）
        folder.setAuditStatus(null);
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
        saveFileTags(folder.getFileId(), fileManage.getTags());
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
                
                // 5. 删除文件标签关联
                fileDictMapper.deleteFileDictByFileId(fileId);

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
     * 删除文件夹及其所有内容（子文件夹、文件、版本和物理文件）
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

        // 文件夹不存在时直接返回 0
        FileManage folder = fileManageMapper.selectFileManageById(folderId);
        if (folder == null) {
            return 0;
        }

        // 1. 获取该文件夹下的所有子项（文件和子文件夹）
        FileManage query = new FileManage();
        query.setParentId(folderId);
        List<FileManage> children = fileManageMapper.selectFileManageList(query);

        // 无子项：删除物理目录及其记录
        if (children == null || children.isEmpty()) {
            // 物理目录非空时返回 -1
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
            fileDictMapper.deleteFileDictByFileId(folderId);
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

        // 3. 删除当前文件夹记录及标签关联
        fileDictMapper.deleteFileDictByFileId(folderId);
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

        // 删除文件标签关联
        fileDictMapper.deleteFileDictByFileId(fileId);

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
        // 按 ID 查询不做创建者过滤，操作权限由各接口的 @PreAuthorize 控制
        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        fillEffectiveTags(fileManage == null ? null : Collections.singletonList(fileManage));
        return fileManage;
    }

    /**
     * 批量回填文件当前版本的有效标签：版本级标签为空时取文件级标签。
     * <p>
     * 按 {@link #TAG_QUERY_BATCH} 分批做 IN 查询，再在内存中按 fileId 分组。
     */
    private void fillEffectiveTags(List<FileManage> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        // 去重并保持顺序
        Set<String> idSet = new LinkedHashSet<>();
        for (FileManage f : list) {
            if (f != null && StringUtils.isNotEmpty(f.getFileId())) {
                idSet.add(f.getFileId());
            }
        }
        if (idSet.isEmpty()) {
            return;
        }
        List<String> fileIds = new ArrayList<>(idSet);

        Map<String, List<String>> tagMap = new HashMap<>();
        for (int i = 0; i < fileIds.size(); i += TAG_QUERY_BATCH) {
            List<String> part = fileIds.subList(i, Math.min(i + TAG_QUERY_BATCH, fileIds.size()));
            List<FileDict> rows = fileDictMapper.selectEffectiveTagsByFileIds(part);
            if (rows == null) {
                continue;
            }
            for (FileDict row : rows) {
                if (row != null && row.getFileId() != null) {
                    tagMap.computeIfAbsent(row.getFileId(), k -> new ArrayList<>()).add(row.getDictValue());
                }
            }
        }

        for (FileManage f : list) {
            if (f == null) {
                continue;
            }
            List<String> tags = tagMap.get(f.getFileId());
            f.setTags(tags == null ? new ArrayList<>() : tags);
        }
    }

    /**
     * 查询文件管理列表
     *
     * @param fileManage 文件管理
     * @return 文件管理集合
     */
    @Override
    public List<FileManage> selectFileManageList(FileManage fileManage, Integer pageNum, Integer pageSize) {
        // 解析父目录ID（parentPath → parentId）
        if (!resolveParentId(fileManage)) {
            return Collections.emptyList();
        }
        // 搜索态：递归命中子孙，但按“逐层浏览”返回当前目录直属的命中项 + 含命中文件夹（剪枝后数量才确定，忽略分页）
        if (isSearchMode(fileManage)) {
            return searchFileList(fileManage);
        }
        // 浏览态：仅当前目录直属子项，正常分页
        PageHelper.startPage(pageNum, pageSize);
        List<FileManage> list = fileManageMapper.selectFileManageList(fileManage);
        fillEffectiveTags(list);
        return list;
    }

    @Override
    public List<FileManage> listAllFolders() {
        return fileManageMapper.selectAllFolders();
    }

    @Override
    public List<FileManage> listMergeTargets(String parentId) {
        if (StringUtils.isEmpty(parentId)) {
            return Collections.emptyList();
        }
        return fileManageMapper.selectArchivedFilesByParentId(parentId);
    }

    @Override
    public Map<String, Object> matchExistingByName(String fileId) {
        Map<String, Object> result = new HashMap<>();
        result.put("matched", false);

        if (StringUtils.isEmpty(fileId)) {
            return result;
        }
        FileManage self = fileManageMapper.selectFileManageById(fileId);
        if (self == null) {
            return result;
        }

        // 取当前版本的原始展示名作为匹配依据
        String displayName = self.getCurrentVersionOriginalName();
        if (StringUtils.isEmpty(displayName)) {
            displayName = self.getFileName();
        }
        String prefix = IFileManageService.extractNamePrefix(displayName);
        result.put("prefix", prefix);
        if (StringUtils.isEmpty(prefix)) {
            return result;
        }

        List<FileManage> hits = fileManageMapper.selectByOriginalNamePrefix(prefix, fileId);
        if (hits == null || hits.isEmpty()) {
            return result;
        }

        // 取最近更新的一条
        List<FileManage> usable = new ArrayList<>();
        for (FileManage h : hits) {
            String p = h.getCurrentPath();
            if (StringUtils.isEmpty(p) || "/".equals(p.trim())) {
                continue;
            }
            usable.add(h);
        }
        if (usable.isEmpty()) {
            return result;
        }

        FileManage hit = usable.get(0);
        result.put("matched", true);
        result.put("fileId", hit.getFileId());
        result.put("fileName", hit.getCurrentVersionOriginalName());
        result.put("targetPath", hit.getCurrentPath());
        // 目录ID：前端按 ID 查询「并入需求」候选
        result.put("targetDirId", hit.getParentId());
        result.put("projectName", hit.getProjectName());
        result.put("reqCode", hit.getReqCode());
        result.put("tags", selectFileTags(hit.getFileId()));
        /* 本次归档的版本号：优先取当前版本的 version_name（去掉版本字母前缀），
           无版本名时退回系统版本序号；计算失败则留空 */
        try
        {
            String shown = null;
            FileVersion cur = fileVersionService.selectCurrentVersionByFileId(hit.getFileId());
            if (cur != null && StringUtils.isNotEmpty(cur.getVersionName()))
            {
                String vn = cur.getVersionName().trim();
                /*
                 * 只取出纯数字标签：V1.3 → 1.3、S1.5 → 1.5、V1.4_20261021 → 1.4。
                 * 「版本2」这类不是版本号格式，解析不到标签，原样保留由前端按序号展示。
                 */
                String label = VersionParser.parse(vn).getLabel();
                shown = label != null ? label : vn;
            }
            if (StringUtils.isEmpty(shown))
            {
                // 退回系统版本号
                shown = fileVersionMapper.getMaxVersionNumberByFileId(hit.getFileId());
            }
            if (StringUtils.isNotEmpty(shown))
            {
                result.put("currentVersionNumber", shown.trim());
                try
                {
                    // 只有纯数字才预告下一版；文件名里的「V1.241」这种算不了，就不显示
                    result.put("nextVersionNumber", String.valueOf(Integer.parseInt(shown.trim()) + 1));
                }
                catch (NumberFormatException nfe)
                {
                    // 不是纯数字：只给当前值、不给下一版
                }
            }
            /*
             * 展示名：直接取当前版本原始文件名的解析结果（如 V1.3 / S1.5）。
             * 前端不再自己拼字母 —— 拼 V 会把 S1.5 显示成 VS1.5。
             */
            String originName = hit.getCurrentVersionOriginalName();
            result.put("currentVersionDisplay", VersionParser.parse(originName).getDisplay());
        }
        catch (Exception e)
        {
            // 版本提示失败时静默跳过
        }

        /* 能否并入：与命中文件版本号不同才可并入，同版本会被目标需求下的同名检查拒掉 */
        String selfVersion = IFileManageService.extractVersionLabel(displayName);
        String hitVersion = IFileManageService.extractVersionLabel(hit.getCurrentVersionOriginalName());
        result.put("canMerge", StringUtils.isNotEmpty(selfVersion) && StringUtils.isNotEmpty(hitVersion)
                && !selfVersion.equals(hitVersion));
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String resolveOrCreateDirectoryPath(String path) {
        if (StringUtils.isEmpty(path)) {
            return null;
        }
        String normalized = path.trim();
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        if (!normalized.endsWith("/")) {
            normalized = normalized + "/";
        }
        // 归档不允许落在根目录
        if ("/".equals(normalized)) {
            return null;
        }

        // 目录已存在时直接返回其 ID
        String existing = resolveDirectoryPath(normalized, SecurityUtils.getUsername());
        if (existing != null) {
            return existing;
        }

        /* 逐级解析路径：已存在的层级复用目录 ID，缺失的层级新建 */
        String[] parts = normalized.substring(1, normalized.length() - 1).split("/");
        String parentId = "root";
        String currentPath = "/";
        for (String dirName : parts) {
            if (StringUtils.isEmpty(dirName)) {
                continue;
            }
            String childPath = currentPath + dirName + "/";
            String found = resolveDirectoryPath(childPath, SecurityUtils.getUsername());
            if (found != null) {
                parentId = found;
            } else {
                FileManage parent = fileManageMapper.selectFileManageById(parentId);
                FileManage dir = new FileManage();
                dir.setFileId(String.valueOf(IdUtil.getSnowflake().nextId()));
                dir.setParentId(parentId);
                dir.setFileName(dirName);
                dir.setIsFolder("1");
                // 文件夹不参与需求流转
                dir.setAuditStatus(null);
                dir.setFileType("");
                dir.setFileSize(0L);
                dir.setCurrentPath(childPath);
                dir.setFilePath(childPath);
                // 项目名随父目录级联
                if (parent != null) {
                    dir.setProjectName(parent.getProjectName());
                }
                dir.setCreateBy(SecurityUtils.getUsername());
                dir.setCreateTime(DateUtils.getNowDate());
                fileManageMapper.insertFileManage(dir);
                parentId = dir.getFileId();
            }
            currentPath = childPath;
        }
        return parentId;
    }

    @Override
    public List<FileManage> selectFileManageList(FileManage fileManage) {
        // 不带分页：解析父目录ID后直接查询
        long t0 = System.currentTimeMillis();
        if (!resolveParentId(fileManage)) {
            log.info("[FileList] 父目录解析失败，返回空 parentPath={} 耗时={}ms",
                    fileManage.getParams() == null ? null : fileManage.getParams().get("parentPath"),
                    System.currentTimeMillis() - t0);
            return Collections.emptyList();
        }
        long t1 = System.currentTimeMillis();
        PageHelper.clearPage();
        // 搜索态：递归命中子孙，但按“逐层浏览”返回当前目录直属的命中项 + 含命中文件夹
        if (isSearchMode(fileManage)) {
            List<FileManage> hit = searchFileList(fileManage);
            log.info("[FileList] 搜索态 rows={} 解析={}ms 递归={}ms",
                    hit.size(), t1 - t0, System.currentTimeMillis() - t1);
            return hit;
        }
        // 浏览态：仅当前目录直属子项
        long t2 = System.currentTimeMillis();
        List<FileManage> list = fileManageMapper.selectFileManageList(fileManage);
        long t3 = System.currentTimeMillis();
        fillEffectiveTags(list);
        long t4 = System.currentTimeMillis();
        log.info("[FileList] 浏览态 parentId={} rows={} 解析={}ms SQL={}ms 标签={}ms",
                fileManage.getParentId(), list.size(), t1 - t0, t3 - t2, t4 - t3);
        return list;
    }

    @Override
    public List<FileManage> selectAuditCenterList(FileManage fileManage)
    {
        Map<String, Object> params = fileManage.getParams();
        if (params == null)
        {
            params = new HashMap<>();
            fileManage.setParams(params);
        }
        // 审核中心的数据范围围绕「当前登录的审核人员」展开
        params.put("currentUser", SecurityUtils.getUsername());
        List<FileManage> list = fileManageMapper.selectAuditCenterList(fileManage);
        fillEffectiveTags(list);
        return list;
    }

    /**
     * 我的提交：查询本人上传的需求，不做状态可见性权限过滤。
     */
    @Override
    public List<FileManage> selectMySubmitList(FileManage fileManage) {
        Map<String, Object> params = fileManage.getParams();
        if (params == null) {
            params = new HashMap<>();
            fileManage.setParams(params);
        }
        // 状态筛选：为空时不过滤；auditing 表示审核中，archived 表示 30/40/50，
        // 其余值按单个状态码处理
        String selected = fileManage.getAuditStatus();
        params.remove("statusList");
        params.remove("auditingScope");
        if ("auditing".equals(selected)) {
            params.put("auditingScope", "1");
        } else if ("archived".equals(selected)) {
            params.put("statusList", Arrays.asList(
                    ReqStatusEnum.PASSED.getCode(),
                    ReqStatusEnum.ARCHIVED.getCode(),
                    ReqStatusEnum.DEVELOPING.getCode()));
        } else if (StringUtils.isNotEmpty(selected)) {
            params.put("statusList", Collections.singletonList(selected));
        }
        // 数据范围：非管理员只查本人上传的数据
        if (!SecurityUtils.isAdmin()) {
            params.put("onlyMine", SecurityUtils.getUsername());
        } else {
            params.remove("onlyMine");
        }
        List<FileManage> list = fileManageMapper.selectMySubmitList(fileManage);
        fillEffectiveTags(list);
        return list;
    }

    /** 首页角色：决定首页展示哪一组快捷入口 */
    private static final String HOME_ROLE_SUBMITTER = "submitter";
    private static final String HOME_ROLE_AUDITOR = "auditor";
    private static final String HOME_ROLE_DEVELOPER = "developer";
    private static final String HOME_ROLE_NONE = "none";

    /** 开发类角色（首页归入开发视角） */
    private static final List<String> HOME_DEV_ROLES =
            Arrays.asList("develop", "system", "industrial", "data");

    /** 提交方角色：商务与技术 */
    private static final List<String> HOME_SUBMIT_ROLES =
            Arrays.asList("bussiness", "tech");

    @Override
    public Map<String, Object> homeSummary() {
        Map<String, Object> result = new LinkedHashMap<>();
        String role = resolveHomeRole();
        result.put("role", role);
        if (HOME_ROLE_SUBMITTER.equals(role)) {
            // 提交方只统计本人数据，SQL 层按 create_by 过滤
            FileManage query = new FileManage();
            Map<String, Object> params = new HashMap<>();
            params.put("onlyMine", SecurityUtils.getUsername());
            query.setParams(params);
            result.put("submitter", fileManageMapper.countSubmitterSummary(query));
        } else if (HOME_ROLE_AUDITOR.equals(role)) {
            result.put("auditor", fileManageMapper.countAuditorSummary());
        }
        result.put("identities", resolveIdentities());
        result.put("counts", buildIdentityCounts());
        return result;
    }

    /**
     * 当前用户在工作流中的身份列表（与 {@link #resolveHomeRole()} 的单值视角不同，
     * 此处返回数组，只看角色不看数据量）。
     */
    private List<String> resolveIdentities()
    {
        List<String> ids = new ArrayList<>();
        String[][] dict = {
                { "system", "devSystem" },
                { "industrial", "devIndustrial" },
                { "data", "data" },
                { "system_leader", "dispatchSystem" },
                { "industrial_leader", "dispatchIndustrial" }
        };
        for (String[] pair : dict)
        {
            if (SecurityUtils.hasRole(pair[0]))
            {
                ids.add(pair[1]);
            }
        }
        return ids;
    }

    /**
     * 各身份的待办计数。
     */
    private Map<String, Object> buildIdentityCounts()
    {
        Map<String, Object> all = new LinkedHashMap<>();
        for (String id : resolveIdentities())
        {
            Map<String, Object> one = new LinkedHashMap<>();
            if ("devSystem".equals(id) || "devIndustrial".equals(id))
            {
                Long uid = SecurityUtils.getUserId();
                // 工序状态：0 未开始、1 待验收
                one.put("todo", listSize(sysDevTaskMapper.selectMyTasksByProcess(uid, "0", null)));
                one.put("toVerify", listSize(sysDevTaskMapper.selectMyTasksByProcess(uid, "1", null)));
            }
            else if ("dispatchSystem".equals(id) || "dispatchIndustrial".equals(id))
            {
                String group = "dispatchSystem".equals(id) ? "system" : "industrial";
                one.put("toAssign", listSize(sysDevTaskMapper.selectPendingDispatchFiles(group)));
                // 待验收任务按组过滤
                one.put("toClose", listSize(sysDevTaskMapper.selectPendingUpperVerifyTasks(
                        Collections.singletonList(group))));
                /* 待我验收数量：与「我的任务 → 待我验收」页签同源（每任务计 1 行） */
                one.put("toVerify", sysDevTaskMapper.countUpperVerifyRows(group));
            }
            else if ("data".equals(id))
            {
                /*
                 *   toReceive —— 未完成工序数（含已提交待验收的）
                 *   received  —— 已完成工序数
                 */
                String dataLine = com.ruoyi.file.domain.enums.DevLineEnum.DATA.getCode();
                one.put("toReceive", fileDevProcessMapper.countUnfinishedByLineType(dataLine));
                one.put("received", fileDevProcessMapper.countFinishedByLineType(dataLine));
            }
            all.put(id, one);
        }
        return all;
    }

    /** 列表长度（null 安全） */
    private int listSize(List<?> list)
    {
        return list == null ? 0 : list.size();
    }

    /**
     * 解析首页展示视角：多角色时按 开发 > 审核 > 提交 取其一；
     * 管理员归入审核视角，其余角色返回 none。
     */
    private String resolveHomeRole() {
        if (SecurityUtils.isAdmin()) {
            return HOME_ROLE_AUDITOR;
        }
        for (String r : HOME_DEV_ROLES) {
            if (SecurityUtils.hasRole(r)) {
                return HOME_ROLE_DEVELOPER;
            }
        }
        if (SecurityUtils.hasRole("audit")) {
            return HOME_ROLE_AUDITOR;
        }
        for (String r : HOME_SUBMIT_ROLES) {
            if (SecurityUtils.hasRole(r)) {
                return HOME_ROLE_SUBMITTER;
            }
        }
        return HOME_ROLE_NONE;
    }

    /**
     * 是否存在搜索条件（有筛选即进入“搜索态”，命中需覆盖当前目录及其所有子孙）
     */
    private boolean isSearchMode(FileManage fileManage) {
        return StringUtils.isNotEmpty(fileManage.getProjectName())
                || StringUtils.isNotEmpty(fileManage.getFileName())
                || StringUtils.isNotEmpty(fileManage.getCreateBy())
                || StringUtils.isNotEmpty(fileManage.getProjectId())
                || StringUtils.isNotEmpty(fileManage.getIsFolder())
                || (fileManage.getTags() != null && !fileManage.getTags().isEmpty())
                || hasDateRange(fileManage);
    }

    /**
     * 搜索态查询：先查当前目录所有子孙全集，内存判定命中并向上标记祖先，
     * 返回当前目录直属的命中项 + 含命中文件夹。
     *
     * @param query 已解析 parentId 的查询条件
     * @return 当前目录直属的可见项
     */
    private List<FileManage> searchFileList(FileManage query) {
        List<FileManage> all = fileManageMapper.selectFileManageDescendants(query);
        if (all == null || all.isEmpty()) {
            return Collections.emptyList();
        }
        // 只有标签筛选需要命中判定前就有 tags；其余条件由 matches() 自行判断
        boolean needTagsForMatch = query.getTags() != null && !query.getTags().isEmpty();
        if (needTagsForMatch) {
            fillEffectiveTags(all);
        }
        String currentDirId = query.getParentId();

        boolean nameSatisfiedByAncestor = isNameSatisfiedByPath(query);

        Map<String, FileManage> index = new HashMap<>();
        for (FileManage n : all) {
            index.put(n.getFileId(), n);
        }

        Set<String> matched = new HashSet<>();
        Set<String> containsMatch = new HashSet<>();
        for (FileManage n : all) {
            if (matches(n, query, false)) {
                matched.add(n.getFileId());
                String p = n.getParentId();
                while (p != null && !p.isEmpty() && !p.equals(currentDirId) && index.containsKey(p)) {
                    containsMatch.add(p);
                    p = index.get(p).getParentId();
                }
            }
        }

        List<FileManage> result = new ArrayList<>();
        for (FileManage n : all) {
            if (!isChildOf(currentDirId, n.getParentId())) {
                continue;
            }
            boolean visible = nameSatisfiedByAncestor
                    ? matches(n, query, true)
                    : matched.contains(n.getFileId()) || containsMatch.contains(n.getFileId());
            if (visible) {
                n.setIsMatch(matched.contains(n.getFileId()));
                n.setHasMatch(containsMatch.contains(n.getFileId()));
                result.add(n);
            }
        }

        // 排序：文件夹在前、文件在后、创建时间倒序
        result.sort((a, b) -> {
            int fa = "1".equals(a.getIsFolder()) ? 0 : 1;
            int fb = "1".equals(b.getIsFolder()) ? 0 : 1;
            if (fa != fb) {
                return fa - fb;
            }
            Date ta = a.getCreateTime();
            Date tb = b.getCreateTime();
            if (ta == null && tb == null) return 0;
            if (ta == null) return 1;
            if (tb == null) return -1;
            return tb.compareTo(ta);
        });
        // 非标签筛选：命中结果已确定，只给将要返回的行回填标签
        if (!needTagsForMatch) {
            fillEffectiveTags(result);
        }
        return result;
    }

    /**
     * 判断节点是否命中筛选条件（与 SQL 筛选条件保持一致）
     */
    private boolean matches(FileManage node, FileManage query, boolean nameSatisfiedByPath) {
        if (StringUtils.isNotEmpty(query.getProjectName())
                && (node.getProjectName() == null || !node.getProjectName().contains(query.getProjectName()))) {
            return false;
        }
        if (!nameSatisfiedByPath && StringUtils.isNotEmpty(query.getFileName())) {
            // 文件名命中：匹配逻辑名（首次上传名）或当前版本原始名（列表显示名）
            String q = query.getFileName();
            boolean nameHit = (node.getFileName() != null && node.getFileName().contains(q))
                    || (node.getCurrentVersionOriginalName() != null && node.getCurrentVersionOriginalName().contains(q));
            if (!nameHit) {
                return false;
            }
        }
        if (StringUtils.isNotEmpty(query.getProjectId())
                && !query.getProjectId().equals(node.getProjectId())) {
            return false;
        }
        if (StringUtils.isNotEmpty(query.getCreateBy())
                && !query.getCreateBy().equals(node.getCreateBy())) {
            return false;
        }
        if (StringUtils.isNotEmpty(query.getIsFolder())
                && !query.getIsFolder().equals(node.getIsFolder())) {
            return false;
        }
        // 「已归档及以上」过滤：浏览态由 SQL 的 params.minAuditStatus 处理，
        // 搜索态走此处的内存判定，两者需保持一致
        Object minAuditStatus = query.getParams() == null ? null : query.getParams().get("minAuditStatus");
        if (minAuditStatus != null && StringUtils.isNotEmpty(String.valueOf(minAuditStatus))
                && !"1".equals(node.getIsFolder())
                && !ReqStatusEnum.isArchivedOrAbove(node.getAuditStatus())) {
            return false;
        }
        // 已作废隐藏：与 selectFileManageList 的 hideInvalid 条件同一口径，搜索态在此处判定
        Object hideInvalid = query.getParams() == null ? null : query.getParams().get("hideInvalid");
        if (hideInvalid != null && "1".equals(String.valueOf(hideInvalid))
                && "1".equals(node.getDeleteFlag())) {
            return false;
        }
        // 标签：节点标签与筛选标签有交集
        if (query.getTags() != null && !query.getTags().isEmpty()) {
            List<String> nodeTags = node.getTags();
            boolean any = false;
            if (nodeTags != null) {
                for (String t : query.getTags()) {
                    if (nodeTags.contains(t)) {
                        any = true;
                        break;
                    }
                }
            }
            if (!any) {
                return false;
            }
        }
        // 日期范围
        return !hasDateRange(query) || inDateRange(node, query);
    }

    /**
     * 判断节点创建时间是否落在筛选日期范围内（按 yyyyMMdd 比较）
     */
    private boolean inDateRange(FileManage node, FileManage query) {
        if (node.getCreateTime() == null) {
            return false;
        }
        Map<String, Object> params = query.getParams();
        String begin = params == null ? null : toStringSafe(params.get("beginTime"));
        String end = params == null ? null : toStringSafe(params.get("endTime"));
        String nodeDate = DATE_FORMAT.format(node.getCreateTime());
        if (StringUtils.isNotEmpty(begin) && nodeDate.compareTo(begin.replace("-", "")) < 0) {
            return false;
        }
        return !StringUtils.isNotEmpty(end) || nodeDate.compareTo(end.replace("-", "")) <= 0;
    }

    private String toStringSafe(Object o) {
        return o == null ? null : o.toString();
    }

    /**
     * 判断 parentId 是否为指定目录（dirId）的直接子项（根目录兼容 parentId 为 root/NULL/空串）
     */
    private boolean isChildOf(String dirId, String parentId) {
        if (dirId == null || dirId.isEmpty() || "root".equals(dirId)) {
            return parentId == null || parentId.isEmpty() || "root".equals(parentId);
        }
        return dirId.equals(parentId);
    }

    private boolean isNameSatisfiedByPath(FileManage query) {
        String fileName = query.getFileName();
        if (StringUtils.isEmpty(fileName) || query.getParams() == null) {
            return false;
        }
        Object rawPath = query.getParams().get("parentPath");
        String parentPath = rawPath == null ? null : String.valueOf(rawPath);
        if (StringUtils.isEmpty(parentPath) || "/".equals(parentPath)) {
            return false;
        }
        String keyword = fileName.trim().toLowerCase();
        if (keyword.isEmpty()) {
            return false;
        }
        for (String seg : parentPath.split("/")) {
            if (seg != null && !seg.trim().isEmpty() && seg.toLowerCase().contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasDateRange(FileManage fileManage) {
        if (fileManage.getParams() == null) {
            return false;
        }
        Object begin = fileManage.getParams().get("beginTime");
        Object end = fileManage.getParams().get("endTime");
        return (begin != null && StringUtils.isNotEmpty(begin.toString()))
                || (end != null && StringUtils.isNotEmpty(end.toString()));
    }

    /**
     * 解析父目录ID（优先使用 params.parentPath，解析成 parentId；根目录用 root 标识）
     *
     * @param fileManage 文件管理
     * @return true 表示目录存在（或无需解析）；false 表示目录不存在
     */
    private boolean resolveParentId(FileManage fileManage) {
        String parentPath = null;
        if (fileManage.getParams() != null && fileManage.getParams().containsKey("parentPath")) {
            parentPath = (String) fileManage.getParams().get("parentPath");
        }
        if (StringUtils.isEmpty(parentPath)) {
            if (StringUtils.isEmpty(fileManage.getParentId())) {
                fileManage.setParentId("root");
            }
            return true;
        }
        if ("/".equals(parentPath)) {
            fileManage.setParentId("root");
            return true;
        }
        String dirId = resolveDirectoryPath(parentPath + "/", fileManage.getCreateBy());
        if (dirId != null) {
            fileManage.setParentId(dirId);
            return true;
        }
        return false;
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
            }else {
                // 5. 不存在相同文件，创建新文件
                return createNewFile(file, fileInfo, fileManage, null, startDirId);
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

            // 4. 检查是否存在相同文件
            FileManage existingFile = findExistingFile(fileInfo, fileManage);

            // 5. 已存在同名文件时按重复上传处理
            if (existingFile != null) {
                return handleExistingFile(fileManage);
            }

            // 6. 不存在相同文件，创建新文件
            return createNewFile(file, fileInfo, fileManage, null, parentId);
        }
        catch (Exception e) {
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
     * @return 命中的重复记录；无重复时返回 null
     */
    private FileManage findVersionDuplicate(String prefix, String versionLabel, String excludeFileId)
    {
        if (StringUtils.isEmpty(prefix) || StringUtils.isEmpty(versionLabel))
        {
            // 无版本号时不判重
            return null;
        }
        List<FileManage> series = fileManageMapper.selectSeriesByOriginalNamePrefix(prefix, null);
        if (series == null || series.isEmpty())
        {
            return null;
        }
        for (FileManage f : series)
        {
            /* 重新提交时文件名未变，需排除自身记录 */
            if (!StringUtils.isEmpty(excludeFileId) && excludeFileId.equals(f.getFileId()))
            {
                continue;
            }
            String other = IFileManageService.extractVersionLabel(f.getCurrentVersionOriginalName());
            if (!versionLabel.equals(other))
            {
                continue;
            }
            if (ReqStatusEnum.REJECTED.getCode().equals(f.getAuditStatus()))
            {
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
    @Override
    public AjaxResult checkSeriesDuplicate(String displayName, String excludeFileId)
    {
        String prefix = IFileManageService.extractNamePrefix(displayName);
        String versionLabel = IFileManageService.extractVersionLabel(displayName);
        FileManage dup = findVersionDuplicate(prefix, versionLabel, excludeFileId);
        if (dup == null)
        {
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
    private String displayStatus(String code)
    {
        return ReqStatusEnum.isArchivedOrAbove(code)
                ? ReqStatusEnum.ARCHIVED.getCode()
                : code;
    }

    /**
     * 流程发起页预检：返回同系列文件清单及该版本是否已存在
     * （判重与提交时使用 {@link #findVersionDuplicate} 同一方法）；
     * 上传人取自登录态，不接受前端传参。
     */
    @Override
    public AjaxResult checkReqSeries(String fileName)
    {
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
        if (all != null && !StringUtils.isEmpty(loginName))
        {
            all.sort((a, b) -> {
                boolean aMine = loginName.equals(a.getCreateBy());
                boolean bMine = loginName.equals(b.getCreateBy());
                if (aMine == bMine)
                {
                    return 0;
                }
                return aMine ? -1 : 1;
            });
        }
        List<Map<String, Object>> series = new ArrayList<>();
        if (all != null)
        {
            for (FileManage f : all)
            {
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
        if (dup != null)
        {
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
     * 1.7创建新文件
     */
    /**
     * 创建文件记录 + 版本记录，并落盘。
     *
     * @param forcedAuditStatus 强制初始状态；为 null 时按 {@link #resolveInitialAuditStatus()} 决定
     * @param startDirId        本次批次的起始目录 ID（root 或已有目录）；一次请求内所有文件共用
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
        return buildResult(fileManage,"成功创建文件");
    }

    /**
     * 1.8保存文件管理信息
     */
    /**
     * 上传时的初始审核状态：管理员为已完成(60)，非管理员为待审核(10)。
     */
    private String resolveInitialAuditStatus() {
        return SecurityUtils.isAdmin()
                ? ReqStatusEnum.FINISHED.getCode()
                : ReqStatusEnum.PENDING.getCode();
    }

    /**
     * 目录路径统一为以 / 开头、以 / 结尾；根目录为 "/"。
     */
    private String normalizeDirPath(String path) {
        if (StringUtils.isEmpty(path)) {
            return "/";
        }
        String p = path.trim();
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        p = p.replaceAll("/+", "/");
        if (!p.endsWith("/")) {
            p = p + "/";
        }
        return p;
    }

    private void saveFileManageInfo(FileInfo fileInfo, FileManage fileManage, String forcedAuditStatus,
                                    String startDirId) {
        // 生成唯一ID
        String fileId = String.valueOf(IdUtil.getSnowflake().nextId());
        String processedRelativePath= fileInfo.getProcessedRelativePath();
        //在processedRelativePath最前面加一个“/”
        String currentPath = normalizeDirPath(processedRelativePath);

        String fileType= fileInfo.getExtension();
        long fileSize= fileInfo.getSize();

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
        insertFileManage(fileManage);
        saveFileTags(fileId, fileManage.getTags());
    }

    /**
     * 1.8.1确定父目录ID
     *
     * @param processedRelativePath 已处理的相对路径
     * @param startDirId            本次批次的起始目录 ID（root 或已有目录）；为空时按 root
     * @param fileManage            文件信息（只读：项目名、备注、本次已建目录集合等）
     * @param checkDuplicate        是否检查同名文件夹（文件夹/批量上传为 true，单文件上传为 false）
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
                dir = createDirectory(parentId, currentDirPath, dirName,  fileManage);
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
        saveFileTags(dir.getFileId(), fileManage.getTags());

        // 添加日志
        log.info("创建目录：{}，路径：{}，ID：{}", dirName, currentPath, dir.getFileId());

        return dir;
    }

    /**
     * 1.9保存文件版本信息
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
        String parsedName = parseVersionFromFileName(fileInfo.getFullFileName());
        version.setVersionName(StringUtils.isNotEmpty(parsedName) ? parsedName : "版本1");
        version.setVersionNumber("1");
        // versionDesc 留空

        version.setFileSize(fileManage.getFileSize());
        version.setFilePath(fileManage.getFilePath());

        fileVersionService.insertFileVersion(version);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult submitNewRequirement(MultipartFile file, String fileName, String remark)
    {
        if (file == null || file.isEmpty())
        {
            return AjaxResult.error("请选择要上传的文件");
        }
        if (StringUtils.isEmpty(fileName))
        {
            return AjaxResult.error("请填写文件名");
        }

        String safeName = cleanSubmittedFileName(fileName);
        if (StringUtils.isEmpty(safeName))
        {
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
        if (dot > 0 && dot < safeName.length() - 1)
        {
            baseName = safeName.substring(0, dot);
            submittedHasExt = true;
        }
        String displayName = (submittedHasExt || StringUtils.isEmpty(originalExt))
                ? safeName
                : safeName + "." + originalExt;

        /* 同系列版本查重：与其它上传入口一致，提交前做一次后端判重 */
        AjaxResult duplicated = checkSeriesDuplicate(displayName, null);
        if (duplicated != null)
        {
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

        try
        {
            // 固定置「待审核」(10)：提交需求入口固定走审核，不使用 resolveInitialAuditStatus()
            // 单文件提交无目录：起始目录固定为 root
            AjaxResult created = createNewFile(file, fileInfo, fileManage, ReqStatusEnum.PENDING.getCode(), "root");
            if (created != null && created.isSuccess())
            {
                notifyReqSubmitQuietly(displayName);
            }
            return created;
        }
        catch (Exception e)
        {
            log.error("提交需求失败：{}", fileName, e);
            return AjaxResult.error("上传失败：" + e.getMessage());
        }
    }

    /**
     * 新需求提交后提醒审核人员。通知属于附加能力，异常不能影响提交结果。
     *
     * @param fileName 需求展示名
     */
    private void notifyReqSubmitQuietly(String fileName)
    {
        try
        {
            String who;
            try
            {
                who = SecurityUtils.getLoginUser().getUser().getNickName();
            }
            catch (Exception ignored)
            {
                who = SecurityUtils.getUsername();
            }
            sysUserNoticeService.notifyReqSubmit(fileName, fileName, who);
        }
        catch (Exception e)
        {
            log.warn("[FileManage] 审核提醒写入失败 fileName={}", fileName, e);
        }
    }

    /**
     * 清理用户提交的文件名：剥掉路径部分，去掉文件系统非法字符。
     *
     * @param raw 用户输入
     * @return 清理后的文件名；不可用时返回 {@code null}
     */
    private String cleanSubmittedFileName(String raw)
    {
        if (StringUtils.isEmpty(raw))
        {
            return null;
        }
        String name = raw.trim();
        // 取最后一段路径（/ 与 \ 都可能是分隔符）
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0)
        {
            name = name.substring(slash + 1);
        }
        // 非法字符 + 控制字符
        name = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "").trim();
        // "." 与 ".." 是目录语义，不能当文件名
        if (name.isEmpty() || ".".equals(name) || "..".equals(name))
        {
            return null;
        }
        // file_name 是 nvarchar(800)，但展示名过长没意义，长度上限收在 200
        if (name.length() > 200)
        {
            name = name.substring(0, 200);
        }
        return name;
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
     * 从原始文件名解析版本名，如 {@code V1.3}、{@code S1.2}。
     * <p>
     * 保留原字母与大小写；解析不到返回 {@code null}。规则见 {@link VersionParser}。
     */
    private static String parseVersionFromFileName(String originalName)
    {
        return VersionParser.parse(originalName).getDisplay();
    }

    /**
     * 2.解析目录路径，获取最终目录ID
     *
     * @param path     目录路径，格式如：/dir1/dir2/dir3/
     * @param createBy 创建者
     * @return 目录ID，如果路径无效返回null
     */
    @Override
    public String resolveDirectoryPath(String path, String createBy) {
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
                return null;
            }else {
                return dirList.get(0).getFileId();
            }
        } catch (Exception e) {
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
     * @param tags        新版本标签（逗号分隔；前端上传页面默认继承上一个版本的标签，上传前可修改，可为空）
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult uploadFileVersion(MultipartFile file, String fileId, String versionName, String versionDesc, String tags) {
        try {
            // 与替换归档件串行化：两者都会算版本号并挪 is_current，不锁会撞号
            fileManageMapper.lockRowByFileId(fileId);
            // 查询文件信息
            FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
            if (fileManage == null) {
                return AjaxResult.error("文件不存在");
            }

            /*
             * 需求已归档及以上(40)：新版本置待审核(10)、不设为当前版本、不改主表；
             * 需求仍在 10/20：普通版本管理，新版本立即生效并同步主表。
             */
            boolean reqNewVersion = ReqStatusEnum.isArchivedOrAbove(fileManage.getAuditStatus());
            // 管理员上传不进入审核流程，直接置已完成(60)
            boolean adminUpload = SecurityUtils.isAdmin();
        /* 新版本是否立即生效：仅「已归档需求提交的新版本且走审核」为 false */
        boolean effectiveNow = !reqNewVersion || adminUpload;

            /* 同一需求只允许存在一个待审核版本 */
            if (reqNewVersion && fileVersionMapper.countPendingVersionByFileId(fileId) > 0) {
                return AjaxResult.error("该需求已有待审核的新版本，请等待审核结果后再提交");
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
            // 重命名文件：拼接版本序号
            // 获取原文件的基本名称（不含后缀）和扩展名
            String originalFileName = file.getOriginalFilename();
            String baseName = FilenameUtils.getBaseName(originalFileName); // 比如"密码_20260106134906A003"
            String extension = FilenameUtils.getExtension(originalFileName); // 比如"txt"
            // 拼接版本序号生成新文件名（格式：原文件名_版本序号.后缀）
            // 示例：密码_20260106134906A003_0001.txt
            String timestamp = TIMESTAMP_FORMAT.format(new Date()); // 输出示例：20260106134906
            String newFileName = baseName + "_" + timestamp + "_" + versionSeq + "." + extension;
            // 上传并返回新文件名称

            // 上传文件路径：按照 年/月/周 层级存储
            // 2. 获取原有文件路径
            String oldFilePath = fileManage.getFilePath();
            // 3. 替换最后一个 / 之后的文件名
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

            // 新版本标签：tags 非空时按逗号拆分去重，为 null 时继承文件级标签
            List<String> inheritedTags;
            if (tags != null) {
                inheritedTags = new ArrayList<>();
                for (String t : tags.split(",")) {
                    String tag = t.trim();
                    if (!tag.isEmpty() && !inheritedTags.contains(tag)) {
                        inheritedTags.add(tag);
                    }
                }
            }
            else {
                // 取当前版本的有效标签（需在置为非当前之前取）
                inheritedTags = selectFileTags(fileId);
            }

            // 将现有版本置为非当前版本
            // 立即生效的新版本才置为非当前
            if (effectiveNow) {
                fileVersionMapper.updateFileVersionToNonCurrent(fileId);
            }

            // 保存新版本信息
            FileVersion version = new FileVersion();
            // 使用雪花算法生成唯一版本ID
            version.setVersionId(String.valueOf(IdUtil.getSnowflake().nextId()));
            version.setFileId(fileId);

            version.setFileName(newFileName);
            version.setOriginalName(file.getOriginalFilename());
            version.setIsCurrent(effectiveNow ? "1" : "0");
            // 版本级审核状态：管理员为已完成(60)，已归档需求提交的新版本为待审核(10)，其余为已归档(40)
            version.setAuditStatus(adminUpload
                    ? ReqStatusEnum.FINISHED.getCode()
                    : (reqNewVersion
                        ? ReqStatusEnum.PENDING.getCode()
                        : ReqStatusEnum.ARCHIVED.getCode()));
            /* 版本名从原始文件名解析；version_name 非空，解析不到时用「版本N」 */
            String parsedName = parseVersionFromFileName(file.getOriginalFilename());
            version.setVersionName(StringUtils.isNotEmpty(parsedName) ? parsedName : ("版本" + newVersionSeq));
            version.setVersionNumber(String.valueOf(newVersionSeq));
            version.setVersionDesc(versionDesc);

            version.setFileSize(file.getSize());
            version.setFilePath(newFilePath + newFileName);
            fileVersionService.insertFileVersion(version);

            // 将标签写入新版本
            if (inheritedTags != null && !inheritedTags.isEmpty()) {
                saveVersionTags(version.getVersionId(), fileId, inheritedTags);
            }

            // 更新文件的最新信息
            if (reqNewVersion && !adminUpload) {
                // 不改文件名与物理路径，仅更新时间戳（主表仍指向已归档的当前版本）
                FileManage touch = new FileManage();
                touch.setFileId(fileId);
                touch.setUpdateTime(DateUtils.getNowDate());
                fileManageMapper.updateFileManage(touch);
            } else {
                // 立即生效的版本：主表同步指向新版本（大小、路径、文件名）
                fileManage.setFileSize(file.getSize());
                fileManage.setFilePath(version.getFilePath());
                if (adminUpload) {
                    fileManage.setFileName(version.getOriginalName());
                    fileManage.setAuditStatus(ReqStatusEnum.FINISHED.getCode());
                }
                fileManage.setUpdateTime(DateUtils.getNowDate());
                fileManageMapper.updateFileManage(fileManage);
            }

            AjaxResult result = buildResult(fileManage, (reqNewVersion && !adminUpload)
                    ? "新版本已提交，等待审核"
                    : "新版本已上传并生效");
            result.put("versionNumber", version.getVersionNumber());
            // 是否仍需审核：管理员上传为 false
            result.put("requireAudit", reqNewVersion && !adminUpload);
            return result;
        } catch (Exception e) {
            // 手动标记事务回滚：异常已在本方法内捕获，不回滚会留下不一致数据
            org.springframework.transaction.interceptor.TransactionAspectSupport
                    .currentTransactionStatus().setRollbackOnly();
            log.error("上传新版本失败：fileId={}", fileId, e);
            return AjaxResult.error(e.getMessage());
        }
    }

    /**
     * 替换已归档需求表的附件。
     * <p>
     * 新增一个版本行而不是就地改旧行：旧版本与旧物理文件全部保留，
     * 任务、派发、需求编号、目录都只认 file_id，因此天然继承。
     * 未关闭的派发记录改绑新版本，否则派发判重（需求 + 组 + 版本）会失效。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult replaceArchivedFile(MultipartFile file, String fileId) {
        if (file == null || file.isEmpty()) {
            return AjaxResult.error("请选择要替换的文件");
        }
        // 行锁串行化并发替换，与收口一致
        fileManageMapper.lockRowByFileId(fileId);

        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        if (fileManage == null) {
            return AjaxResult.error("需求表不存在");
        }
        if ("1".equals(fileManage.getIsFolder())) {
            return AjaxResult.error("文件夹不支持替换");
        }
        if ("1".equals(fileManage.getDeleteFlag())) {
            return AjaxResult.error("该需求已作废，不能替换");
        }
        if (!ReqStatusEnum.isArchivedOrAbove(fileManage.getAuditStatus())) {
            return AjaxResult.error("只有已归档的需求表可以替换");
        }
        // 已有待审核新版本时拒绝：两条都要抢「当前版本」会互相覆盖
        if (fileVersionMapper.countPendingVersionByFileId(fileId) > 0) {
            return AjaxResult.error("该需求已有待审核的新版本，请等审核完成后再替换");
        }

        String newFilePath = null;
        try {
            FileVersion oldVersion = fileVersionService.selectCurrentVersionByFileId(fileId);
            String oldVersionNumber = oldVersion == null ? null : oldVersion.getVersionNumber();

            // 物理文件落在原目录，保留旧文件不覆盖
            String oldPath = (oldVersion != null && StringUtils.isNotEmpty(oldVersion.getFilePath()))
                    ? oldVersion.getFilePath() : fileManage.getFilePath();
            if (StringUtils.isEmpty(oldPath)) {
                return AjaxResult.error("原文件路径缺失，无法替换");
            }
            FileInfo fileInfo = FileInfo.fromMultipartFile(file);
            String uploadDirPath = FilenameUtils.getFullPath(oldPath);
            /*
             * 历史数据的 file_path 可能是纯文件名（不含目录），
             * getFullPath 会返回空串，直接上传会落到盘符根目录，
             * 而主表又会被写成 "/xxx"，下载就找不到文件了。
             * 与 uploadFileVersion 一致：回退到默认上传目录。
             */
            if (StringUtils.isEmpty(uploadDirPath)) {
                uploadDirPath = RuoYiConfig.getUploadPath() + DateUtils.datePathByWeek();
            }
            String extSuffix = StringUtils.isEmpty(fileInfo.getExtension()) ? "" : "." + fileInfo.getExtension();

            // 版本号递增：数值 max 与总行数取大者，避免历史非数字版本号撞号
            String maxVersionNumber = fileVersionService.getMaxVersionNumberByFileId(fileId);
            int maxNum = 0;
            if (StringUtils.isNotEmpty(maxVersionNumber)) {
                try {
                    maxNum = Integer.parseInt(maxVersionNumber.trim());
                } catch (NumberFormatException ignored) {
                    maxNum = 0;
                }
            }
            int versionCnt = fileVersionService.countVersionsByFileId(fileId);
            int newSeq = Math.max(maxNum, versionCnt) + 1;
            String versionSeq = String.format("%04d", newSeq);
            String timestamp = TIMESTAMP_FORMAT.format(new Date());
            String newFileName = fileInfo.getBaseName() + "_" + timestamp + "_" + versionSeq + extSuffix;
            FileUploadUtils.upload(uploadDirPath, file, newFileName);

            String dir = uploadDirPath.endsWith("/") || uploadDirPath.endsWith("\\")
                    ? uploadDirPath : uploadDirPath + "/";
            newFilePath = dir + newFileName;

            // 旧版本置非当前：不删行、不删物理文件
            fileVersionMapper.updateFileVersionToNonCurrent(fileId);

            FileVersion version = new FileVersion();
            version.setVersionId(String.valueOf(IdUtil.getSnowflake().nextId()));
            version.setFileId(fileId);
            version.setFileName(newFileName);
            version.setOriginalName(fileInfo.getFullFileName());
            version.setIsCurrent("1");
            /*
             * 状态继承旧版本行，而不是取主表：版本级状态参与多处筛选
             * （待派发要求版本级=40），用旧值保持口径完全不变；
             * 旧版本行缺失时（历史脏数据）才回退到主表。
             */
            version.setAuditStatus(oldVersion != null && StringUtils.isNotEmpty(oldVersion.getAuditStatus())
                    ? oldVersion.getAuditStatus() : fileManage.getAuditStatus());
            String parsedName = parseVersionFromFileName(fileInfo.getFullFileName());
            version.setVersionName(StringUtils.isNotEmpty(parsedName) ? parsedName : ("版本" + newSeq));
            version.setVersionNumber(String.valueOf(newSeq));
            version.setVersionDesc("归档件替换");
            version.setFileSize(file.getSize());
            version.setFilePath(newFilePath);
            fileVersionService.insertFileVersion(version);

            // 标签跟着走：版本级优先，为空时回退文件级
            List<String> tags = oldVersion != null
                    ? selectVersionTags(oldVersion.getVersionId())
                    : null;
            if (tags == null || tags.isEmpty()) {
                tags = selectFileTags(fileId);
            }
            if (tags != null && !tags.isEmpty()) {
                saveVersionTags(version.getVersionId(), fileId, tags);
            }

            // 主表只改路径与大小：文件名、目录、状态、需求编号均不动
            FileManage update = new FileManage();
            update.setFileId(fileId);
            update.setFilePath(newFilePath);
            update.setFileSize(file.getSize());
            update.setFileType(fileInfo.getExtension());
            update.setUpdateBy(SecurityUtils.getUsername());
            update.setUpdateTime(DateUtils.getNowDate());
            fileManageMapper.updateFileManage(update);

            /*
             * 派发记录整体改绑到新版本（含已关闭的）。
             * 派发判重按「需求 + 组 + 版本」且让已关闭记录参与，
             * 只改未关闭的会让关闭保护失效，已终止的组可被重复派发。
             */
            List<String> oldVersionIds = new ArrayList<>();
            List<FileVersion> allVersions = fileVersionService.selectFileVersionByFileId(fileId);
            if (allVersions != null) {
                for (FileVersion v : allVersions) {
                    if (StringUtils.isNotEmpty(v.getVersionId())
                            && !v.getVersionId().equals(version.getVersionId())) {
                        oldVersionIds.add(v.getVersionId());
                    }
                }
            }
            int rebound = fileAssignMapper.rebindAssignVersion(fileId, version.getVersionId(), oldVersionIds);

            String remark = "替换归档件："
                    + (StringUtils.isEmpty(oldVersionNumber) ? "原版本" : ("旧 V" + oldVersionNumber))
                    + " → 新 V" + newSeq + "（" + fileInfo.getFullFileName() + "）";
            FileManage logTarget = fileManageMapper.selectFileManageById(fileId);
            if (logTarget == null) {
                // 理论上不会发生（刚更新过），仅为避开 buildFileOperLog 的空指针
                logTarget = fileManage;
            }
            fileOperLogService.insertFileOperLog(logTarget, "replace_archived",
                    version.getVersionId(), version.getVersionNumber(), remark);

            log.info("替换归档件成功：fileId={} 旧版本={} 新版本={} 改绑派发={}",
                    fileId, oldVersionNumber, newSeq, rebound);
            AjaxResult result = AjaxResult.success("已替换");
            result.put("versionNumber", version.getVersionNumber());
            result.put("reboundAssigns", rebound);
            return result;
        } catch (Exception e) {
            org.springframework.transaction.interceptor.TransactionAspectSupport
                    .currentTransactionStatus().setRollbackOnly();
            /*
             * 事务回滚不会删磁盘上的新文件，这里补一手，
             * 否则替换失败一次就在原目录遗留一个孤儿文件。
             */
            if (newFilePath != null) {
                try {
                    File leftover = new File(newFilePath);
                    if (leftover.exists() && !leftover.delete()) {
                        log.warn("替换归档件失败后未能清理新文件：{}", newFilePath);
                    }
                } catch (Exception ignored) {
                    log.warn("替换归档件失败后清理新文件异常：{}", newFilePath);
                }
            }
            log.error("替换归档件失败：fileId={}", fileId, e);
            return AjaxResult.error("替换失败：" + e.getMessage());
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

    /**
     * 修改文件路径（移动到目标目录，仅更新逻辑目录归属，不移动物理文件）
     *
     * @param fileId 文件ID
     * @param targetPath 目标目录路径（以 / 开头、以 / 结尾）
     * @return 结果
     */
    @Override
    public AjaxResult moveFile(String fileId, String targetPath) {
        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        if (fileManage == null || !"0".equals(fileManage.getIsFolder())) {
            return AjaxResult.error("文件不存在或不是文件，无法修改路径");
        }
        if (StringUtils.isEmpty(targetPath)) {
            return AjaxResult.error("目标路径不能为空");
        }
        // 规范化目标路径：以 / 开头、以 / 结尾
        String normalized = targetPath.trim();
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        if (!normalized.endsWith("/")) {
            normalized = normalized + "/";
        }
        // 解析目标目录 ID
        String targetParentId = resolveDirectoryPath(normalized, SecurityUtils.getUsername());
        if (targetParentId == null) {
            return AjaxResult.error("目标目录不存在，请先创建该目录");
        }
        String originalName = fileManage.getFileName();
        fileManage.setCurrentPath(normalized);
        fileManage.setParentId(targetParentId);
        // 同名冲突检测：目标目录下已存在同名文件/文件夹时，自动加（1）、（2）…
        String newName = resolveConflictFileName(targetParentId, originalName, fileId);
        fileManage.setFileName(newName);
        fileManage.setUpdateBy(SecurityUtils.getUsername());
        fileManage.setUpdateTime(DateUtils.getNowDate());
        fileManageMapper.updateFileManage(fileManage);
        if (!Objects.equals(newName, originalName)) {
            return AjaxResult.success("修改路径成功，目标目录存在同名文件，已自动重命名为 " + newName);
        }
        return AjaxResult.success("修改路径成功");
    }

    /**
     * 保存文件标签（全量覆盖）
     *
     * @param fileId 文件ID
     * @param tags   标签值列表
     * @return 结果
     */
    @Override
    public int saveFileTags(String fileId, List<String> tags) {
        if (fileId == null || fileId.isEmpty()) {
            return 0;
        }
        // 仅覆盖“文件级”标签（文件夹标签 / 无当前版本时的兜底），不触碰版本级标签
        fileDictMapper.deleteFileLevelDictByFileId(fileId);
        if (tags == null || tags.isEmpty()) {
            return 0;
        }
        String username = SecurityUtils.getUsername();
        Date now = DateUtils.getNowDate();
        Set<String> seen = new HashSet<>();
        List<FileDict> list = new ArrayList<>();
        for (String tag : tags) {
            if (tag == null || tag.trim().isEmpty()) {
                continue;
            }
            String v = tag.trim();
            if (!seen.add(v)) {
                continue;
            }
            FileDict fd = new FileDict();
            fd.setFileTagId(String.valueOf(IdUtil.getSnowflake().nextId()));
            fd.setFileId(fileId);
            fd.setDictValue(v);
            fd.setCreateBy(username);
            fd.setCreateTime(now);
            list.add(fd);
        }
        return list.isEmpty() ? 0 : fileDictMapper.batchInsertFileDict(list);
    }

    /**
     * 保存版本标签（全量覆盖，仅作用于指定版本）
     *
     * @param versionId 版本ID
     * @param fileId    文件ID
     * @param tags      标签值列表
     * @return 结果
     */
    @Override
    public int saveVersionTags(String versionId, String fileId, List<String> tags) {
        if (versionId == null || versionId.isEmpty()) {
            return 0;
        }
        fileDictMapper.deleteFileDictByVersionId(versionId);
        if (tags == null || tags.isEmpty()) {
            return 0;
        }
        String username = SecurityUtils.getUsername();
        Date now = DateUtils.getNowDate();
        Set<String> seen = new HashSet<>();
        List<FileDict> list = new ArrayList<>();
        for (String tag : tags) {
            if (tag == null || tag.trim().isEmpty()) {
                continue;
            }
            String v = tag.trim();
            if (!seen.add(v)) {
                continue;
            }
            FileDict fd = new FileDict();
            fd.setFileTagId(String.valueOf(IdUtil.getSnowflake().nextId()));
            fd.setFileId(fileId);
            fd.setVersionId(versionId);
            fd.setDictValue(v);
            fd.setCreateBy(username);
            fd.setCreateTime(now);
            list.add(fd);
        }
        return list.isEmpty() ? 0 : fileDictMapper.batchInsertFileDict(list);
    }

    /**
     * 查询文件的有效标签：版本级标签为空时取文件级标签
     *
     * @param fileId 文件ID
     * @return 标签值列表
     */
    @Override
    public List<String> selectFileTags(String fileId) {
        List<String> tags = fileDictMapper.selectEffectiveTagsByFileId(fileId);
        if (tags == null || tags.isEmpty()) {
            // 无当前版本时（如文件夹）取文件级标签
            tags = fileDictMapper.selectDictValuesByFileId(fileId);
        }
        return tags;
    }

    /**
     * 查询指定版本的标签值列表
     *
     * @param versionId 版本ID
     * @return 标签值列表
     */
    @Override
    public List<String> selectVersionTags(String versionId) {
        return fileDictMapper.selectDictValuesByVersionId(versionId);
    }

    /**
     * 设置文件夹标签并级联到所有子文件/子文件夹（新增的向下追加，移除的向下删除）
     *
     * @param folderId 文件夹ID
     * @param tags     标签值列表
     * @return 结果
     */
    @Override
    @Transactional
    public int saveFolderTagsWithCascade(String folderId, List<String> tags) {
        // 1. 计算本次新增/移除的标签（与现有标签的差集）
        List<String> oldTags = fileDictMapper.selectDictValuesByFileId(folderId);
        Set<String> oldSet = oldTags == null ? new HashSet<>() : new HashSet<>(oldTags);
        List<String> addedTags = new ArrayList<>();
        if (tags != null) {
            for (String tag : tags) {
                if (tag != null && !tag.trim().isEmpty() && !oldSet.contains(tag.trim())) {
                    addedTags.add(tag.trim());
                }
            }
        }
        Set<String> newSet = new HashSet<>();
        if (tags != null) {
            for (String tag : tags) {
                if (tag != null && !tag.trim().isEmpty()) {
                    newSet.add(tag.trim());
                }
            }
        }
        List<String> removedTags = new ArrayList<>();
        for (String old : oldSet) {
            if (!newSet.contains(old)) {
                removedTags.add(old);
            }
        }

        // 2. 保存文件夹自身的标签（全量覆盖）
        int count = saveFileTags(folderId, tags);

        // 3. 级联：先删除被移除的标签，再追加新增标签（dict_value 比较不区分大小写，反序会误删本次新增）
        if (!removedTags.isEmpty()) {
            cascadeRemoveTags(folderId, removedTags);
        }
        if (!addedTags.isEmpty()) {
            cascadeAddTags(folderId, addedTags);
        }
        return count;
    }

    /**
     * 递归给指定文件夹下的所有子项（含子文件夹递归）追加缺失的标签
     *
     * @param parentFolderId 父文件夹ID
     * @param tags           需要追加的标签值列表
     */
    private void cascadeAddTags(String parentFolderId, List<String> tags) {
        // 清除可能残留的分页参数，确保递归查询能获取全部子项
        PageHelper.clearPage();
        FileManage query = new FileManage();
        query.setParentId(parentFolderId);
        List<FileManage> children = fileManageMapper.selectFileManageList(query);
        if (children == null || children.isEmpty()) {
            return;
        }
        for (FileManage child : children) {
            if ("1".equals(child.getIsFolder())) {
                // 子文件夹：标签记在文件级（并继续向下递归）
                addMissingFileTags(child.getFileId(), tags);
                cascadeAddTags(child.getFileId(), tags);
            } else {
                // 子文件：写入其“当前版本”的版本级标签
                addMissingVersionTags(child.getFileId(), tags);
            }
        }
    }

    /**
     * 追加文件/文件夹缺失的“文件级”标签（不删除已有标签）
     *
     * @param fileId 文件/文件夹ID
     * @param tags   需要追加的标签值列表
     */
    private void addMissingFileTags(String fileId, List<String> tags) {
        if (fileId == null || fileId.isEmpty() || tags == null || tags.isEmpty()) {
            return;
        }
        List<String> existing = fileDictMapper.selectDictValuesByFileId(fileId);
        Set<String> existingSet = existing == null ? new HashSet<>() : new HashSet<>(existing);
        String username = SecurityUtils.getUsername();
        Date now = DateUtils.getNowDate();
        List<FileDict> toInsert = new ArrayList<>();
        for (String tag : tags) {
            if (tag == null || tag.trim().isEmpty() || existingSet.contains(tag.trim())) {
                continue;
            }
            FileDict fd = new FileDict();
            fd.setFileTagId(String.valueOf(IdUtil.getSnowflake().nextId()));
            fd.setFileId(fileId);
            fd.setDictValue(tag.trim());
            fd.setCreateBy(username);
            fd.setCreateTime(now);
            toInsert.add(fd);
            existingSet.add(tag.trim());
        }
        if (!toInsert.isEmpty()) {
            fileDictMapper.batchInsertFileDict(toInsert);
        }
    }

    /**
     * 追加文件“当前版本”缺失的版本级标签（不删除已有标签）；无当前版本时回退文件级
     *
     * @param fileId 文件ID
     * @param tags   需要追加的标签值列表
     */
    private void addMissingVersionTags(String fileId, List<String> tags) {
        if (fileId == null || fileId.isEmpty() || tags == null || tags.isEmpty()) {
            return;
        }
        FileVersion current = fileVersionService.selectCurrentVersionByFileId(fileId);
        if (current == null) {
            addMissingFileTags(fileId, tags);
            return;
        }
        String versionId = current.getVersionId();
        List<String> existing = fileDictMapper.selectDictValuesByVersionId(versionId);
        Set<String> existingSet = existing == null ? new HashSet<>() : new HashSet<>(existing);
        String username = SecurityUtils.getUsername();
        Date now = DateUtils.getNowDate();
        List<FileDict> toInsert = new ArrayList<>();
        for (String tag : tags) {
            if (tag == null || tag.trim().isEmpty() || existingSet.contains(tag.trim())) {
                continue;
            }
            FileDict fd = new FileDict();
            fd.setFileTagId(String.valueOf(IdUtil.getSnowflake().nextId()));
            fd.setFileId(fileId);
            fd.setVersionId(versionId);
            fd.setDictValue(tag.trim());
            fd.setCreateBy(username);
            fd.setCreateTime(now);
            toInsert.add(fd);
            existingSet.add(tag.trim());
        }
        if (!toInsert.isEmpty()) {
            fileDictMapper.batchInsertFileDict(toInsert);
        }
    }

    /**
     * 递归从指定文件夹下的所有子项（含子文件夹递归）删除指定标签，没有则跳过
     *
     * @param parentFolderId 父文件夹ID
     * @param tags           需要删除的标签值列表
     */
    private void cascadeRemoveTags(String parentFolderId, List<String> tags) {
        // 清除可能残留的分页参数，确保递归查询能获取全部子项
        PageHelper.clearPage();
        FileManage query = new FileManage();
        query.setParentId(parentFolderId);
        List<FileManage> children = fileManageMapper.selectFileManageList(query);
        if (children == null || children.isEmpty()) {
            return;
        }
        for (FileManage child : children) {
            if ("1".equals(child.getIsFolder())) {
                // 子文件夹：标签记在文件级（并继续向下递归）
                removeFileLevelTags(child.getFileId(), tags);
                cascadeRemoveTags(child.getFileId(), tags);
            } else {
                // 子文件：删除当前版本级与文件级标签
                removeVersionTags(child.getFileId(), tags);
            }
        }
    }

    /**
     * 按标签值删除文件/文件夹的“文件级”标签
     *
     * @param fileId 文件/文件夹ID
     * @param tags   需要删除的标签值列表
     */
    private void removeFileLevelTags(String fileId, List<String> tags) {
        if (fileId == null || fileId.isEmpty() || tags == null || tags.isEmpty()) {
            return;
        }
        fileDictMapper.deleteFileLevelDictByValues(fileId, tags);
    }

    /**
     * 按标签值删除文件的版本级标签与文件级标签。
     * 文件标签展示口径是当前版本级优先、无版本级时回退文件级，两级都删才不会从回退口径重新出现。
     *
     * @param fileId 文件ID
     * @param tags   需要删除的标签值列表
     */
    private void removeVersionTags(String fileId, List<String> tags) {
        if (fileId == null || fileId.isEmpty() || tags == null || tags.isEmpty()) {
            return;
        }
        FileVersion current = fileVersionService.selectCurrentVersionByFileId(fileId);
        if (current != null) {
            fileDictMapper.deleteVersionDictByValues(current.getVersionId(), tags);
        }
        fileDictMapper.deleteFileLevelDictByValues(fileId, tags);
    }

    /**
     * 移动文件时解析目标目录下不冲突的文件名，同名时自动加（1）、（2）…
     *
     * @param parentId      目标父目录ID
     * @param fileName      原文件名
     * @param excludeFileId 需要排除的文件ID（自身）
     * @return 不冲突的文件名
     */
    private String resolveConflictFileName(String parentId, String fileName, String excludeFileId) {
        if (fileName == null || fileName.isEmpty()) {
            return fileName;
        }
        // 原名不冲突则直接返回
        if (!hasNameConflict(parentId, fileName, excludeFileId)) {
            return fileName;
        }
        String baseName = FilenameUtils.getBaseName(fileName);
        String extension = FilenameUtils.getExtension(fileName);
        String extPart = extension == null || extension.isEmpty() ? "" : "." + extension;
        int index = 1;
        String candidate;
        do {
            candidate = baseName + "（" + index + "）" + extPart;
            index++;
        } while (hasNameConflict(parentId, candidate, excludeFileId));
        return candidate;
    }

    /**
     * 判断目标父目录下是否已存在同名文件/文件夹（排除自身）
     *
     * @param parentId      目标父目录ID
     * @param fileName      文件名
     * @param excludeFileId 需要排除的文件ID（自身）
     * @return true 表示存在同名冲突
     */
    private boolean hasNameConflict(String parentId, String fileName, String excludeFileId) {
        List<FileManage> list = fileManageMapper.selectFileManageByParentIdAndFileName(parentId, fileName);
        if (list == null || list.isEmpty()) {
            return false;
        }
        for (FileManage f : list) {
            if (f.getFileId() != null && f.getFileId().equals(excludeFileId)) {
                continue;
            }
            return true;
        }
        return false;
    }

    /**
     * 递归收集文件夹下的所有文件（含子文件夹），用于下载打包
     *
     * @param fileId 文件夹ID
     * @return 有序 Map：zip 内相对路径（含文件夹名/文件名） -> 文件信息
     */
    @Override
    /**
     * 归档信息区块：返回归档信息，并补上预提交版本标签
     * 「文件名（版本 N+1）」，N 为已归档的最新版本号。
     */
    public Map<String, Object> getArchiveInfo(String fileId)
    {
        Map<String, Object> info = fileManageMapper.selectArchiveInfo(fileId);
        if (info == null)
        {
            return null;
        }
        Object maxV = info.get("archivedVersion");
        int archived = 0;
        if (maxV instanceof Number)
        {
            archived = ((Number) maxV).intValue();
        }
        Object name = info.get("latestOriginalName");
        info.put("preSubmitLabel",
                (name == null ? "" : String.valueOf(name)) + "（版本 " + (archived + 1) + "）");
        return info;
    }

    @Override
    public LinkedHashMap<String, FileManage> collectFolderFilesForDownload(String folderId) {
        LinkedHashMap<String, FileManage> result = new LinkedHashMap<>();
        FileManage folder = fileManageMapper.selectFileManageById(folderId);
        if (folder == null || !"1".equals(folder.getIsFolder())) {
            return result;
        }
        String rootName = folder.getFileName() == null || folder.getFileName().isEmpty() ? "文件夹" : folder.getFileName();
        collectFolderFilesRecursive(folderId, rootName, result);
        return result;
    }

    /**
     * 递归收集文件夹下的文件，relativePrefix 为当前文件夹在 zip 内的相对路径
     */
    private void collectFolderFilesRecursive(String folderId, String relativePrefix, LinkedHashMap<String, FileManage> result) {
        PageHelper.clearPage();
        FileManage query = new FileManage();
        query.setParentId(folderId);
        List<FileManage> children = fileManageMapper.selectFileManageList(query);
        if (children == null || children.isEmpty()) {
            return;
        }
        for (FileManage child : children) {
            if (child.getFileName() == null || child.getFileName().isEmpty()) {
                continue;
            }
            String childPath = relativePrefix + "/" + child.getFileName();
            if ("1".equals(child.getIsFolder())) {
                collectFolderFilesRecursive(child.getFileId(), childPath, result);
            } else {
                result.put(childPath, child);
            }
        }
    }
}
