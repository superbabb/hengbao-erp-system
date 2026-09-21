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
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.ServletUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.file.FileUtils;
import com.ruoyi.common.utils.ip.IpUtils;
import com.ruoyi.file.domain.FileDevProcess;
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
 * FileAssign 控制器
 *
 * <h3>三层派发（V1.6）</h3>
 *
 * <pre>
 *   /req/assignGroup  第 1 层  审核 → 数据组 / 开发组              assign:group
 *   /req/assignTeam   第 2 层  开发组派发组长 → 系统组 / 工业化组    assign:team
 *   /req/assignStaff  第 3 层  各组派发人员 → 具体开发者            assign:staff
 * </pre>
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file")
public class FileAssignController extends BaseController
{
    private static final Logger log = LoggerFactory.getLogger(FileAssignController.class);

    /* ================================================================
       调试辅助（2026-09-20 临时加，用于排查「待派人 / 派人」相关问题）
       ================================================================ */

    /**
     * 当前登录用户 + 其角色的一行摘要。
     * <p>
     * 派发类问题十有八九出在「这个人到底有没有那个角色」上，
     * 每次请求都把它打出来，省得去数据库翻 sys_user_role。
     */
    private String curUser()
    {
        try
        {
            LoginUser loginUser = SecurityUtils.getLoginUser();
            if (loginUser == null || loginUser.getUser() == null)
            {
                return "<未登录>";
            }
            SysUser u = loginUser.getUser();
            StringBuilder sb = new StringBuilder();
            sb.append("userId=").append(u.getUserId())
              .append(" username=").append(u.getUserName())
              .append(" nick=").append(u.getNickName())
              .append(" isAdmin=").append(SecurityUtils.isAdmin(u.getUserId()))
              .append(" roles=[");
            if (u.getRoles() != null)
            {
                for (SysRole role : u.getRoles())
                {
                    sb.append(role.getRoleKey()).append(" ");
                }
            }
            return sb.append("]").toString();
        }
        catch (Exception e)
        {
            return "<取用户信息失败: " + e.getMessage() + ">";
        }
    }

    /** 统一出口日志：请求名 + 返回结果 */
    private void logOut(String api, AjaxResult result)
    {
        log.info("[AssignAPI] <<< {} 返回：{}", api, result);
    }

    // 本类需要的服务（@Autowired 字段由拆分脚本按组注入）
    @Autowired
    private IFileManageService fileManageService;

    @Autowired
    private IFileOperLogService fileOperLogService;

    @Autowired
    private IFileAssignService fileAssignService;

    /* ================================================================
       第 1 层：审核派发到组
       ================================================================ */

    /**
     * .派发到组（40 已归档 → 50 开发中）——**可一次多选**
     * <p>
     * 请求体：
     * <pre>
     * {
     *   "fileId":     "...",
     *   "groupCodes": ["data", "develop"],
     *   "remark":     "可选"
     * }
     * </pre>
     * <b>V1.6</b>：去向限**顶层两个组** —— {@code data} 数据组 / {@code develop} 开发组。
     * 审核不再直接派到系统组 / 工业化组，那一层由开发组派发组长决定
     * （见 {@code /req/assignTeam}）。
     * <p>
     * 一次提交的几个组在同一个事务里写入；任一条不合法（无权限 / 重复派发）
     * 则整个请求失败，不做“部分成功”。
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:group')")
    @Log(title = "需求派发", businessType = BusinessType.UPDATE)
    @PostMapping("/req/assignGroup")
    @SuppressWarnings("unchecked")
    public AjaxResult assignGroup(@RequestBody Map<String, Object> body) {
        log.info("[AssignAPI] >>> POST /req/assignGroup（第1层：审核→数据组/开发组）原始体={}", body);
        log.info("[AssignAPI]     当前用户：{}", curUser());
        String fileId = body == null || body.get("fileId") == null ? null : String.valueOf(body.get("fileId"));
        String remark = body == null || body.get("remark") == null ? null : String.valueOf(body.get("remark"));
        Object raw = body == null ? null : body.get("groupCodes");
        List<String> groupCodes = raw instanceof List ? (List<String>) raw : new ArrayList<>();
        AjaxResult result = fileAssignService.assignToGroups(fileId, groupCodes, remark);
        log.info("[AssignAPI]     解析后：fileId={} groupCodes={} remark={}", fileId, groupCodes, remark);
        logOut("/req/assignGroup", result);
        return result;
    }

    /* ================================================================
       第 2 层：开发组派发组长分派到下辖组
       ================================================================ */

    /**
     * .开发组内分派（第 2 层，V1.6 新增）
     * <p>
     * 请求体：
     * <pre>
     * {
     *   "fileId":     "...",
     *   "groupCodes": ["system", "industrial"],
     *   "remark":     "可选"
     * }
     * </pre>
     * 前提：该需求已由审核派发到「开发组」，且主线为 50 开发中。
     * 去向限开发组的下辖组：{@code system} 系统组 / {@code industrial} 工业化组。
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:team')")
    @Log(title = "需求派发", businessType = BusinessType.UPDATE)
    @PostMapping("/req/assignTeam")
    @SuppressWarnings("unchecked")
    public AjaxResult assignTeam(@RequestBody Map<String, Object> body) {
        log.info("[AssignAPI] >>> POST /req/assignTeam（第2层：开发组→系统组/工业化组）原始体={}", body);
        log.info("[AssignAPI]     当前用户：{}", curUser());
        String fileId = body == null || body.get("fileId") == null ? null : String.valueOf(body.get("fileId"));
        String remark = body == null || body.get("remark") == null ? null : String.valueOf(body.get("remark"));
        Object raw = body == null ? null : body.get("groupCodes");
        List<String> groupCodes = raw instanceof List ? (List<String>) raw : new ArrayList<>();
        AjaxResult result = fileAssignService.assignToSubGroups(fileId, groupCodes, remark);
        log.info("[AssignAPI]     解析后：fileId={} groupCodes={} remark={}", fileId, groupCodes, remark);
        logOut("/req/assignTeam", result);
        return result;
    }

    /**
     * .「开发组派发」页的待办清单（第 2 层）
     * <p>
     * 列出已派到该组、主线仍在 50 开发中的需求，
     * 行内带 {@code assignedGroups}（已往下派到哪些子组），页面据此置灰与防重。
     * <p>
     * 只有**有下辖组**的组才有清单 —— 数据组直接派人，没有这一层。
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:team')")
    @GetMapping("/req/assign/pending/{groupCode}")
    public AjaxResult pendingSubAssigns(@PathVariable("groupCode") String groupCode) {
        log.info("[AssignAPI] >>> GET /req/assign/pending/{}（第2层待分派清单）", groupCode);
        log.info("[AssignAPI]     当前用户：{}", curUser());
        List<com.ruoyi.file.domain.vo.DevAssignVo> rows = fileAssignService.listPendingSubAssigns(groupCode);
        log.info("[AssignAPI]     待分派行数={} 行内容={}", rows == null ? 0 : rows.size(), rows);
        AjaxResult result = AjaxResult.success(rows);
        logOut("/req/assign/pending/{groupCode}", result);
        return result;
    }

    /* ================================================================
       第 3 层：组派发人员派人到具体开发者
       ================================================================ */

    /**
     * .组内派人（写人员级派发 + 按支线模板生成全部过程记录）
     * <p>
     * 请求体（V1.6：支持一次派多条支线，各支线可派给不同的人）：
     * <pre>
     * {
     *   "fileId":     "...",
     *   "lineTypes":  ["industrial_dev", "industrial_test"],
     *   "devUserIds": [12, 15],
     *   "remark":     "可选"
     * }
     * </pre>
     * 两个数组**按下标一一对应**，长度必须一致。
     * 前提：该支线所属的组已派发，且主线为 50 开发中。
     * 派发人员只能派本组的支线（system / industrial / data 角色标记）。
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    @Log(title = "需求派发", businessType = BusinessType.UPDATE)
    @PostMapping("/req/assignStaff")
    @SuppressWarnings("unchecked")
    public AjaxResult assignStaff(@RequestBody Map<String, Object> body) {
        log.info("[AssignAPI] >>> POST /req/assignStaff（第3层：组派发人员→具体开发者）原始体={}", body);
        log.info("[AssignAPI]     当前用户：{}", curUser());
        String fileId = body == null || body.get("fileId") == null ? null : String.valueOf(body.get("fileId"));
        String remark = body == null || body.get("remark") == null ? null : String.valueOf(body.get("remark"));

        Object rawLines = body == null ? null : body.get("lineTypes");
        List<String> lineTypes = rawLines instanceof List ? (List<String>) rawLines : new ArrayList<>();

        // 人员ID逐个转换；空值保留为 null 占位，好让「支线与人一一对应」的校验能报出具体的错
        List<Long> devUserIds = new ArrayList<>();
        Object rawIds = body == null ? null : body.get("devUserIds");
        if (rawIds instanceof List) {
            for (Object o : (List<Object>) rawIds) {
                if (o == null || StringUtils.isEmpty(String.valueOf(o))) {
                    devUserIds.add(null);
                } else {
                    try {
                        devUserIds.add(Long.valueOf(String.valueOf(o)));
                    } catch (NumberFormatException e) {
                        log.warn("[AssignAPI]     开发人员ID格式不正确：{}", o);
                        return AjaxResult.error("开发人员ID格式不正确：" + o);
                    }
                }
            }
        }

        log.info("[AssignAPI]     解析后：fileId={} lineTypes={} devUserIds={} remark={}",
                fileId, lineTypes, devUserIds, remark);
        AjaxResult result = fileAssignService.assignToStaff(fileId, lineTypes, devUserIds, remark);
        logOut("/req/assignStaff", result);
        return result;
    }

    /**
     * .T13 更换开发人员（2026-09-21 新增）
     * <p>
     * 请求体：
     * <pre>
     * {
     *   "assignId":     "...",   // 人员级派发记录ID（一条线）
     *   "newDevUserId": 15,
     *   "remark":       "可选"
     * }
     * </pre>
     * 底层派发人员（系统组 / 工业化组的 {@code *_leader}）发现派错了人，
     * 或那个人临时不在时用这个接口换人。**原地替换**：不删派发记录，
     * 未开始的过程改派给新人，已提交/已完成的过程保留在原人员名下，
     * 并写一条 {@code reassign_staff} 业务日志（需求时间线可见）。
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    @Log(title = "需求派发", businessType = BusinessType.UPDATE)
    @PostMapping("/req/assign/reassign")
    public AjaxResult reassignStaff(@RequestBody Map<String, Object> body) {
        log.info("[AssignAPI] >>> POST /req/assign/reassign（T13 更换开发人员）原始体={}", body);
        log.info("[AssignAPI]     当前用户：{}", curUser());

        String assignId = body == null || body.get("assignId") == null
                ? null : String.valueOf(body.get("assignId"));
        String remark = body == null || body.get("remark") == null
                ? null : String.valueOf(body.get("remark"));

        Long newDevUserId = null;
        Object rawNew = body == null ? null : body.get("newDevUserId");
        if (rawNew != null && !StringUtils.isEmpty(String.valueOf(rawNew))) {
            try {
                newDevUserId = Long.valueOf(String.valueOf(rawNew));
            } catch (NumberFormatException e) {
                log.warn("[AssignAPI]     newDevUserId 格式不正确：{}", rawNew);
                return AjaxResult.error("开发人员ID格式不正确：" + rawNew);
            }
        }

        log.info("[AssignAPI]     解析后：assignId={} newDevUserId={} remark={}", assignId, newDevUserId, remark);
        AjaxResult result = fileAssignService.reassignStaff(assignId, newDevUserId, remark);
        logOut("/req/assign/reassign", result);
        return result;
    }

    /**
     * .按**组**查询可派发的开发人员（后端过滤，不依赖前端）
     * <p>
     * 只返回持有该组角色标记且启用、未删除的用户。
     * 开发组（中间层）不直接派人，对它的查询返回空集合。
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    @GetMapping("/req/devUsers/{groupCode}")
    public AjaxResult devUsers(@PathVariable("groupCode") String groupCode) {
        log.info("[AssignAPI] >>> GET /req/devUsers/{}（取该组可派开发人员）", groupCode);
        log.info("[AssignAPI]     当前用户：{}", curUser());
        List<SysUser> users = fileAssignService.listDevUsers(groupCode);
        log.info("[AssignAPI]     可派人数={} 明细={}", users == null ? 0 : users.size(), userBrief(users));
        AjaxResult result = AjaxResult.success(users);
        logOut("/req/devUsers/{groupCode}", result);
        return result;
    }

    /** 用户列表压缩成 name(id) 形式，避免日志里出现一大堆无关字段 */
    private List<String> userBrief(List<SysUser> users)
    {
        List<String> brief = new ArrayList<>();
        if (users == null)
        {
            return brief;
        }
        for (SysUser u : users)
        {
            brief.add(u.getNickName() + "(" + u.getUserName() + "/id=" + u.getUserId() + ")");
        }
        return brief;
    }

    /* ================================================================
       开发人员：我的任务 + 提交
       ================================================================ */

    /**
     * .「我的任务」：当前登录用户的过程清单（含需求展示信息）。
     * <p>
     * 数据范围由后端锁死在本人（用 dev_user_id），前端传什么都不影响。
     */
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    @GetMapping("/req/myTasks")
    public AjaxResult myTasks(String status) {
        log.info("[AssignAPI] >>> GET /req/myTasks?status={}", status);
        log.info("[AssignAPI]     当前用户：{}", curUser());
        List<com.ruoyi.file.domain.vo.MyTaskVo> rows = fileAssignService.listMyTasks(status);
        log.info("[AssignAPI]     过程行数={}", rows == null ? 0 : rows.size());
        if (rows != null) {
            for (com.ruoyi.file.domain.vo.MyTaskVo v : rows) {
                log.info("[AssignAPI]       行：processId={} file={} line={} seq={} 过程={} status={} devUser={}",
                        v.getProcessId(), v.getFileName(), v.getLineType(), v.getSeqNo(),
                        v.getProcessName(), v.getStatus(), v.getDevUserName());
            }
        }
        AjaxResult result = AjaxResult.success(rows);
        logOut("/req/myTasks", result);
        return result;
    }

    /**
     * .开发人员标记过程完成（提交验收）。
     * <p>
     * 完成后状态为「待验收」(1)，**不代表流程结束** —— 要派发人员验收后才是完成。
     * 需附件的过程必须一并上传附件。
     * <p>
     * 权限：{@code system:file:dev:finish}（2026-09-20 修正）。
     * 这里原来写的是旧的 {@code system:file:finish} —— 它在 V1.3 拆分权限时
     * 已被 {@code dev:finish} 取代（前端也一直用新标识），两侧不一致：
     * 旧标识授给了谁、新标识又授给了谁，两边一旦不同步就会“前端看得到按钮、点了报无权限”。
     */
    @PreAuthorize("@ss.hasPermi('system:file:dev:finish')")
    @Log(title = "开发任务", businessType = BusinessType.UPDATE)
    @PostMapping("/req/process/complete")
    public AjaxResult completeProcess(MultipartFile file, String processId, String remark) {
        log.info("[AssignAPI] >>> POST /req/process/complete（开发人员提交完成）processId={} remark={} 附件={}",
                processId, remark, file == null ? "无" : (file.getOriginalFilename() + "/" + file.getSize() + "B"));
        log.info("[AssignAPI]     当前用户：{}", curUser());
        AjaxResult result = fileAssignService.completeProcess(processId, file, remark);
        logOut("/req/process/complete", result);
        return result;
    }

    /* ================================================================
       派发人员：验收（T27）
       ================================================================ */

    /**
     * .派发人员验收过程（T27，2026-09-20 新增）
     * <p>
     * 请求体：
     * <pre>
     * {
     *   "processId": "...",
     *   "pass":      true,        // true 通过 → 已完成；false 退回 → 未开始
     *   "remark":    "验收意见（可选）"
     * }
     * </pre>
     * 只有该支线所属组的派发人员（或管理员）能验收。
     * 全部已派支线的过程都通过后，主线由 50 流转到 60。
     */
    @PreAuthorize("@ss.hasPermi('system:file:dev:verify')")
    @Log(title = "开发任务", businessType = BusinessType.UPDATE)
    @PostMapping("/req/process/verify")
    public AjaxResult verifyProcess(@RequestBody Map<String, Object> body) {
        String processId = body == null || body.get("processId") == null
                ? null : String.valueOf(body.get("processId"));
        String remark = body == null || body.get("remark") == null
                ? null : String.valueOf(body.get("remark"));
        Object rawPass = body == null ? null : body.get("pass");
        boolean pass = rawPass != null && Boolean.parseBoolean(String.valueOf(rawPass));
        log.info("[AssignAPI] >>> POST /req/process/verify（一级验收）processId={} pass={} remark={}", processId, pass, remark);
        log.info("[AssignAPI]     当前用户：{}", curUser());
        AjaxResult result = fileAssignService.verifyProcess(processId, pass, remark);
        logOut("/req/process/verify", result);
        return result;
    }

    /**
     * .上级验收整条线（T27，2026-09-20 新增）
     * <p>
     * 请求体：
     * <pre>
     * {
     *   "assignId": "...",       // 人员级派发记录ID（一条线）
     *   "pass":     true,
     *   "remark":   "验收意见（可选）"
     * }
     * </pre>
     * 只有**开发组派发组长**（或管理员）能调；且该条线的过程必须已被
     * 组派发人员全部验收完。验收通过后若所有已派组均已做完，需求自动 50 → 60。
     * <p>
     * 权限标识与过程验收共用 {@code dev:verify}。
     */
    @PreAuthorize("@ss.hasPermi('system:file:dev:verify')")
    @Log(title = "开发任务", businessType = BusinessType.UPDATE)
    @PostMapping("/req/assign/verify")
    public AjaxResult verifyAssign(@RequestBody Map<String, Object> body) {
        String assignId = body == null || body.get("assignId") == null
                ? null : String.valueOf(body.get("assignId"));
        String remark = body == null || body.get("remark") == null
                ? null : String.valueOf(body.get("remark"));
        Object rawPass = body == null ? null : body.get("pass");
        boolean pass = rawPass != null && Boolean.parseBoolean(String.valueOf(rawPass));
        log.info("[AssignAPI] >>> POST /req/assign/verify（二级验收·整条线）assignId={} pass={} remark={}", assignId, pass, remark);
        log.info("[AssignAPI]     当前用户：{}", curUser());
        AjaxResult result = fileAssignService.verifyAssign(assignId, pass, remark);
        logOut("/req/assign/verify", result);
        return result;
    }

    /* ================================================================
       查询
       ================================================================ */

    /**
     * .「我的任务」页的派发人员待办（T27）
     * <p>
     * 返回 {@code {pendingAssign, pendingSubAssign, processes, lines}}：
     * 待派人 / 待分派 / 待验收过程 / 待验收线。
     * 派发人员的全部操作都在「我的任务」页完成。
     * <p>
     * 权限用通用的 {@code task:list} —— 各类派发人员都有它。
     */
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    @GetMapping("/req/dispatcher/tasks")
    public AjaxResult myDispatcherTasks() {
        log.info("[AssignAPI] >>> GET /req/dispatcher/tasks（我的任务页·派发人员待办）");
        log.info("[AssignAPI]     当前用户：{}", curUser());
        Map<String, Object> data = fileAssignService.listMyDispatcherTasks();
        if (data == null) {
            log.warn("[AssignAPI]     服务返回 null");
        } else {
            log.info("[AssignAPI]     pendingAssign(待派人)={} 条", sizeOf(data.get("pendingAssign")));
            log.info("[AssignAPI]     pendingSubAssign(待分派)={} 条", sizeOf(data.get("pendingSubAssign")));
            log.info("[AssignAPI]     processes(待验收过程)={} 条", sizeOf(data.get("processes")));
            log.info("[AssignAPI]     lines(待验收线)={} 条", sizeOf(data.get("lines")));
            log.info("[AssignAPI]     myGroups(我管的叶子组)={}", data.get("myGroups"));
            log.info("[AssignAPI]     pendingAssign 明细={}", data.get("pendingAssign"));
            log.info("[AssignAPI]     pendingSubAssign 明细={}", data.get("pendingSubAssign"));
        }
        AjaxResult result = AjaxResult.success(data);
        logOut("/req/dispatcher/tasks", result);
        return result;
    }

    /** 集合大小，null 安全 */
    private int sizeOf(Object o)
    {
        return o instanceof java.util.Collection ? ((java.util.Collection<?>) o).size() : -1;
    }

    /**
     * .查询某需求的过程记录（按线路、序号排序）
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/req/process/list/{fileId}")
    public AjaxResult processList(@PathVariable("fileId") String fileId) {
        log.info("[AssignAPI] >>> GET /req/process/list/{}（某需求的过程记录）", fileId);
        log.info("[AssignAPI]     当前用户：{}", curUser());
        List<FileDevProcess> rows = fileAssignService.listProcesses(fileId);
        log.info("[AssignAPI]     过程行数={}", rows == null ? 0 : rows.size());
        AjaxResult result = AjaxResult.success(rows);
        logOut("/req/process/list", result);
        return result;
    }

    /**
     * .查询某需求的派发记录（按派发时间倒序）
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/req/assign/list/{fileId}")
    public AjaxResult assignList(@PathVariable("fileId") String fileId) {
        log.info("[AssignAPI] >>> GET /req/assign/list/{}（某需求的派发记录）", fileId);
        log.info("[AssignAPI]     当前用户：{}", curUser());
        List<com.ruoyi.file.domain.FileAssign> rows = fileAssignService.listByFileId(fileId);
        log.info("[AssignAPI]     派发记录={} 条", rows == null ? 0 : rows.size());
        if (rows != null)
        {
            for (com.ruoyi.file.domain.FileAssign a : rows)
            {
                log.info("[AssignAPI]       assignId={} level={} group={} line={} devUser={} parent={}",
                        a.getAssignId(), a.getAssignLevel(), a.getGroupCode(), a.getLineType(),
                        a.getDevUserName(), a.getParentAssignId());
            }
        }
        AjaxResult result = AjaxResult.success(rows);
        logOut("/req/assign/list", result);
        return result;
    }
}
