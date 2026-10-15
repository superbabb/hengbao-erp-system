package com.ruoyi.file.service.impl;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

    /** S9-a（2026-09-22）：首页身份卡计数要用任务体系的已有查询（用全限定名，免动 import 区） */
    @Autowired
    private com.ruoyi.file.mapper.SysDevTaskMapper sysDevTaskMapper;

    @Autowired
    private com.ruoyi.file.mapper.FileAssignMapper fileAssignMapper;

    @Autowired
    private com.ruoyi.file.mapper.FileDevProcessMapper fileDevProcessMapper;

    // 定义时间戳格式（yyyyMMddHHmmss：年-月-日-时-分-秒，比如20260106134906）
    private static final SimpleDateFormat TIMESTAMP_FORMAT = new SimpleDateFormat("yyyyMMddHHmmss");

    // 批量回填标签时单次 IN 查询的最大 fileId 数量（SQL Server 单语句参数上限 2100，留足余量）
    private static final int TAG_QUERY_BATCH = 1000;

    // 定义日期格式（yyyyMMdd），用于搜索日期范围内存比较（与原 SQL CONVERT(varchar(10), create_time, 112) 一致）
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

        // 幂等：文件夹已不存在（可能被并发或重复删除），直接跳过，避免 NPE 与重复删除
        FileManage folder = fileManageMapper.selectFileManageById(folderId);
        if (folder == null) {
            return 0;
        }

        // 1. 获取该文件夹下的所有子项（文件和子文件夹）
        FileManage query = new FileManage();
        query.setParentId(folderId);
        List<FileManage> children = fileManageMapper.selectFileManageList(query);

        //如果该文件夹下面查不到文件了，说明该文件夹为空，此时删除文件夹并且记录日志即可
        if (children == null || children.isEmpty()) {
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
        // 按 ID 查询不做创建者过滤：列表查询同样展示所有文件，具体操作权限由各接口的 @PreAuthorize 控制。
        // 之前“非创建者返回 null”会导致有下载权限的用户下载他人文件时得到空响应（空文件）
        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        fillEffectiveTags(fileManage == null ? null : Collections.singletonList(fileManage));
        return fileManage;
    }

    /**
     * 按批回填文件当前版本的“有效标签”（当前版本有版本级标签则用版本级，否则回退文件级）。
     * <p>
     * 替代原先 resultMap 里的嵌套 select collection —— 那种写法会让结果中每一条记录各查一次数据库，
     * 一次列表请求就能执行几百上千条 SQL。这里改成对页内所有 fileId 做一次 IN 查询后在内存分组回填。
     * <p>
     * 注意：SQL Server 单条语句参数上限为 2100，所以按 {@link #TAG_QUERY_BATCH} 分批。
     */
    private void fillEffectiveTags(List<FileManage> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        // 去重且保持顺序，避免重复 ID 造成无谓的参数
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

        // 取「当前版本的原始展示名」—— 那是用户看到的名字；
        // 主表 file_name 会被改名等操作影响，不适合拿来当匹配依据。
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

        // 取最近更新的一条 —— 同系列里最新传的那个，它的目录最可能是当前该用的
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
        // 目录ID也带上：前端要用它去查「并入需求」候选（那个接口按 ID 查，不认路径）
        result.put("targetDirId", hit.getParentId());
        result.put("projectName", hit.getProjectName());
        result.put("reqCode", hit.getReqCode());
        result.put("tags", selectFileTags(hit.getFileId()));
        /*
         * 2026-09-24：「本次将归档为第几版」。
         * 命中同系列时，把命中那条的**当前最新版本号**与**下一版号**一并给出，
         * 让审核在弹窗里直接看到「当前 V3 → 本次归档为 V4」，不必自己数。
         * 只是锦上添花 —— 算不出就留空，前端不显示，不影响预填路径。
         *
         * 2026-10-08 改：版本号**以文件名为准**。
         * 原来给的是 version_number（系统排的 1、2、3…），于是文件名明明写着 V11、
         * 提示却说「已有最新版本 V1」。现在优先取**当前版本记录的 version_name**
         * ——那是从原始文件名解析出来的（形如 V11）——去掉 V 前缀再交给前端
         * （前端会自己补一个 V）；解析不出来（老数据 / 文件名没标版本）才退回系统序号。
         */
        try
        {
            String shown = null;
            FileVersion cur = fileVersionService.selectCurrentVersionByFileId(hit.getFileId());
            if (cur != null && StringUtils.isNotEmpty(cur.getVersionName()))
            {
                String vn = cur.getVersionName().trim();
                shown = (vn.startsWith("V") || vn.startsWith("v")) ? vn.substring(1) : vn;
            }
            if (StringUtils.isEmpty(shown))
            {
                // 回退：系统序号（老数据、或文件名没标版本）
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
        }
        catch (Exception e)
        {
            // 版本提示失败不该影响预填路径，静默跳过
        }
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

        // 先按原样找：绝大多数情况目录已存在，不必走创建流程
        String existing = resolveDirectoryPath(normalized, SecurityUtils.getUsername());
        if (existing != null) {
            return existing;
        }

        /*
         * 逐级向下：存在的复用、缺的创建。
         * 不直接“按完整路径建一个”是因为中间层可能已存在 ——
         * 那样会造出同名目录的重复记录。
         */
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
                // 项目名随父目录级联 —— 新建出来的层级不能丢归属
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
        if (!resolveParentId(fileManage)) {
            return Collections.emptyList();
        }
        PageHelper.clearPage();
        // 搜索态：递归命中子孙，但按“逐层浏览”返回当前目录直属的命中项 + 含命中文件夹
        if (isSearchMode(fileManage)) {
            return searchFileList(fileManage);
        }
        // 浏览态：仅当前目录直属子项
        List<FileManage> list = fileManageMapper.selectFileManageList(fileManage);
        fillEffectiveTags(list);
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
     * 我的提交：查「本人上传」的需求。
     * <p>
     * 和需求中心不同 —— 这里<b>不看状态可见性权限</b>：
     * 这是“我的提交物”，本人理应看到它们的全部状态（含 40 已归档）。
     * 需求中心那套 {@code system:file:req:view:*} 权限只约束“别人的需求”的浏览范围，
     * 不应反过来把自己的东西遮住。
     */
    @Override
    public List<FileManage> selectMySubmitList(FileManage fileManage) {
        Map<String, Object> params = fileManage.getParams();
        if (params == null) {
            params = new HashMap<>();
            fileManage.setParams(params);
        }
        // 状态筛选：不传（或传空）即不过滤，返回全部状态。
        // 支持两个**语义值**（与前端 Tab 一一对应）：
        //   auditing 审核中 —— 文件级 10，或存在待审核版本（T28 提交的新版本）
        //   archived 已归档 —— 30/40/50 三者合并（对提交方而言无区别）
        // 其余值按单状态处理；非法值会查不到数据，无害。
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
        // 数据范围：非管理员只能看本人上传的；管理员不受限（与需求中心口径一致）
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

    /** 开发类角色：T23 把开发拆成了多条线，V1.4 又加了数据组，首页一律归入「开发」视角 */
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
            // 提交方只看自己的：数据范围在 SQL 层用 create_by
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
     * S9-a（2026-09-22）：当前用户在工作流里有哪些**身份**。
     * <p>
     * 与 {@link #resolveHomeRole()} 的区别：那个是**单值**（多角色取其一，
     * 供提交方 / 审核方首页用）；这个是**数组**，因为一个人完全可能
     * 既是系统线开发、又是系统线派发 —— 两张卡都该显示。
     * <p>
     * 只看角色，不看有没有数据：数字统一由 counts 给，
     * 前端按 identities 决定渲染哪几张卡（数字 0 也照样显示）。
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
     * S9-a：各身份的待办计数。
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
                // '0' 未开始 + '1' 待验收 = 这个人手上还没交的活
                one.put("todo", listSize(sysDevTaskMapper.selectMyTasksByProcess(uid, "0", null)));
                one.put("toVerify", listSize(sysDevTaskMapper.selectMyTasksByProcess(uid, "1", null)));
            }
            else if ("dispatchSystem".equals(id) || "dispatchIndustrial".equals(id))
            {
                String group = "dispatchSystem".equals(id) ? "system" : "industrial";
                one.put("toAssign", listSize(sysDevTaskMapper.selectPendingDispatchFiles(group)));
                // 2026-09-29：待验收任务改成按组过滤（原先只有组长一人看，不分组）
                one.put("toClose", listSize(sysDevTaskMapper.selectPendingUpperVerifyTasks(
                        Collections.singletonList(group))));
                /*
                 * 待我验收（2026-10-15 改口径）。
                 *
                 * 原先用 selectPendingVerifyProcesses（只看工序 status='1' + line_type，
                 * 不限定任务状态、也不要求工序挂在待验收任务下）——
                 * 与「我的任务 → 待我验收」页签是**两套口径**，
                 * 实测会分叉：工业化任务有两道待验收工序时，首页显 2、页签只显 1 行。
                 *
                 * 现改用 countUpperVerifyRows —— 与页签**实际渲染的行数**同源
                 * （系统线数工序行、工业化线数任务行，并滤掉无待验收工序的任务）。
                 */
                one.put("toVerify", sysDevTaskMapper.countUpperVerifyRows(group));
            }
            else if ("data".equals(id))
            {
                /*
                 *   toReceive —— 还没做完的工序数（含已提交待验收的）
                 *   received  —— 已经做完的工序数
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
     * 解析首页展示视角。
     * <p>
     * 多角色时取其一，优先级：<b>开发 > 审核 > 提交</b> ——
     * 这是工作重心顺序：一个既被派了开发任务、又有审核职责的人，
     * 首页先告诉他手上的开发活。
     * <p>
     * 管理员归入审核视角（那三个是全局待办，对管理者最有用）；
     * 游客等其他角色返回 none，首页不渲染入口区。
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
     * 最终只返回当前目录直属的“命中项 + 含命中文件夹”（Windows 式逐层浏览，不缩进铺开）。
     *
     * @param query 已解析 parentId 的查询条件
     * @return 当前目录直属的命中项 + 含命中文件夹
     */
    private List<FileManage> searchFileList(FileManage query) {
        List<FileManage> all = fileManageMapper.selectFileManageDescendants(query);
        if (all == null || all.isEmpty()) {
            return Collections.emptyList();
        }
        // 标签筛选依赖 tags，必须在 matches() 之前按批回填（否则筛选结果为空）
        fillEffectiveTags(all);
        String currentDirId = query.getParentId();

        // 建 fileId 索引
        Map<String, FileManage> index = new HashMap<>();
        for (FileManage n : all) {
            index.put(n.getFileId(), n);
        }

        // 命中判定 + 向上标记祖先（中间文件夹）
        Set<String> matched = new HashSet<>();
        Set<String> containsMatch = new HashSet<>();
        for (FileManage n : all) {
            if (matches(n, query)) {
                matched.add(n.getFileId());
                String p = n.getParentId();
                while (p != null && !p.isEmpty() && !p.equals(currentDirId) && index.containsKey(p)) {
                    containsMatch.add(p);
                    p = index.get(p).getParentId();
                }
            }
        }

        // 返回当前目录直属项：命中 或 含命中的文件夹
        List<FileManage> result = new ArrayList<>();
        for (FileManage n : all) {
            if (!isChildOf(currentDirId, n.getParentId())) {
                continue;
            }
            if (matched.contains(n.getFileId()) || containsMatch.contains(n.getFileId())) {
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
        return result;
    }

    /**
     * 判断节点是否命中筛选条件（与原 SQL 筛选逻辑保持一致）
     */
    private boolean matches(FileManage node, FileManage query) {
        if (StringUtils.isNotEmpty(query.getProjectName())
                && (node.getProjectName() == null || !node.getProjectName().contains(query.getProjectName()))) {
            return false;
        }
        if (StringUtils.isNotEmpty(query.getFileName())) {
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
        // 公开公示（项目下载页）：「已归档及以上」过滤。
        // 浏览态由 SQL 的 params.minAuditStatus 处理，搜索态走内存判定，两处必须一致，
        // 否则用户在项目下载页一旦触发搜索（带筛选条件）就会绕过限制。
        Object minAuditStatus = query.getParams() == null ? null : query.getParams().get("minAuditStatus");
        if (minAuditStatus != null && StringUtils.isNotEmpty(String.valueOf(minAuditStatus))
                && !"1".equals(node.getIsFolder())
                && !ReqStatusEnum.isArchivedOrAbove(node.getAuditStatus())) {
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
        if (hasDateRange(query) && !inDateRange(node, query)) {
            return false;
        }
        return true;
    }

    /**
     * 判断节点创建时间是否落在筛选日期范围内（与原 SQL 的 CONVERT(varchar(10), create_time, 112) 比较一致）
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
        if (StringUtils.isNotEmpty(end) && nodeDate.compareTo(end.replace("-", "")) > 0) {
            return false;
        }
        return true;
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
        if (parentPath == null || parentPath.isEmpty()) {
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
    public AjaxResult uploadFile(MultipartFile file, FileManage fileManage) {
        try {
            // 1. 解析文件信息
            FileInfo fileInfo = FileInfo.fromMultipartFile(file);

            // 1.1 根目录不允许直接上传裸文件（没有所属文件夹），给出明确提示
            if (fileInfo.getRelativePath() == null || fileInfo.getRelativePath().isEmpty()) {
                return AjaxResult.error("文件缺少所属文件夹，不能直接上传到根目录，请先进入目标文件夹后再上传");
            }

            // 2. 处理相对路径（保持原路径，不再拼接项目名）
            processRelativePath(fileInfo, fileManage);

            // 3. 检查是否存在相同文件
            FileManage existingFile = findExistingFile(fileInfo, fileManage);

            // 4. 同名文件不再自动创建新版本（版本更新请使用“上传新版本”），直接按重复上传处理
            if (existingFile != null) {
                return handleExistingFile(fileManage);
            }else {
                // 5. 不存在相同文件，创建新文件
                return createNewFile(file, fileInfo, fileManage, null);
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

            // 6. 同名文件不再自动创建新版本（版本更新请使用“上传新版本”），直接按重复上传处理
            if (existingFile != null) {
                return handleExistingFile(fileManage);
            }

            // 7. 不存在相同文件，创建新文件
            return createNewFile(file, fileInfo, fileManage, null);
        }
        catch (Exception e) {
            log.error("文件上传失败：{}", file.getOriginalFilename(), e);
            return AjaxResult.error(e.getMessage());
        }
    }

    /**
     * 1.4处理相对路径（保持原路径，不再拼接项目名）
     *
     * @param fileInfo   文件信息
     * @param fileManage 文件管理信息
     */
    private void processRelativePath(FileInfo fileInfo, FileManage fileManage) {
        String relativePath = fileInfo.getRelativePath();
        // 项目名已有独立列（project_name）保存，不再拼接在文件夹名后，保持原相对路径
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
     * 1.6已存在同名文件时的处理。
     * 这里不再自动创建新版本（版本更新统一走“上传新版本”功能），一律拒绝；
     * 只有前端自动重试的批次例外 —— 那说明上一次请求其实已经成功，按“已存在跳过”处理。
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
     * 同系列版本查重（2026-09-28）—— 流程发起用。
     * <p>
     * 与 {@link #findExistingFile} 的区别：那个比的是**完整文件名**且只在 {@code current_path = '/'}
     * 范围内找，于是「V1.2」与「V1.3」永远不互相命中、已归档的文件也早就搬出 {@code /} 查不到。
     * 这里改成：按**文件名前缀**（V 之前的部分）圈出同系列，再比**版本号**。
     * <p>
     * 判重范围是**所有人**（createBy 传 null）：即使别人传过同一个版本，
     * 自己再传照样会产生同名冲突，只拦自己没意义。
     * <p>
     * 「已驳回(20)」<b>不拦</b>：被驳回本就意味着这版有问题、要重传，
     * 拦掉会让人没法干活。它仍会出现在预检列表里（带状态标注）。
     *
     * @param prefix       文件名前缀，由 extractNamePrefix 截出
     * @param versionLabel 版本标签，由 extractVersionLabel 解析（如 1.3）
     * @return 命中的重复记录；无重复时返回 null
     */
    private FileManage findVersionDuplicate(String prefix, String versionLabel, String excludeFileId)
    {
        if (StringUtils.isEmpty(prefix) || StringUtils.isEmpty(versionLabel))
        {
            // 没有版本号 → 不做版本判重。退化成「只有精确同名才算重复」，
            // 那条路由 findExistingFile 负责，这里不越界。
            return null;
        }
        List<FileManage> series = fileManageMapper.selectSeriesByOriginalNamePrefix(prefix, null);
        if (series == null || series.isEmpty())
        {
            return null;
        }
        for (FileManage f : series)
        {
            /*
             * 重新提交（submitChange）时文件名往往根本没改，
             * 不把自己排除掉就会命中自己 —— 一改就报「你已上传过这个版本」。
             */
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
     * 查重并组装拒绝提示 —— 供提交流程直接 return。
     *
     * @param displayName   展示文件名
     * @param excludeFileId 要排除的文件（重新提交时传自己那份；新建提交传 null）
     * @return 命中重复时返回错误结果；无重复返回 null（调用方继续走）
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
     * 对提交方展示的状态码（2026-09-28）。
     * <p>
     * 「已归档(40) / 开发中(50) / 已完成(60)」对提需求的人没有区别 ——
     * 都是「我这文件已经进系统了」，而「开发中」这种说法他既看不懂也管不着。
     * 所以 40 及以上统一归成「已归档」；30 及以下（待审核 / 已驳回 / 审核通过）保持原样，
     * 因为那些他确实需要区分（比如已驳回代表要重传）。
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
     * 流程发起页预检（2026-09-28）。
     * <p>
     * 一次返回两件事：本人上传过的同系列文件清单（展示）+ 这个版本是否已存在（判重）。
     * 判重走的是 {@link #findVersionDuplicate}，与提交时的硬校验**同一个方法** ——
     * 免得前端预检说没问题、提交却被后端拒绝（或反之）。
     * <p>
     * 上传人一律从登录态取，不接受前端传参，防止越权看到别人的文件。
     */
    @Override
    public AjaxResult checkReqSeries(String fileName)
    {
        String prefix = IFileManageService.extractNamePrefix(fileName);
        String versionLabel = IFileManageService.extractVersionLabel(fileName);
        String loginName = SecurityUtils.getUsername();

        /*
         * 返回结构：数据必须包在 AjaxResult 的 `data` 里（2026-09-28 修）。
         *
         * 第一版是直接把 series / duplicated 放在 AjaxResult **顶层**，
         * 而前端按 RuoYi 惯例读 res.data —— 于是后端明明查到了数据，
         * 页面却永远是空的（且不报错）。现在统一走 AjaxResult.success(dataMap)。
         */
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("prefix", prefix);
        data.put("versionLabel", versionLabel);

        /*
         * 展示范围：**所有人**（2026-09-28 改）。
         *
         * 原本只查本人（createBy = 登录名），把范围分成了两套：判重看所有人、展示只看本人。
         * 这个组合立即暴露一个自相矛盾的体验：
         *   提示「您已上传过 V1.0」→ 可列表里一条都看不到 → 用户不知道该拿什么去比对。
         * 另外只要 create_by 存的值与登录名对不上（历史数据、代传、大小写敏感的排序规则），
         * 本人范围的查询就会一个字都查不出来，而判重那边却是好的 —— 排查起来很费劲。
         * 现在一律列全，并带出上传人，本人传的排前面。
         */
        List<FileManage> all = StringUtils.isEmpty(prefix)
                ? new ArrayList<FileManage>()
                : fileManageMapper.selectSeriesByOriginalNamePrefix(prefix, null);
        // 本人传的排前面（SQL 已按时间倒序；稳定排序 + 返回 0 可保留同类的时间序）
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
     * 是否为“请求级失败后前端自动重试”的批次（前端重试时带 retryUpload=true）。
     * 重试时“文件已存在且内容相同”说明上一次请求其实已经成功，应视为跳过而不是失败。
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
     * @param forcedAuditStatus 强制初始状态；传 {@code null} 时按
     *                          {@link #resolveInitialAuditStatus()} 决定。
     *                          「我的提交」页提交新需求时固定传 10（必进审核）。
     * @since 2026-09-17：新增 forcedAuditStatus —— 之前初始状态只能取过渡期默认值，
     *        “提交需求必须走审核”这个新流程需要能按下自己的口径。
     */
    private AjaxResult createNewFile(MultipartFile file, FileInfo fileInfo, FileManage fileManage,
                                     String forcedAuditStatus) throws Exception {
        // 生成新文件名 (99_20260526143704_0001.txt)，无后缀时不加尾点
        String extSuffix = StringUtils.isEmpty(fileInfo.getExtension()) ? "" : "." + fileInfo.getExtension();
        String newFileName = fileInfo.getBaseName() + "_" + fileInfo.getTimestamp() + "_" + "0001" + extSuffix;
        // 上传文件
        String uploadDirPath = RuoYiConfig.getUploadPath() + DateUtils.datePathByWeek() + "/" + fileInfo.getProcessedRelativePath();
        fileInfo.setNewFileName(newFileName);
        fileInfo.setUploadDirPath(uploadDirPath);

        FileUploadUtils.upload(uploadDirPath, file, newFileName);

        // 保存文件信息
        saveFileManageInfo(fileInfo, fileManage, forcedAuditStatus);

        // 保存版本信息
        saveFileVersion(fileInfo, fileManage, forcedAuditStatus);

        // 构建返回结果
        return buildResult(fileManage,"成功创建文件");
    }

    /**
     * 1.8保存文件管理信息
     */
    /**
     * 过渡期：上传时的初始审核状态。
     * <p>
     * 管理员上传**不进入审核流程**，直接置「已完成」(60) ——
     * 过渡阶段要用管理员账号把存量文件批量录进来，
     * 每条都走一遍审核没有意义。
     * <p>
     * 非管理员维持原口径：待审核 (10)，经审核 → 归档后才进入需求库。
     * <p>
     * ⚠ <b>过渡期策略</b>。恢复正常审核流程时，删掉 admin 分支即可
     * （连同 {@code uploadFileVersion} 里两处 admin 判断）。
     */
    private String resolveInitialAuditStatus() {
        return SecurityUtils.isAdmin()
                ? ReqStatusEnum.FINISHED.getCode()
                : ReqStatusEnum.PENDING.getCode();
    }

    private void saveFileManageInfo(FileInfo fileInfo, FileManage fileManage, String forcedAuditStatus) {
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
        // 仅“文件夹/批量上传”（relativePath 非空）需要检查同名文件夹；单文件上传（relativePath 空）复用目录即可
        boolean isFolderUpload = fileInfo.getRelativePath() != null && !fileInfo.getRelativePath().isEmpty();
        // 前端在上传任务开始前已统一预检查同名冲突；同一任务的后续批次跳过逐级检查，
        // 直接复用前一批刚创建的目录，避免被误判为“已存在”（分批上传必需）
        boolean skipDuplicateCheck = isSkipDuplicateCheck(fileManage);
        fileManage.setParentId(determineParentId(processedRelativePath, fileManage, isFolderUpload && !skipDuplicateCheck));
        fileManage.setFileName(fileInfo.getFullFileName());
        fileManage.setIsFolder("0");
        // 新上传的文件进入「待审核」，经审核通过并归档后才进入需求库（见 ReqStatusEnum）。
        // 过渡期例外：管理员上传直接置「已完成」(60)，见 resolveInitialAuditStatus()
        // 新上传的文件进入「待审核」，经审核通过并归档后才进入需求库（见 ReqStatusEnum）。
        // 过渡期例外：管理员上传直接置「已完成」(60)，见 resolveInitialAuditStatus()。
        // forcedAuditStatus 不为空时以它为准（“我的提交”页提交需求：固定 10）。
        fileManage.setAuditStatus(forcedAuditStatus != null ? forcedAuditStatus : resolveInitialAuditStatus());
        fileManage.setFileType(fileType);
        fileManage.setFileSize(fileSize);

        fileManage.setCurrentPath(currentPath);
        // 确保目录与文件名之间有分隔符：子目录单文件上传时 uploadDirPath 可能不含尾斜杠，
        // 否则会生成 “.../目录文件名” 这类错误路径，导致下载找不到物理文件而返回空文件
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
     * @param checkDuplicate 是否检查同名文件夹（文件夹/批量上传为 true，单文件上传为 false）
     */
    private String determineParentId(String processedRelativePath, FileManage fileManage, boolean checkDuplicate) {
        if (processedRelativePath.isEmpty()) {
            return "root"; // 根目录下的文件
        }

        String currentDirPath = processedRelativePath.startsWith("/") ? "" : "/";
        String[] pathParts = processedRelativePath.split("/");
        // 如果fileManage已有parentId且不为root，则从该parentId开始；否则从root开始
        String startDirId = (fileManage.getParentId() != null && !fileManage.getParentId().isEmpty() && !"root".equals(fileManage.getParentId())) ? fileManage.getParentId() : "root";
        String parentId = startDirId;
        // 本次上传（同一请求内多个文件）已创建的目录，用于区分“本次刚创建可复用”与“历史已存在应拒绝”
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
            } else if (checkDuplicate && !createdDirs.contains(dir.getFileId()) && !dir.getFileId().equals(startDirId)) {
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
        //为文件夹设置 filePath（使用 currentPath 或空字符串）
        dir.setFilePath(currentPath);  // 或者 dir.setFilePath("");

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

        /*
         * 从原始文件名里解析版本号，默认填充版本1。
         */
        String parsedName = parseVersionFromFileName(fileInfo.getFullFileName());
        version.setVersionName(StringUtils.isNotEmpty(parsedName) ? parsedName : "版本1");
        version.setVersionNumber("1");
        // 2026-10-08：不再写死「文件初始版本」——用户要求清掉这个描述（留空）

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
         * 展示名与物理名分开取：
         *   - 展示名（file_name / original_name）用**用户输入**的那个名字——用户有权改名；
         *   - 物理文件后缀用**原文件**的扩展名——用户写错后缀不该让物理文件变成打不开的东西。
         * 用户输入的名字若没带后缀，把原后缀补到展示名上，列表里才不会出现无后缀的怪名字。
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

        /*
         * 同系列版本查重（2026-09-28）。
         * 这条路原本**没有任何查重** —— 两个同名校验调用点都在别的上传入口
         * （uploadFile / uploadFileInDirectory），于是「同一个版本被提两遍」
         * 能一路走到归档才被发现，甚至发现不了。
         * 前端预检可以被绕过（改请求 / 并发 / 页面缓存），所以这一道必须落在后端：
         * 「错误的文件绝不进服务器和数据库」这个保证要由机制承担，不靠调用方守规矩。
         */
        AjaxResult duplicated = checkSeriesDuplicate(displayName, null);
        if (duplicated != null)
        {
            return duplicated;
        }

        // 单文件、无目录：挂在 root 下，由审核在归档时分配正式路径（本次需求已确认）。
        fileInfo.setProcessedRelativePath("");
        fileInfo.setBaseName(baseName);
        fileInfo.setExtension(originalExt);
        fileInfo.setFullFileName(displayName);

        FileManage fileManage = new FileManage();
        fileManage.setRemark(remark);
        // 项目名与业务类型不在上传时填（用户只填文件名），归档时由审核补齐并强制校验
        fileManage.setTags(new ArrayList<>());

        try
        {
            // 固定置「待审核」(10)：这是提交需求的正式入口，必须走审核。
            // 不取 resolveInitialAuditStatus() —— 那是过渡期给管理员批量录入用的例外，
            // 若在这里生效，管理员自己提交的需求就绕过了审核，与“进入审核”的语义相悖。
            return createNewFile(file, fileInfo, fileManage, ReqStatusEnum.PENDING.getCode());
        }
        catch (Exception e)
        {
            log.error("提交需求失败：{}", fileName, e);
            return AjaxResult.error("上传失败：" + e.getMessage());
        }
    }

    /**
     * 清理用户提交的文件名：剥掉路径部分，去掉文件系统非法字符。
     * <p>
     * 用户很可能把带路径的字符串直接粘进来（{@code C:\Users\x\报告.docx}）。
     * 原样入库有两个后果：下游把路径当目录解析；物理文件名带上分隔符。
     *
     * @param raw 用户输入
     * @return 清理后的文件名；完全不可用时返回 {@code null}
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
     * 从**原始文件名**里解析版本号（2026-10-08）。
     * <p>
     * 规则：{@code [Vv] + 数字（可带 . 或 _ 分隔的多段）}，取**最后一个**匹配 ——
     * 紧挨扩展名的那个通常才是最终版本
     * （如 {@code ...PLUS V0293-V2.0 (2).docx} 取 {@code V2.0}，不是 V0293）。
     * <p>
     * 结果统一成**大写 V 前缀**：{@code V11} / {@code V1.241}；解析不到返回 {@code null}。
     * <p>
     * 背景：{@code sys_file_version.version_name} 这一列以前两条写入路径格式不一致
     * （首次上传写死「版本1」、上传新版本用前端传的值而那值从来没传过，留下空括号），
     * 现在统一从这里取。
     */
    private static String parseVersionFromFileName(String originalName)
    {
        if (StringUtils.isEmpty(originalName))
        {
            return null;
        }
        Matcher m =
                Pattern.compile("[Vv](\\d+(?:[._]\\d+)*)").matcher(originalName);
        String last = null;
        while (m.find())
        {
            last = m.group(1);
        }
        return last == null ? null : "V" + last;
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
     * @param tags        新版本标签（逗号分隔；前端上传页面默认继承上一个版本的标签，上传前可修改，可为空）
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult uploadFileVersion(MultipartFile file, String fileId, String versionName, String versionDesc, String tags) {
        try {
            // 查询文件信息
            FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
            if (fileManage == null) {
                return AjaxResult.error("文件不存在");
            }

            /*
             * T28：区分两种「上传新版本」
             *
             * 甲）需求已归档及以上（>= 40）—— 提交新版本，需重走审核流程：
             *     - 新版本状态 = 10 待审核
             *     - **不**置为当前版本（旧版本仍是当前版本）
             *     - **不**改主表的文件名与路径（否则下载会指向未审核的新文件）
             *     效果：v2 待审核期间，项目下载页仍展示并下载 v1。
             *
             * 乙）需求仍在 10/20 —— 普通版本管理（改附件）：
             *     保持原有行为，新版本立即成为当前版本，主表同步更新。
             */
            boolean reqNewVersion = ReqStatusEnum.isArchivedOrAbove(fileManage.getAuditStatus());
            // 过渡期：管理员上传/提交视为不进入审核流程，直接置「已完成」(60)
            boolean adminUpload = SecurityUtils.isAdmin();
        /*
         * 新版本是否**立即生效**（顶掉旧版本成为当前版本、主表指向它）—— 2026-09-22 加。
         *
         * 只有一种情形不立即生效：「已归档需求提交的新版本，且要正常走审核」。
         * 那时旧版本继续对外展示与下载，等审完归档再切。
         *
         * 管理员上传不走审核、直接置 60 完成 —— 它已经算完成了，就不能再挂着
         * 「当前版本还是旧版本」，否则出现「版本级 60、当前版本却指着旧版本」的自我矛盾。
         */
        boolean effectiveNow = !reqNewVersion || adminUpload;

            /*
             * T28 决策 C2：同一需求**不允许同时存在多个待审核版本**。
             * 新版本提交后处于 10，在它被审核通过并归档（或被驳回）之前，
             * 不允许再传。否则一个需求会挂着多个待审核版本，
             * 审核员无法判断该审哪个，归档也失去唯一目标。
             */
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

            // 新版本的标签：优先使用前端上传页面传入的标签（前端默认已继承“上一个版本”的标签，上传前可修改）；
            // tags 为 null 表示调用方未传（兼容旧调用），此时回退为继承文件级标签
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
                // 取旧当前版本的有效标签（须在置旧版本为非当前之前取）
                inheritedTags = selectFileTags(fileId);
            }

            // 所有旧版本设置为非当前版本
            // 不生效的新版本（已归档 + 走审核）才跳过 —— 那时旧版本要继续作为当前版本对外展示与下载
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
            // 版本级审核状态：提交新版本走待审核；普通版本管理跟随文件当前状态。
            // 过渡期例外：管理员直接置「已完成」(60)
            version.setAuditStatus(adminUpload
                    ? ReqStatusEnum.FINISHED.getCode()
                    : (reqNewVersion
                        ? ReqStatusEnum.PENDING.getCode()
                        : ReqStatusEnum.ARCHIVED.getCode()));
            /*
             * 2026-10-08：统一从**原始文件名**解析，不再用前端那个从来没传过的 versionName
             *（它一直为 null，导致这里写出一堆「版本2()」）。
             * ⚠ version_name 是 NOT NULL：解析不出来就退回「版本N」，
             *   不能给 null。
             */
            String parsedName = parseVersionFromFileName(file.getOriginalFilename());
            version.setVersionName(StringUtils.isNotEmpty(parsedName) ? parsedName : ("版本" + newVersionSeq));
            version.setVersionNumber(String.valueOf(newVersionSeq));
            version.setVersionDesc(versionDesc);

            version.setFileSize(file.getSize());
            version.setFilePath(newFilePath + newFileName);
            fileVersionService.insertFileVersion(version);

            // 继承旧版本的标签到新版本
            if (inheritedTags != null && !inheritedTags.isEmpty()) {
                saveVersionTags(version.getVersionId(), fileId, inheritedTags);
            }

            // 更新文件的最新信息
            if (reqNewVersion && !adminUpload) {
                // T28：**不**改文件名与物理路径 —— 它们必须继续指向已归档的当前版本，
                // 否则未审核的新版本会被下载。仅更新时间戳。
                FileManage touch = new FileManage();
                touch.setFileId(fileId);
                touch.setUpdateTime(DateUtils.getNowDate());
                fileManageMapper.updateFileManage(touch);
            } else {
                // 普通版本管理，或**管理员上传（立即生效）**：主表跟着指向新版本。
                // 主表指向哪里，项目下载页就下载到哪里 —— 版本级说自己是当前版本，
                // 主表却还指着旧文件，下载就会给错东西。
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
            // 管理员上传不走审核 —— 别再告诉前端「等待审核」，那会让人以为还要审
            result.put("requireAudit", reqNewVersion && !adminUpload);
            return result;
        } catch (Exception e) {
            // 标记回滚：该方法内含多步数据库操作，且已捕获异常不外抛，
            // 不手动标记的话事务会正常提交，留下不一致数据
            org.springframework.transaction.interceptor.TransactionAspectSupport
                    .currentTransactionStatus().setRollbackOnly();
            log.error("上传新版本失败：fileId={}", fileId, e);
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
     * 查询文件“有效标签”：当前版本有版本级标签则用版本级，否则回退文件级
     *
     * @param fileId 文件ID
     * @return 标签值列表
     */
    @Override
    public List<String> selectFileTags(String fileId) {
        List<String> tags = fileDictMapper.selectEffectiveTagsByFileId(fileId);
        if (tags == null || tags.isEmpty()) {
            // 兼容：无当前版本时（如文件夹）取文件级标签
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
     * 设置文件夹标签并级联到所有子文件/子文件夹（仅追加它们缺失的新增标签）
     *
     * @param folderId 文件夹ID
     * @param tags     标签值列表
     * @return 结果
     */
    @Override
    @Transactional
    public int saveFolderTagsWithCascade(String folderId, List<String> tags) {
        // 1. 计算本次新增的标签（新标签 - 旧标签）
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

        // 2. 保存文件夹自身的标签（全量覆盖）
        int count = saveFileTags(folderId, tags);

        // 3. 级联：给所有子文件/子文件夹追加它们缺失的新增标签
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
     * S7 归档信息区块（2026-09-22）。
     * <p>
     * 六项里有一项是**算出来的**：预提交版本 = 「文件名（版本 x+1）」，
     * x 是该需求目前已归档的最新版本号 —— 它是个预测值，
     * 表示「若这次提交通过审核并归档，会变成第几版」。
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
