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
 *
 * <p>由 FileManageController 按业务域拆分而来（2026-09-19）。
 * 前缀仍为 {@code /system/file}，前端路径不受影响。
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file")
public class FileReqController extends BaseController
{
    private static final Logger log = LoggerFactory.getLogger(FileReqController.class);

    // 本类需要的服务（@Autowired 字段由拆分脚本按组注入）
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



    /**
     * .上传审核（通过 / 驳回）
     * 仅「待审核」状态的需求可审；审核意见必填。每次审核追加一行 {@code sys_file_check}，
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
         * S12（2026-09-23）：审核通过时**顺带归档到审核时指定的路径**。
         *
         * 需求原文（需求细节调整.md）：「合并审核派发流程……后端暂时不改已有的
         * 代码结构，让被审核通过的条目先转为审核通过，再转为已派发」——
         * 所以这里只是**顺序调用**已有的 archive 服务，
         * 不动 check / archive 内部的任何流转逻辑。
         *
         * 三个前提缺一不可：
         *   ① 审核本身成功；
         *   ② 结果是「通过」（驳回当然不归档）；
         *   ③ 前端带了 targetPath（审核弹窗里选的归档位置）。
         * 第三条同时兜住「已归档需求提交新版本」的情形 —— 那种情况文件级状态
         * 停在 40（只走版本级流转），archive 会因状态不符而拒绝。
         * 归档失败**不影响审核结果**（审核已经成功了），但要在返回里说清楚。
         */
        String targetPath = body.get("targetPath") == null ? null : String.valueOf(body.get("targetPath"));
        boolean hasPath = targetPath != null && targetPath.trim().length() > 0;
        /*
         * 2026-09-24：审核弹窗现在也能选「并入需求」（与归档弹窗口径一致）。
         * 只选了并入目标没填路径时同样要归档 —— 目标需求所在目录就是落点，
         * 所以判定条件从「有路径」放宽为「有路径或有并入目标」。
         */
        String mergeIntoFileId = body.get("mergeIntoFileId") == null ? null : String.valueOf(body.get("mergeIntoFileId"));
        boolean hasMerge = mergeIntoFileId != null && mergeIntoFileId.trim().length() > 0;
        if (result.isSuccess() && IFileCheckService.RESULT_PASS.equals(checkResult) && (hasPath || hasMerge))
        {
            Object rawTags = body.get("tags");
            ReqArchiveDTO dto = new ReqArchiveDTO();
            dto.setFileId(fileId);
            dto.setTargetPath(targetPath);
            // 2026-09-24：并入目标一并透传（没选就是 null，归档服务据此判断是新建编号还是并入）
            dto.setMergeIntoFileId(hasMerge ? mergeIntoFileId : null);
            dto.setProjectName(body.get("projectName") == null ? null : String.valueOf(body.get("projectName")));
            dto.setRemark("审核通过后自动归档");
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
                 * 归档失败 → **整个审核也失败**（2026-09-23 用户要求）。
                 *
                 * 道理：审核通过与归档是**捆绑的一步** —— 既然点了通过就一定要入库，
                 * 那归档没成，这次通过就不能算数。否则会留下一条
                 * 「已通过但没入库」的悬空需求（正是 30 这个中间态带来的麻烦）。
                 *
                 * 靠本方法上的 @Transactional 回滚：check 内部的流转（10 → 30）
                 * 会一起撤销，状态回到 10，可以重新审。
                 */
                throw new com.ruoyi.common.exception.ServiceException(
                        "归档失败，审核未生效：" + archiveResult.get("msg"));
            }
            result.put("archiveMsg", "已归档到 " + targetPath);
        }
        return result;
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
     * 流程发起页预检（2026-09-28）。
     * <p>
     * 前端在用户填完文件名后调它，拿到两样东西：
     * 「本人以前上传过的同系列文件」清单，以及「这个版本是否已经存在」的判定。
     * <p>
     * 判重口径与 {@code submitNewReq} 里的硬校验<b>共用同一个方法</b>，
     * 所以这里说没问题、提交就不会被拒；这里说有重复，提交也一定过不去。
     * <p>
     * 权限与提交入口一致：能提交的人才有必要预检。
     */
    @PreAuthorize("@ss.hasPermi('system:file:req:submit')")
    @GetMapping("/req/seriesCheck")
    public AjaxResult checkReqSeries(String fileName) {
        return fileManageService.checkReqSeries(fileName);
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
    public AjaxResult timeline(@PathVariable("fileId") String fileId,
                               @org.springframework.web.bind.annotation.RequestParam(value = "scope", required = false) String scope) {
        // 2026-09-23：scope=public 时只下发公共可见的日志 ——
        // 项目下载页面向**所有登录用户**，不能把派发/返工/完成这些内部动作暴露出去。
        boolean publicScope = "public".equals(scope);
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
            /*
             * 2026-09-23：按 scope 决定日志可见范围。
             *
             * 公共（项目下载页）—— 只留 upload / archive。
             *   下载、标签、移动、删除、作废、取消作废、返工、派发、完成统统不下发，
             *   避免暴露给无关用户。
             * 审核中心（不传 scope）—— 再加派发/返工/完成三类内部记录。
             *
             * 审核通过/驳回的 oper_log 在上面的循环里已经被剔除了（改由 sys_file_check
             * 提供，信息更全），所以白名单里不需要它们。
             */
            java.util.Set<String> allow = new java.util.HashSet<>();
            allow.add("upload");
            allow.add(ReqActionEnum.ARCHIVE.getOperType());
            if (!publicScope)
            {
                // 派发**不在此放开**：sys_file_assign 的 assigns 才是权威来源
                //（oper_log 没有目标组字段，只有文件路径）。
                // 两处都下发会出现「派发」与「派发到X组」两个节点 ——
                // 与审核通过/驳回同一类重复问题，处理方式也一致：只留信息更全的那个。
                allow.add(ReqActionEnum.REWORK.getOperType());
                allow.add(ReqActionEnum.FINISH.getOperType());
                // 2026-09-28：待审核态的「修改需求」备注（不是状态机动作，所以直接写字符串）
                allow.add("edit_req");
                // 2026-09-28：组长退回工序。放非公共范围 ——
                // 项目下载页面所有登录用户，内部验收动作不该暴露在那里。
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
             * 合成一条「上传」记录（2026-09-28）。
             *
             * 时间线早就把 upload 列进了白名单（见上面 allow.add("upload")），
             * 但这个类型**从来没有被写入过** —— 上传入口不写 sys_file_oper_log，
             * 于是那行白名单一直在空转，时间线上永远看不到
             * 「谁、什么时候、带着什么备注传的这份文件」。
             *
             * 没有去补写日志，而是直接用 sys_file 上的落库信息合成：
             *   1. **历史数据也能立刻显示** —— 补写日志救不了已经存在的文件；
             *   2. 不动上传链路，少一处可能出错的地方。
             * 仅在没有真实 upload 日志时合成，将来若真写了日志，这里会自动让位。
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
            if (!hasRealUpload)
            {
                try
                {
                    FileManage fm = fileManageService.selectFileManageById(fileId);
                    if (fm != null && fm.getCreateTime() != null)
                    {
                        FileOperLog up = new FileOperLog();
                        up.setFileId(fileId);
                        up.setOperType("upload");
                        up.setOperTime(fm.getCreateTime());
                        up.setOperUserName(fm.getCreateBy());
                        up.setFileName(fm.getFileName());
                        up.setProjectName(fm.getProjectName());
                        // 提交时填的备注，就是这条的「上传备注」
                        up.setRemark(fm.getRemark());
                        filtered.add(up);
                    }
                }
                catch (Exception e)
                {
                    // 合成失败不该让整条时间线挂掉 —— 少了上传节点而已
                    log.warn("合成上传记录失败：fileId={}", fileId, e);
                }
            }
            data.put("logs", filtered);
        } catch (Exception e) {
            log.error("查询操作日志失败：fileId={}", fileId, e);
            data.put("logs", new ArrayList<>());
        }
        /*
         * 2026-09-23（甲方案）：派发的第 1 层 —— 审核 → 组（assign_level='group'）。
         *
         * 派发去向**不在** sys_file_oper_log 里（该表没有目标组字段，remark 只有文件路径），
         * 只能从 sys_file_assign 取；第 2 层（staff，组长 → 个人）是组内分工，不下发。
         * 公开范围（项目下载页，scope=public）完全不返回 —— 那里只该看到
         * 上传/审核/归档，派发属于内部动作。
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
        }
        return AjaxResult.success(data);
    }


    /**
     * .归档需求（30 审核通过 → 40 已归档）
     *
     * 归档后生成唯一需求编号（{@code REQ-yyyyMMdd-0001}），需求进入需求库、内容锁定、可被派发。
     * 编号唯一性由索引 {@code uk_sys_file_req_code} 兜底，并发归档时允许跳号。
     * 请求体可带：{@code remark} —— 归档说明，记入需求时间线（可选）
     * {@code targetPath} —— 归档同时把文件挪到该目录，如 {@code /项目A/业务1/}；
     *         **必填**；目录不存在时会自动逐级创建
     */
    /**
     * .归档时选「并入需求」的候选：按目录ID列出已归档的文件。
     * <p>
     * 不复用 /list —— 那条路会过 resolveParentId 与 minAuditStatus，
     * 两个前置条件都会让“查不到”变成黑盒。这里按 parentId 直查，只认已归档。
     */
    @PreAuthorize("@ss.hasPermi('system:file:check:audit')")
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
    @PreAuthorize("@ss.hasPermi('system:file:check:audit')")
    @GetMapping("/req/matchByName/{fileId}")
    public AjaxResult matchByName(@PathVariable("fileId") String fileId) {
        return AjaxResult.success(fileManageService.matchExistingByName(fileId));
    }


    /**
     * .需求归档
     * 项目名称与业务类型继承targetPath目录（2026-09-18）：
     */
    @PreAuthorize("@ss.hasPermi('system:file:check:audit')")
    @Log(title = "需求归档", businessType = BusinessType.UPDATE)
    @PostMapping("/req/archive")
    public AjaxResult archiveReq(@RequestBody ReqArchiveDTO dto) {
        return fileReqArchiveService.archive(dto);
    }
}
