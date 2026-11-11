package com.ruoyi.file.service.impl;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.github.pagehelper.PageHelper;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileDict;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.mapper.FileDictMapper;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.service.IFileManageService;
import com.ruoyi.file.mapper.FileVersionMapper;
import com.ruoyi.file.service.IFileVersionService;
import com.ruoyi.file.util.VersionParser;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 文件管理相关查询：目录浏览、搜索、审核中心、我的提交、首页汇总、归档信息与打包收集。
 */
@Component
@Slf4j
public class FileQueryHandler {

    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private FileDictMapper fileDictMapper;

    @Autowired
    private FileVersionMapper fileVersionMapper;

    @Autowired
    private IFileVersionService fileVersionService;

    /** 首页身份卡计数使用的任务体系查询 */
    @Autowired
    private com.ruoyi.file.mapper.SysDevTaskMapper sysDevTaskMapper;

    @Autowired
    private com.ruoyi.file.mapper.FileDevProcessMapper fileDevProcessMapper;

    @Autowired
    private FileTagHandler fileTagHandler;

    @Autowired
    private FilePathHandler filePathHandler;

    // 批量回填标签时单次 IN 查询的最大 fileId 数量（SQL Server 单语句参数上限 2100，留足余量）
    private static final int TAG_QUERY_BATCH = 1000;

    // 定义日期格式（yyyyMMdd），用于搜索日期范围内的内存比较
    private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyyMMdd");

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

    /**
     * 查询文件管理
     *
     * @param fileId 文件管理ID
     * @return 文件管理
     */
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
     *
     * @param list 文件列表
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
     * @param pageNum    页码
     * @param pageSize   每页数量
     * @return 文件管理集合
     */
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

    /**
     * 查询文件管理列表（不带分页）
     *
     * @param fileManage 文件管理
     * @return 文件管理集合
     */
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

    /**
     * 查询全部文件夹
     *
     * @return 文件夹集合
     */
    public List<FileManage> listAllFolders() {
        return fileManageMapper.selectAllFolders();
    }

    /**
     * 查询可并入的目标需求（父目录下的已归档文件）
     *
     * @param parentId 父目录ID
     * @return 文件集合
     */
    public List<FileManage> listMergeTargets(String parentId) {
        if (StringUtils.isEmpty(parentId)) {
            return Collections.emptyList();
        }
        return fileManageMapper.selectArchivedFilesByParentId(parentId);
    }

    /**
     * 按原始文件名前缀查找已存在的同系列需求
     *
     * @param fileId 文件ID
     * @return 匹配结果
     */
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
        result.put("tags", fileTagHandler.selectFileTags(hit.getFileId()));
        /* 本次归档的版本号：优先取当前版本的 version_name（去掉版本字母前缀），
           无版本名时退回系统版本序号；计算失败则留空 */
        try {
            String shown = null;
            FileVersion cur = fileVersionService.selectCurrentVersionByFileId(hit.getFileId());
            if (cur != null && StringUtils.isNotEmpty(cur.getVersionName())) {
                String vn = cur.getVersionName().trim();
                /*
                 * 只取出纯数字标签：V1.3 → 1.3、S1.5 → 1.5、V1.4_20261021 → 1.4。
                 * 「版本2」这类不是版本号格式，解析不到标签，原样保留由前端按序号展示。
                 */
                String label = VersionParser.parse(vn).getLabel();
                shown = label != null ? label : vn;
            }
            if (StringUtils.isEmpty(shown)) {
                // 退回系统版本号
                shown = fileVersionMapper.getMaxVersionNumberByFileId(hit.getFileId());
            }
            if (StringUtils.isNotEmpty(shown)) {
                result.put("currentVersionNumber", shown.trim());
                try {
                    // 只有纯数字才预告下一版；文件名里的「V1.241」这种算不了，就不显示
                    result.put("nextVersionNumber", String.valueOf(Integer.parseInt(shown.trim()) + 1));
                } catch (NumberFormatException nfe) {
                    // 不是纯数字：只给当前值、不给下一版
                }
            }
            /*
             * 展示名：直接取当前版本原始文件名的解析结果（如 V1.3 / S1.5）。
             * 前端不再自己拼字母 —— 拼 V 会把 S1.5 显示成 VS1.5。
             */
            String originName = hit.getCurrentVersionOriginalName();
            result.put("currentVersionDisplay", VersionParser.parse(originName).getDisplay());
        } catch (Exception e) {
            // 版本提示失败时静默跳过
        }

        /* 能否并入：与命中文件版本号不同才可并入，同版本会被目标需求下的同名检查拒掉 */
        String selfVersion = IFileManageService.extractVersionLabel(displayName);
        String hitVersion = IFileManageService.extractVersionLabel(hit.getCurrentVersionOriginalName());
        result.put("canMerge", StringUtils.isNotEmpty(selfVersion) && StringUtils.isNotEmpty(hitVersion)
                && !selfVersion.equals(hitVersion));
        return result;
    }

    /**
     * 审核中心的文件列表
     *
     * @param fileManage 查询条件
     * @return 文件集合
     */
    public List<FileManage> selectAuditCenterList(FileManage fileManage) {
        Map<String, Object> params = fileManage.getParams();
        if (params == null) {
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
     * 待派发列表：普通需求表 + 组合行，合并后按更新时间倒序。
     * <p>
     * 两条独立查询在内存合并，不用 UNION ——
     * PageHelper 的 SQL Server 方言无法解析 TOP + UNION ALL + 派生表。
     * 分页由调用方按返回顺序切片。
     *
     * @param fileManage 查询条件
     * @return 合并排序后的全集
     */
    public List<FileManage> selectAssignableList(FileManage fileManage) {
        Map<String, Object> params = fileManage.getParams();
        if (params == null) {
            params = new HashMap<>();
            fileManage.setParams(params);
        }
        params.put("currentUser", SecurityUtils.getUsername());

        List<FileManage> all = new ArrayList<>();
        List<FileManage> files = fileManageMapper.selectAssignableFiles(fileManage);
        if (files != null) {
            fillEffectiveTags(files);
            all.addAll(files);
        }
        List<FileManage> combos = fileManageMapper.selectAssignableCombos(fileManage);
        if (combos != null) {
            all.addAll(combos);
        }

        // 组合行在上、普通表在下；同类内按更新时间 / 创建时间倒序
        all.sort((a, b) -> {
            boolean ca = "combo".equals(a.getRowType());
            boolean cb = "combo".equals(b.getRowType());
            if (ca != cb) {
                return ca ? -1 : 1;
            }
            Date ta = a.getUpdateTime() != null ? a.getUpdateTime() : a.getCreateTime();
            Date tb = b.getUpdateTime() != null ? b.getUpdateTime() : b.getCreateTime();
            if (ta == null && tb == null) return 0;
            if (ta == null) return 1;
            if (tb == null) return -1;
            return tb.compareTo(ta);
        });
        return all;
    }

    /**
     * 我的提交：查询本人上传的需求，不做状态可见性权限过滤。
     *
     * @param fileManage 查询条件
     * @return 文件集合
     */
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

    /**
     * 首页汇总：角色视角与各身份待办计数
     *
     * @return 汇总数据
     */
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
    private List<String> resolveIdentities() {
        List<String> ids = new ArrayList<>();
        String[][] dict = {
                { "system", "devSystem" },
                { "industrial", "devIndustrial" },
                { "data", "data" },
                { "system_leader", "dispatchSystem" },
                { "industrial_leader", "dispatchIndustrial" }
        };
        for (String[] pair : dict) {
            if (SecurityUtils.hasRole(pair[0])) {
                ids.add(pair[1]);
            }
        }
        return ids;
    }

    /**
     * 各身份的待办计数。
     */
    private Map<String, Object> buildIdentityCounts() {
        Map<String, Object> all = new LinkedHashMap<>();
        for (String id : resolveIdentities()) {
            Map<String, Object> one = new LinkedHashMap<>();
            if ("devSystem".equals(id) || "devIndustrial".equals(id)) {
                Long uid = SecurityUtils.getUserId();
                // 工序状态：0 未开始、1 待验收
                one.put("todo", listSize(sysDevTaskMapper.selectMyTasksByProcess(uid, "0", null)));
                one.put("toVerify", listSize(sysDevTaskMapper.selectMyTasksByProcess(uid, "1", null)));
            } else if ("dispatchSystem".equals(id) || "dispatchIndustrial".equals(id)) {
                String group = "dispatchSystem".equals(id) ? "system" : "industrial";
                one.put("toAssign", listSize(sysDevTaskMapper.selectPendingDispatchFiles(group)));
                // 待验收任务按组过滤
                one.put("toClose", listSize(sysDevTaskMapper.selectPendingUpperVerifyTasks(
                        Collections.singletonList(group))));
                /* 待我验收数量：与「我的任务 → 待我验收」页签同源（每任务计 1 行） */
                one.put("toVerify", sysDevTaskMapper.countUpperVerifyRows(group));
            } else if ("data".equals(id)) {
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
    private int listSize(List<?> list) {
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
        if (parentPath == null || parentPath.isEmpty()) {
            return true;
        }
        if ("/".equals(parentPath)) {
            fileManage.setParentId("root");
            return true;
        }
        String dirId = filePathHandler.resolveDirectoryPath(parentPath + "/", fileManage.getCreateBy());
        if (dirId != null) {
            fileManage.setParentId(dirId);
            return true;
        }
        return false;
    }

    /**
     * 归档信息区块：返回归档信息，并补上预提交版本标签
     * 「文件名（版本 N+1）」，N 为已归档的最新版本号。
     *
     * @param fileId 文件ID
     * @return 归档信息
     */
    public Map<String, Object> getArchiveInfo(String fileId) {
        Map<String, Object> info = fileManageMapper.selectArchiveInfo(fileId);
        if (info == null) {
            return null;
        }
        Object maxV = info.get("archivedVersion");
        int archived = 0;
        if (maxV instanceof Number) {
            archived = ((Number) maxV).intValue();
        }
        Object name = info.get("latestOriginalName");
        info.put("preSubmitLabel",
                (name == null ? "" : String.valueOf(name)) + "（版本 " + (archived + 1) + "）");
        return info;
    }

    /**
     * 递归收集文件夹下的所有文件（含子文件夹），用于下载打包
     *
     * @param folderId 文件夹ID
     * @return 有序 Map：zip 内相对路径（含文件夹名/文件名） -> 文件信息
     */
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
