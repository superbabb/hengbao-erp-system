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
import com.ruoyi.common.core.page.PageDomain;
import com.ruoyi.common.core.page.TableSupport;
import org.springframework.http.HttpStatus;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.ServletUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.file.FileUtils;
import com.ruoyi.common.utils.ip.IpUtils;
import com.ruoyi.file.domain.FileAssign;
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
 * FileReq 控制器
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file")
public class FileReqController extends BaseController
{
    private static final Logger log = LoggerFactory.getLogger(FileReqController.class);

    /** 审核中心需求列表的排序列，与前端表头一致；sf 与派生表 lv 同名列多，必须带别名 */
    private static final List<String> REQ_SORT_COLUMNS = Arrays.asList(
            "sf.req_code", "sf.file_name", "sf.project_name", "sf.update_time");

    /** 已派发组合视图的排序列；任务号是 outer apply 派生列，不支持排序 */
    private static final List<String> COMBO_SORT_COLUMNS =
            Arrays.asList("c.combo_label", "c.elem_count", "c.assign_time");

    // 本类需要的服务
    @Autowired
    private IFileManageService fileManageService;

    @Autowired
    private IFileOperLogService fileOperLogService;

    @Autowired
    private IFileCheckService fileCheckService;

    @Autowired
    private IFileReqEditService fileReqEditService;

    @Autowired
    private IFileReqArchiveService fileReqArchiveService;

    @Autowired
    private IFileAssignService fileAssignService;

    @Autowired
    private IFileVersionService fileVersionService;

    @Autowired
    private SysUserMapper sysUserMapper;



    /**
     * 上传审核（通过 / 驳回）：仅「待审核」状态的需求可审，每次审核追加一行 {@code sys_file_check}。
     */
    @PreAuthorize("@ss.hasPermi('system:file:check:audit')")
    @Log(title = "上传审核", businessType = BusinessType.UPDATE)
        @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
    @PostMapping("/check")
    public AjaxResult check(@RequestBody Map<String, Object> body) {
        String fileId = body.get("fileId") == null ? null : String.valueOf(body.get("fileId"));
        String checkResult = body.get("checkResult") == null ? null : String.valueOf(body.get("checkResult"));
        String remark = body.get("remark") == null ? null : String.valueOf(body.get("remark"));

        AjaxResult result = fileCheckService.check(fileId, checkResult, remark);

        /*
         * 审核通过时顺带归档到审核时指定的路径。*/

        String targetPath = body.get("targetPath") == null ? null : String.valueOf(body.get("targetPath"));
        boolean hasPath = targetPath != null && targetPath.trim().length() > 0;
        /*
         * 未填路径但选了并入目标时也要归档。
         */
        String mergeIntoFileId = body.get("mergeIntoFileId") == null ? null : String.valueOf(body.get("mergeIntoFileId"));
        boolean hasMerge = mergeIntoFileId != null && mergeIntoFileId.trim().length() > 0;
        if (result.isSuccess() && IFileCheckService.RESULT_PASS.equals(checkResult) && (hasPath || hasMerge))
        {
            Object rawTags = body.get("tags");
            ReqArchiveDTO dto = new ReqArchiveDTO();
            dto.setFileId(fileId);
            dto.setTargetPath(targetPath);
            // 并入目标一并透传；没选为 null
            dto.setMergeIntoFileId(hasMerge ? mergeIntoFileId : null);
            dto.setProjectName(body.get("projectName") == null ? null : String.valueOf(body.get("projectName")));
            dto.setRemark("审核通过后自动归档");
            /* 审核弹窗默认勾选「标注为新文件」，未传时按不标处理 */
            if (body.get("markNewFile") != null)
            {
                dto.setMarkNewFile(Boolean.valueOf(String.valueOf(body.get("markNewFile"))));
            }
            if (rawTags instanceof java.util.List)
            {
                java.util.List<String> tags = new java.util.ArrayList<>();
                for (Object t : (java.util.List<?>) rawTags)
                {
                    if (t != null && String.valueOf(t).trim().length() > 0)
                    {
                        tags.add(String.valueOf(t));
                    }
                }
                dto.setTags(tags);
            }
            AjaxResult archiveResult = fileReqArchiveService.archive(dto);
            if (!archiveResult.isSuccess())
            {
                /*
                 * 归档失败整个审核也失败。
                 */
                throw new com.ruoyi.common.exception.ServiceException(
                        "归档失败，审核未生效：" + archiveResult.get("msg"));
            }
            result.put("archiveMsg", "已归档到 " + targetPath);
        }
        return result;
    }


    /**
     * 提交需求（「我的提交」页顶端入口），直接进审核。
     */
    @PreAuthorize("@ss.hasPermi('system:file:req:submit')")
    @Log(title = "提交需求", businessType = BusinessType.INSERT)
    @PostMapping("/req/submitNew")
    public AjaxResult submitNewReq(MultipartFile file, String fileName, String remark) {
        return fileManageService.submitNewRequirement(file, fileName, remark);
    }

    /**
     * 流程发起页预检：返回「本人上传过的同系列文件」清单与「该版本是否已存在」的判定。
     */
    @PreAuthorize("@ss.hasPermi('system:file:req:submit')")
    @GetMapping("/req/seriesCheck")
    public AjaxResult checkReqSeries(String fileName) {
        return fileManageService.checkReqSeries(fileName);
    }


    /**
     * 替换需求附件（仅 10 待审核 / 20 已驳回 状态）。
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
     * 审核中心列表（与当前审核人员相关的需求）。
     */
    @PreAuthorize("@ss.hasPermi('system:file:audit:center')")
    @GetMapping("/req/auditCenter/list")
    public TableDataInfo auditCenterList(FileManage fileManage, String auditTab) {
        // auditTab 需显式接收再放入 params：它不是 FileManage 的属性，Spring 不会自动绑定
        fileManage.getParams().put("auditTab", auditTab);
        /*
         * 待派发含组合行，两条查询在内存合并后手工切片。
         * 不能走 startPage()：PageHelper 的 SQL Server 方言解析不了派生表 + UNION 类的语句。
         */
        if ("toAssign".equals(auditTab)) {
            List<FileManage> all = fileManageService.selectAssignableList(fileManage);
            PageDomain page = TableSupport.buildPageRequest();
            int pageNum = page.getPageNum() == null || page.getPageNum() < 1 ? 1 : page.getPageNum();
            int pageSize = page.getPageSize() == null || page.getPageSize() < 1 ? 10 : page.getPageSize();
            int from = (pageNum - 1) * pageSize;
            List<FileManage> rows;
            if (from >= all.size()) {
                rows = new ArrayList<>();
            } else {
                rows = new ArrayList<>(all.subList(from, Math.min(from + pageSize, all.size())));
            }
            TableDataInfo table = new TableDataInfo();
            table.setCode(HttpStatus.OK.value());
            table.setMsg("查询成功");
            table.setRows(rows);
            table.setTotal(all.size());
            return table;
        }
        startPage(REQ_SORT_COLUMNS);
        List<FileManage> list = fileManageService.selectAuditCenterList(fileManage);
        return getDataTable(list);
    }


    /**
     * 我的提交列表（提交方视角）：查「本人上传」的需求，不做状态可见性过滤。
     */
    @PreAuthorize("@ss.hasPermi('system:file:req:mysubmit')")
    @GetMapping("/req/mySubmit/list")
    public TableDataInfo mySubmitList(FileManage fileManage) {
        startPage(REQ_SORT_COLUMNS);
        List<FileManage> list = fileManageService.selectMySubmitList(fileManage);
        return getDataTable(list);
    }


    /**
     * 首页统计：按登录角色返回一组数据；不加权限注解，数据范围在 Service 层按角色收敛。
     */
    @GetMapping("/home/summary")
    public AjaxResult homeSummary() {
        return AjaxResult.success(fileManageService.homeSummary());
    }


    /**
     * 需求时间线：{@code checks} 审核记录与 {@code logs} 操作流水分开返回，由前端合并排序。
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/req/timeline/{fileId}")
    public AjaxResult timeline(@PathVariable("fileId") String fileId,
                               @org.springframework.web.bind.annotation.RequestParam(value = "scope", required = false) String scope) {
        // scope=public 时只下发公共可见的日志
        boolean publicScope = "public".equals(scope);
        Map<String, Object> data = new LinkedHashMap<>();
        // 版本行：时间线的上传节点以它为准，后面还要复用
        List<com.ruoyi.file.domain.FileVersion> fileVersions = null;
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
            // 剔除操作日志中的审核类型：审核动作两处都会写，只保留 sys_file_check 那一条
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
            /*
             * 按 scope 决定日志可见范围：公共范围只留 upload / archive，
             * 非公共范围再加返工 / 完成等内部记录。
             */
            java.util.Set<String> allow = new java.util.HashSet<>();
            // 真实的上传日志（部分入口会写）；没写的由下方用版本表合成一条
            allow.add("upload");
            allow.add(ReqActionEnum.ARCHIVE.getOperType());
            // 并入他表的源文件：只写在这类文件自己的时间线上，不补就看不到「它被并走了」
            allow.add("merge_out");
            if (!publicScope)
            {
                // 派发不在白名单：sys_file_assign 的 assigns 才是权威来源
                allow.add(ReqActionEnum.REWORK.getOperType());
                allow.add(ReqActionEnum.FINISH.getOperType());
                // 待审核态的「修改需求」备注
                allow.add("edit_req");
                // 组长退回工序（内部验收动作，放非公共范围）
                allow.add("verify_reject");
            }
            java.util.List<FileOperLog> filtered = new java.util.ArrayList<>();
            for (FileOperLog item : logs)
            {
                if (item.getOperType() != null && allow.contains(item.getOperType()))
                {
                    filtered.add(item);
                }
            }

            /*
             * 上传节点：以版本表第一条（V1）为准合成，保证任何入口都有「上传」。
             * 日志表的 upload 只在部分入口写（提交需求 / 并入 / 替换归档件都不写），
             * 靠它会出现缺节点；已有真实 upload 日志时不重复补。
             */
            boolean hasRealUpload = false;
            for (FileOperLog item : filtered)
            {
                if ("upload".equals(item.getOperType()))
                {
                    hasRealUpload = true;
                    break;
                }
            }
            try
            {
                fileVersions = fileVersionService.selectFileVersionByFileId(fileId);
            }
            catch (Exception e)
            {
                log.warn("查询版本失败：fileId={}", fileId, e);
            }
            if (!hasRealUpload)
            {
                try
                {
                    FileOperLog up = new FileOperLog();
                    up.setFileId(fileId);
                    up.setOperType("upload");
                    if (fileVersions != null && !fileVersions.isEmpty())
                    {
                        // 首个版本就是首次上传。入参已按 create_time 升序，这里再取最小防御。
                        com.ruoyi.file.domain.FileVersion first = fileVersions.get(0);
                        for (com.ruoyi.file.domain.FileVersion v : fileVersions)
                        {
                            if (v.getCreateTime() != null && first.getCreateTime() != null
                                    && v.getCreateTime().before(first.getCreateTime()))
                            {
                                first = v;
                            }
                        }
                        up.setOperTime(first.getCreateTime());
                        up.setOperUserName(first.getCreateBy());
                        up.setFileName(first.getOriginalName());
                    }
                    else
                    {
                        // 版本表也为空（历史脏数据）：回退主表落库信息
                        FileManage fm = fileManageService.selectFileManageById(fileId);
                        if (fm == null || fm.getCreateTime() == null)
                        {
                            up = null;
                        }
                        else
                        {
                            up.setOperTime(fm.getCreateTime());
                            up.setOperUserName(fm.getCreateBy());
                            up.setFileName(fm.getFileName());
                            up.setProjectName(fm.getProjectName());
                            // 提交时填的备注
                            up.setRemark(fm.getRemark());
                        }
                    }
                    if (up != null)
                    {
                        filtered.add(up);
                    }
                }
                catch (Exception e)
                {
                    // 合成失败只少了上传节点，不影响整条时间线
                    log.warn("合成上传记录失败：fileId={}", fileId, e);
                }
            }
            data.put("logs", filtered);
        } catch (Exception e) {
            log.error("查询操作日志失败：fileId={}", fileId, e);
            data.put("logs", new ArrayList<>());
        }
        /*
         * 版本节点：每版一条，前端渲染为「上传」/「新增版本」。
         * 版本表是唯一可靠的事实来源：无论走哪个入口（提交需求 / 上传新版本 / 并入 / 替换归档件），
         * 都会落一行。
         */
        try
        {
            List<Map<String, Object>> vlist = new ArrayList<>();
            if (fileVersions != null)
            {
                for (com.ruoyi.file.domain.FileVersion v : fileVersions)
                {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("versionId", v.getVersionId());
                    m.put("versionNumber", v.getVersionNumber());
                    m.put("versionName", v.getVersionName());
                    m.put("originalName", v.getOriginalName());
                    m.put("auditStatus", v.getAuditStatus());
                    m.put("createBy", v.getCreateBy());
                    m.put("createByName", nickOfUser(v.getCreateBy()));
                    m.put("createTime", v.getCreateTime());
                    vlist.add(m);
                }
            }
            data.put("versions", vlist);
        }
        catch (Exception e)
        {
            log.error("下发版本节点失败：fileId={}", fileId, e);
            data.put("versions", new ArrayList<>());
        }
        /*
         * 派发的第 1 层：审核 → 组（assign_level='group'）。
         */
        if (!publicScope) {
            try {
                List<FileAssign> assigns = new ArrayList<>();
                List<FileAssign> all = fileAssignService.listByFileId(fileId);
                if (all != null) {
                    for (FileAssign item : all) {
                        if ("group".equals(item.getAssignLevel())) {
                            assigns.add(item);
                        }
                    }
                }
                data.put("assigns", assigns);
            } catch (Exception e) {
                log.error("查询派发记录失败：fileId={}", fileId, e);
                data.put("assigns", new ArrayList<>());
            }
            /*
             * 组合派发：有组合的表不写组级派发记录，工业化线由组合承载，
             * 故需单独下发一份，否则时间线上看不到「表是怎么进的工业化组」。
             */
            try {
                data.put("combos", fileAssignService.listCombosOfFile(fileId));
            } catch (Exception e) {
                log.error("查询组合派发记录失败：fileId={}", fileId, e);
                data.put("combos", new ArrayList<>());
            }
        }
        return AjaxResult.success(data);
    }

    /**
     * 用户名 → 昵称；查不到或为空时返回原名。
     */
    private String nickOfUser(String userName)
    {
        if (StringUtils.isEmpty(userName))
        {
            return "";
        }
        try
        {
            com.ruoyi.common.core.domain.entity.SysUser u = sysUserMapper.selectUserByUserName(userName);
            if (u != null && StringUtils.isNotEmpty(u.getNickName()))
            {
                return u.getNickName();
            }
        }
        catch (Exception e)
        {
            log.warn("查昵称失败：userName={}", userName, e);
        }
        return userName;
    }

    /**
     * 「已派发」页签的组合视图：本审核人派发出去的组合。
     */
    @PreAuthorize("@ss.hasPermi('system:file:check:audit')")
    @GetMapping("/req/auditCenter/combos")
    public TableDataInfo auditCenterCombos(String keyword) {
        startPage(COMBO_SORT_COLUMNS);
        List<com.ruoyi.file.domain.vo.ComboAssignVo> list = fileAssignService.listMyAssignedCombos(keyword);
        return getDataTable(list);
    }


    /**
     * .归档需求（30 审核通过 → 40 已归档）
     * 归档后生成唯一需求编号（{@code REQ-yyyyMMdd-0001}），需求进入需求库、内容锁定、可被派发。
     */
    @PreAuthorize("@ss.hasPermi('system:file:check:audit')")
    @GetMapping("/req/mergeTargets/{parentId}")
    public AjaxResult mergeTargets(@PathVariable("parentId") String parentId) {
        return AjaxResult.success(fileManageService.listMergeTargets(parentId));
    }


    /**
     * 归档自动填路径：按文件名前缀（截断 V 之前）匹配已有的同系列文件。
     */
    @PreAuthorize("@ss.hasPermi('system:file:check:audit')")
    @GetMapping("/req/matchByName/{fileId}")
    public AjaxResult matchByName(@PathVariable("fileId") String fileId) {
        return AjaxResult.success(fileManageService.matchExistingByName(fileId));
    }


    /**
     * 需求归档；项目名称与业务类型继承 targetPath 目录。
     */
    @PreAuthorize("@ss.hasPermi('system:file:check:audit')")
    @Log(title = "需求归档", businessType = BusinessType.UPDATE)
    @PostMapping("/req/archive")
    public AjaxResult archiveReq(@RequestBody ReqArchiveDTO dto) {
        return fileReqArchiveService.archive(dto);
    }
}
