package com.ruoyi.file.controller;

import java.io.File;
import java.io.FileInputStream;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.servlet.http.HttpServletResponse;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.config.RuoYiConfig;
import com.ruoyi.common.constant.Constants;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.file.FileUtils;
import com.ruoyi.file.domain.FileDevProcess;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.vo.ReqReportVo;
import com.ruoyi.file.service.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * FileAssign 控制
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file")
public class FileAssignController extends BaseController
{
    private static final Logger log = LoggerFactory.getLogger(FileAssignController.class);

    /**
     * 当前登录用户 + 其角色的一行摘要（打日志用）。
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

    // 本类需要的服务
    @Autowired
    private IFileManageService fileManageService;

    @Autowired
    private IFileOperLogService fileOperLogService;

    @Autowired
    private IFileAssignService fileAssignService;

    @Autowired
    private IFileVersionService fileVersionService;

    @Autowired
    private ISysDevTaskService sysDevTaskService;

    /* ================================================================
       第 1 层：审核派发到组
       ================================================================ */

    /**
     * 派发到组（40 已归档 → 50 开发中），可一次多选。
     * <p>
     * 请求体：{@code {fileId, groupCodes[], remark, requirementList[]}}。
     * 派到系统组时一并保存「开发需求列表」，供后续派发任务时生成任务书使用。
     */
    @PreAuthorize("@ss.hasPermi('system:file:check:audit')")
    @Log(title = "需求派发", businessType = BusinessType.UPDATE)
    @PostMapping("/req/assignGroup")
    @SuppressWarnings("unchecked")
    public AjaxResult assignGroup(@RequestBody Map<String, Object> body) {
        String fileId = body == null || body.get("fileId") == null ? null : String.valueOf(body.get("fileId"));
        String remark = body == null || body.get("remark") == null ? null : String.valueOf(body.get("remark"));
        Object raw = body == null ? null : body.get("groupCodes");
        List<String> groupCodes = raw instanceof List ? (List<String>) raw : new ArrayList<>();

        // 开发需求列表（仅系统组使用）
        List<String> requirementList = new ArrayList<>();
        Object reqRaw = body == null ? null : body.get("requirementList");
        if (reqRaw instanceof List) {
            for (Object o : (List<Object>) reqRaw) {
                if (o != null) {
                    requirementList.add(String.valueOf(o));
                }
            }
        }

        AjaxResult result = fileAssignService.assignToGroups(fileId, groupCodes, remark, requirementList);
        log.info("[AssignAPI]     解析后：fileId={} groupCodes={} 需求条数={}",
                fileId, groupCodes, requirementList.size());
        logOut("/req/assignGroup", result);
        return result;
    }

    /**
     * 只把需求表推到「开发中」，不写任何组级派发记录。
     * <p>
     * 勾了工业化组、但该表属于组合因而实际派的是组合时，表本身没派出去，
     * 却仍需从审核待派发池离场。请求体：{@code {fileId, remark}}。
     */
    @PreAuthorize("@ss.hasPermi('system:file:check:audit')")
    @Log(title = "需求派发", businessType = BusinessType.UPDATE)
    @PostMapping("/req/advanceDeveloping")
    public AjaxResult advanceDeveloping(@RequestBody Map<String, Object> body) {
        String fileId = body == null || body.get("fileId") == null ? null : String.valueOf(body.get("fileId"));
        String remark = body == null || body.get("remark") == null ? null : String.valueOf(body.get("remark"));
        AjaxResult result = fileAssignService.advanceToDeveloping(fileId, remark);
        logOut("/req/advanceDeveloping", result);
        return result;
    }

    /** 输出目录：profile/softwareTask/task/{taskId}/ */
    private String softwareTaskDir(Long taskId) {
        return RuoYiConfig.getProfile() + File.separator + "softwareTask" + File.separator + "task"
                + File.separator + (taskId == null ? "unknown" : String.valueOf(taskId));
    }

    /**
     * 下载任务的软件开发任务文档：**请求时现场生成**，响应输出后立即删除临时文件。
     *
     * @param taskId 任务 ID
     * @param kind   instruction 指示书 / requirements 需求列表
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/req/softwareTask/download/{taskId}/{kind}")
    public void downloadSoftwareTask(@PathVariable("taskId") Long taskId,
                                     @PathVariable("kind") String kind,
                                     HttpServletResponse response) {
        log.info("[AssignAPI] >>> GET /req/softwareTask/download/{}/{} 当前用户：{}", taskId, kind, curUser());

        // 每个请求一个独立临时目录，避免并发下载互相覆盖
        String tmpDir = softwareTaskDir(taskId) + File.separator
                + System.nanoTime() + "-" + Thread.currentThread().getId();
        File dir = new File(tmpDir);
        try {
            File target = sysDevTaskService.generateTaskDoc(taskId, kind, tmpDir);
            if (target == null || !target.isFile()) {
                writeJsonError(response, "无法生成任务文档（非系统线任务或模板缺失）");
                return;
            }
            FileUtils.setAttachmentResponseHeader(response, target.getName());
            FileUtils.writeBytes(target.getAbsolutePath(), response.getOutputStream());
            log.info("[AssignAPI]     已生成并下发 {}（用后删除）", target.getName());
        } catch (Exception e) {
            log.error("[AssignAPI] 任务文档生成/下载失败：taskId={} kind={}", taskId, kind, e);
        } finally {
            // 传输完成即删除（无论成功与否）
            deleteQuietly(dir);
            // 顺带清掉已空的任务级目录
            File parent = dir.getParentFile();
            if (parent != null && parent.isDirectory()) {
                String[] rest = parent.list();
                if (rest != null && rest.length == 0) {
                    parent.delete();
                }
            }
        }
    }

    /** 递归删除目录（传输后的临时文件清理） */
    private void deleteQuietly(File f) {
        if (f == null || !f.exists()) {
            return;
        }
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) {
                deleteQuietly(c);
            }
        }
        if (!f.delete()) {
            log.warn("[AssignAPI] 临时文件删除失败：{}", f.getAbsolutePath());
        }
    }

    /* ================================================================
       第 2 层：组派发人员派人到具体开发者
       ================================================================ */

    /**
     * 更换开发人员。
     * <p>
     * 请求体：{@code {assignId, newDevUserId, remark}}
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
     * 临时派单：新建一条 {@code assign_level='rework'} 记录（原记录保留）。
     * <p>
     * 请求体：{@code {assignId, fromProcessId, newDevUserId, remark}}
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff') or @ss.hasPermi('system:file:assign:team')")
    @Log(title = "需求派发", businessType = BusinessType.UPDATE)
    @PostMapping("/req/assign/rework")
    public AjaxResult reworkLine(@RequestBody Map<String, Object> body) {
        log.info("[AssignAPI] >>> POST /req/assign/rework（T25 临时派单/返工）原始体={}", body);
        log.info("[AssignAPI]     当前用户：{}", curUser());

        String assignId = body == null || body.get("assignId") == null
                ? null : String.valueOf(body.get("assignId"));
        String fromProcessId = body == null || body.get("fromProcessId") == null
                ? null : String.valueOf(body.get("fromProcessId"));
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

        log.info("[AssignAPI]     解析后：assignId={} fromProcessId={} newDevUserId={} remark={}",
                assignId, fromProcessId, newDevUserId, remark);
        AjaxResult result = fileAssignService.reworkLine(assignId, fromProcessId, newDevUserId, remark);
        logOut("/req/assign/rework", result);
        return result;
    }

    /**
     * 临时派单（返工·任务级）：把一个已结单的任务整体重开，任务下各表一起重做。
     * <p>
     * 请求体：{@code {taskId, fromProcessCode, newDevUserId, remark}}
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff') or @ss.hasPermi('system:file:assign:team')")
    @Log(title = "需求派发", businessType = BusinessType.UPDATE)
    @PostMapping("/req/assign/reworkTask")
    public AjaxResult reworkTask(@RequestBody Map<String, Object> body) {
        log.info("[AssignAPI] >>> POST /req/assign/reworkTask（临时派单/返工·任务级）原始体={}", body);
        log.info("[AssignAPI]     当前用户：{}", curUser());

        Long taskId = null;
        Object rawTask = body == null ? null : body.get("taskId");
        if (rawTask != null && !StringUtils.isEmpty(String.valueOf(rawTask))) {
            try {
                taskId = Long.valueOf(String.valueOf(rawTask));
            } catch (NumberFormatException e) {
                log.warn("[AssignAPI]     taskId 格式不正确：{}", rawTask);
                return AjaxResult.error("任务ID格式不正确：" + rawTask);
            }
        }
        String fromProcessCode = body == null || body.get("fromProcessCode") == null
                ? null : String.valueOf(body.get("fromProcessCode"));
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

        log.info("[AssignAPI]     解析后：taskId={} fromProcessCode={} newDevUserId={} remark={}",
                taskId, fromProcessCode, newDevUserId, remark);
        AjaxResult result = fileAssignService.reworkTask(taskId, fromProcessCode, newDevUserId, remark);
        logOut("/req/assign/reworkTask", result);
        return result;
    }

    /**
     * 关闭派发（待分派页）：派发人员判定该需求表不需要派到本组。
     * <p>
     * 请求体：{@code {assignId, remark}}
     * 系统组的待分派行按项目聚合，后端会按项目展开到每张表。
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff') or @ss.hasPermi('system:file:assign:team')")
    @Log(title = "需求派发", businessType = BusinessType.UPDATE)
    @PostMapping("/req/assign/close")
    public AjaxResult closePendingDispatch(@RequestBody Map<String, Object> body) {
        String assignId = body == null || body.get("assignId") == null
                ? null : String.valueOf(body.get("assignId"));
        String remark = body == null || body.get("remark") == null
                ? null : String.valueOf(body.get("remark"));
        log.info("[AssignAPI] >>> POST /req/assign/close assignId={} 用户={}", assignId, curUser());
        AjaxResult result = fileAssignService.closePendingDispatch(assignId, remark);
        logOut("/req/assign/close", result);
        return result;
    }

    /**
     * 终止本线（待分派 / 逐工序页共用的啁一入口）。
     * <p>
     * 请求体：{@code {assignId, lineType, remark}}。
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff') or @ss.hasPermi('system:file:assign:team')")
    @Log(title = "需求派发", businessType = BusinessType.UPDATE)
    @PostMapping("/req/assign/terminate")
    public AjaxResult terminateLine(@RequestBody Map<String, Object> body) {
        String assignId = body == null || body.get("assignId") == null
                ? null : String.valueOf(body.get("assignId"));
        String lineType = body == null || body.get("lineType") == null
                ? null : String.valueOf(body.get("lineType"));
        String remark = body == null || body.get("remark") == null
                ? null : String.valueOf(body.get("remark"));
        log.info("[AssignAPI] >>> POST /req/assign/terminate assignId={} lineType={} 用户={}",
                assignId, lineType, curUser());
        AjaxResult result = fileAssignService.terminateLine(assignId, lineType, remark);
        logOut("/req/assign/terminate", result);
        return result;
    }

    /**
     * 工业化组逐工序返工：某道工序完成但不符合开下一道的要求时，
     * 从该道重做，不必等整个任务跑完。
     * <p>
     * 请求体：{@code {taskId, processCode, newDevUserId, remark}}
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff') or @ss.hasPermi('system:file:assign:team')")
    @Log(title = "需求派发", businessType = BusinessType.UPDATE)
    @PostMapping("/req/assign/reworkProcess")
    public AjaxResult reworkProcess(@RequestBody Map<String, Object> body) {
        Long taskId = null;
        Object rawTask = body == null ? null : body.get("taskId");
        if (rawTask != null && !StringUtils.isEmpty(String.valueOf(rawTask))) {
            try {
                taskId = Long.valueOf(String.valueOf(rawTask));
            } catch (NumberFormatException e) {
                return AjaxResult.error("任务ID格式不正确：" + rawTask);
            }
        }
        String processCode = body == null || body.get("processCode") == null
                ? null : String.valueOf(body.get("processCode"));
        Long newDevUserId = null;
        Object rawNew = body == null ? null : body.get("newDevUserId");
        if (rawNew != null && !StringUtils.isEmpty(String.valueOf(rawNew))) {
            try {
                newDevUserId = Long.valueOf(String.valueOf(rawNew));
            } catch (NumberFormatException e) {
                return AjaxResult.error("开发人员ID格式不正确：" + rawNew);
            }
        }
        String remark = body == null || body.get("remark") == null
                ? null : String.valueOf(body.get("remark"));
        log.info("[AssignAPI] >>> POST /req/assign/reworkProcess taskId={} processCode={} 用户={}",
                taskId, processCode, curUser());
        AjaxResult result = fileAssignService.reworkIndustrialProcess(taskId, processCode, newDevUserId, remark);
        logOut("/req/assign/reworkProcess", result);
        return result;
    }

    /* ================================================================
       T26 报告汇总视图
      ================================================================ */

    /**
     * 报告汇总；带 {@code taskId} 时只汇总该任务，否则汇总整个需求。
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/req/report/{fileId}")
    public AjaxResult reqReport(@PathVariable("fileId") String fileId,
                                @RequestParam(value = "taskId", required = false) String taskId) {
        log.info("[AssignAPI] >>> GET /req/report/{}?taskId={}（T26 报告汇总）当前用户：{}",
                fileId, taskId, curUser());
        ReqReportVo report = fileAssignService.getReqReport(fileId, taskId);
        if (report == null) {
            return AjaxResult.error("需求不存在");
        }
        log.info("[AssignAPI]     汇总：线={} 过程={} 附件={}",
                report.getLines().size(), report.getProcessCount(), report.getAttachCount());
        AjaxResult result = AjaxResult.success(report);
        logOut("/req/report/{fileId}", result);
        return result;
    }

    /**
     * 下载某个过程的附件
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/req/report/attach/{processId}")
    public void downloadProcessAttach(@PathVariable("processId") String processId,
                                      HttpServletResponse response) {
        log.info("[AssignAPI] >>> GET /req/report/attach/{} 当前用户：{}", processId, curUser());
        /*
         * 两级查找：先主表（当前轮），查不到再回落历史表（返工前已归档的轮次）。
         * 返工只搬行不删磁盘文件，所以上一轮的附件仍可下载。
         */
        String attachPath;
        String attachName;
        FileDevProcess process = fileAssignService.getProcessById(processId);
        if (process != null)
        {
            attachPath = process.getAttachPath();
            attachName = process.getAttachName();
        }
        else
        {
            com.ruoyi.file.domain.FileDevProcessHist hist =
                    fileAssignService.getArchivedProcessById(processId);
            if (hist == null)
            {
                writeJsonError(response, "过程不存在");
                return;
            }
            attachPath = hist.getAttachPath();
            attachName = hist.getAttachName();
            log.info("[AssignAPI]     该过程已归档（第 {} 轮返工），从历史表取附件", hist.getReworkRound());
        }
        if (StringUtils.isEmpty(attachPath))
        {
            writeJsonError(response, "该过程没有附件");
            return;
        }
        String physical = toPhysicalPath(attachPath);
        File f = new File(physical);
        if (!f.exists() || !f.isFile())
        {
            log.warn("[AssignAPI]     附件物理文件缺失：{}", physical);
            writeJsonError(response, "附件文件已丢失");
            return;
        }
        try
        {
            String name = StringUtils.isNotEmpty(attachName) ? attachName : f.getName();
            FileUtils.setAttachmentResponseHeader(response, name);
            FileUtils.writeBytes(physical, response.getOutputStream());
            log.info("[AssignAPI]     已下发附件 {} → {}", name, physical);
        } catch (Exception e) {
            log.error("[AssignAPI] 附件下载失败：{}", processId, e);
        }
    }

    /**
     * 打包下载某需求全部过程的附件：{@code 需求编号-需求名称.zip}，条目名带「序号.过程名」。
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/req/report/download/{fileId}")
    public void downloadReqReport(@PathVariable("fileId") String fileId,
                                  HttpServletResponse response) {
        log.info("[AssignAPI] >>> GET /req/report/download/{}（打包下载）当前用户：{}", fileId, curUser());
        // 打包下载是整个需求的（按任务的打包走 /req/task/attachZip/{taskId}）
        ReqReportVo report = fileAssignService.getReqReport(fileId, null);
        if (report == null) {
            writeJsonError(response, "需求不存在");
            return;
        }
        List<FileDevProcess> processes = fileAssignService.listProcesses(fileId);
        String zipName = (StringUtils.isNotEmpty(report.getReqCode()) ? report.getReqCode() : "需求")
                + "-" + (StringUtils.isNotEmpty(report.getFileName()) ? report.getFileName() : fileId)
                + ".zip";
        Set<String> used = new HashSet<>();
        int written = 0;
        try {
            response.setContentType("application/zip");
            response.setCharacterEncoding("utf-8");
            FileUtils.setAttachmentResponseHeader(response, zipName);
            try (ZipOutputStream zos = new ZipOutputStream(response.getOutputStream())) {
                for (FileDevProcess p : processes) {
                    if (StringUtils.isEmpty(p.getAttachPath())) {
                        continue;
                    }
                    String physical = toPhysicalPath(p.getAttachPath());
                    File f = new File(physical);
                    if (!f.exists() || !f.isFile()) {
                        log.warn("[AssignAPI]     跳过缺失附件：processId={} path={}",
                                p.getProcessId(), physical);
                        continue;
                    }
                    String original = StringUtils.isNotEmpty(p.getAttachName())
                            ? p.getAttachName() : f.getName();
                    zos.putNextEntry(new ZipEntry(uniqueEntryName(p, original, used)));
                    try (FileInputStream in = new FileInputStream(f)) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) != -1) {
                            zos.write(buf, 0, n);
                        }
                    }
                    zos.closeEntry();
                    written++;
                }
                zos.finish();
            }
            log.info("[AssignAPI]     打包完成：{} 个附件 → {}", written, zipName);
        } catch (Exception e) {
            log.error("[AssignAPI] 打包下载失败：{}", fileId, e);
        }
    }

    /**
     * 打包下载某任务的全部附件：关联需求表 + 全部工序附件。
     * <p>
     * 需求表取当前版本原文件；工序附件取各工序自带的成果附件。
     * 缺失的物理文件跳过并记 warn，不中断整个打包。
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/req/task/allAttachZip/{taskId}")
    public void downloadTaskAllAttachZip(@PathVariable("taskId") Long taskId,
                                         HttpServletResponse response) {
        log.info("[AssignAPI] >>> GET /req/task/allAttachZip/{} 当前用户：{}", taskId, curUser());

        Map<String, Object> info = sysDevTaskService.taskFilesOf(taskId);
        if (info == null) {
            writeJsonError(response, "任务不存在");
            return;
        }

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> files = (List<Map<String, Object>>) info.get("files");
        List<FileDevProcess> processes = fileAssignService.listProcessesByTask(taskId);

        boolean hasFiles = files != null && !files.isEmpty();
        boolean hasProcesses = processes != null && !processes.isEmpty();
        if (!hasFiles && !hasProcesses) {
            writeJsonError(response, "该任务没有关联需求表，也没有工序附件");
            return;
        }

        String taskNo = info.get("taskNo") == null ? String.valueOf(taskId) : String.valueOf(info.get("taskNo"));
        String zipName = "任务附件-" + taskNo + ".zip";
        Set<String> used = new HashSet<>();
        int written = 0;

        try {
            response.setContentType("application/zip");
            response.setCharacterEncoding("utf-8");
            FileUtils.setAttachmentResponseHeader(response, zipName);
            try (ZipOutputStream zos = new ZipOutputStream(response.getOutputStream())) {

                /* 1) 需求表：取当前版本的物理文件 */
                if (hasFiles) {
                    for (Map<String, Object> f : files) {
                        String fileId = f.get("fileId") == null ? null : String.valueOf(f.get("fileId"));
                        if (StringUtils.isEmpty(fileId)) {
                            continue;
                        }
                        FileVersion cur = fileVersionService.selectCurrentVersionByFileId(fileId);
                        if (cur == null || StringUtils.isEmpty(cur.getFilePath())) {
                            log.warn("[AssignAPI]     跳过无当前版本的需求表：fileId={}", fileId);
                            continue;
                        }
                        String physical = toPhysicalPath(cur.getFilePath());
                        File rf = new File(physical);
                        if (!rf.exists() || !rf.isFile()) {
                            log.warn("[AssignAPI]     跳过缺失的需求表文件：fileId={} path={}", fileId, physical);
                            continue;
                        }
                        String original = StringUtils.isNotEmpty(cur.getOriginalName())
                                ? cur.getOriginalName() : rf.getName();
                        String reqCode = f.get("reqCode") == null ? "" : String.valueOf(f.get("reqCode"));
                        String base = reqCode.isEmpty() ? original : (reqCode + "-" + original);
                        zos.putNextEntry(new ZipEntry(uniqueEntryName("需求表/" + base, used)));
                        copyFile(rf, zos);
                        zos.closeEntry();
                        written++;
                    }
                }

                /* 2) 工序附件：条目名带序号与工序名，便于区分 */
                if (hasProcesses) {
                    for (FileDevProcess p : processes) {
                        if (StringUtils.isEmpty(p.getAttachPath())) {
                            continue;
                        }
                        String physical = toPhysicalPath(p.getAttachPath());
                        File pf = new File(physical);
                        if (!pf.exists() || !pf.isFile()) {
                            log.warn("[AssignAPI]     跳过缺失的工序附件：processId={} path={}",
                                    p.getProcessId(), physical);
                            continue;
                        }
                        String original = StringUtils.isNotEmpty(p.getAttachName())
                                ? p.getAttachName() : pf.getName();
                        String base = uniqueTaskEntryName(p, original, used);
                        zos.putNextEntry(new ZipEntry("工序附件/" + base));
                        copyFile(pf, zos);
                        zos.closeEntry();
                        written++;
                    }
                }

                zos.finish();
            }
            log.info("[AssignAPI]     全部附件打包完成：{} 个 → {}", written, zipName);
        } catch (Exception e) {
            log.error("[AssignAPI] 全部附件打包下载失败：{}", taskId, e);
        }
    }

    /** 把文件写入 zip（块拷贝） */
    private void copyFile(File f, ZipOutputStream zos) throws java.io.IOException {
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                zos.write(buf, 0, n);
            }
        }
    }

    /** zip 内条目名去重：同名时补 (1)(2)…；条目名可能带目录前缀 */
    private String uniqueEntryName(String name, Set<String> used) {
        if (!used.contains(name)) {
            used.add(name);
            return name;
        }
        int dot = name.lastIndexOf('.');
        int slash = name.lastIndexOf('/');
        String stem = (dot > slash) ? name.substring(0, dot) : name;
        String ext = (dot > slash) ? name.substring(dot) : "";
        int i = 1;
        String candidate;
        do {
            candidate = stem + "(" + i + ")" + ext;
            i++;
        } while (used.contains(candidate));
        used.add(candidate);
        return candidate;
    }

    /**
     * 打包下载某任务全部工序的附件，条目名为 {@code 工序名-开发人员-原文件名}；无附件的工序跳过。
     */
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    @GetMapping("/req/task/attachZip/{taskId}")
    public void downloadTaskAttachZip(@PathVariable("taskId") Long taskId,
                                      HttpServletResponse response) {
        log.info("[AssignAPI] >>> GET /req/task/attachZip/{} 当前用户：{}", taskId, curUser());
        List<FileDevProcess> processes = fileAssignService.listProcessesByTask(taskId);
        if (processes.isEmpty()) {
            writeJsonError(response, "该任务没有工序");
            return;
        }
        String zipName = "任务附件-" + taskId + ".zip";
        Set<String> used = new HashSet<>();
        int written = 0;
        try {
            response.setContentType("application/zip");
            response.setCharacterEncoding("utf-8");
            FileUtils.setAttachmentResponseHeader(response, zipName);
            try (ZipOutputStream zos = new ZipOutputStream(response.getOutputStream())) {
                for (FileDevProcess p : processes) {
                    if (StringUtils.isEmpty(p.getAttachPath())) {
                        continue;
                    }
                    String physical = toPhysicalPath(p.getAttachPath());
                    File f = new File(physical);
                    if (!f.exists() || !f.isFile()) {
                        log.warn("[AssignAPI]     跳过缺失附件：processId={} path={}",
                                p.getProcessId(), physical);
                        continue;
                    }
                    String original = StringUtils.isNotEmpty(p.getAttachName())
                            ? p.getAttachName() : f.getName();
                    zos.putNextEntry(new ZipEntry(uniqueTaskEntryName(p, original, used)));
                    try (FileInputStream in = new FileInputStream(f)) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) != -1) {
                            zos.write(buf, 0, n);
                        }
                    }
                    zos.closeEntry();
                    written++;
                }
                zos.finish();
            }
            log.info("[AssignAPI]     任务打包完成：{} 个附件 → {}", written, zipName);
        } catch (Exception e) {
            log.error("[AssignAPI] 任务打包下载失败：{}", taskId, e);
        }
    }

    /** zip 内条目名（任务级）：工序名-开发人员-原名；重名时补 (1)(2)… */
    private String uniqueTaskEntryName(FileDevProcess p, String original, Set<String> used) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.isNotEmpty(p.getProcessName())) {
            sb.append(p.getProcessName()).append("-");
        }
        if (StringUtils.isNotEmpty(p.getDevUserName())) {
            sb.append(p.getDevUserName()).append("-");
        }
        sb.append(original);
        String name = sb.toString();
        int i = 1;
        while (used.contains(name)) {
            name = sb + "(" + i + ")";
            i++;
        }
        used.add(name);
        return name;
    }

    /** zip 内条目名：序号.过程名-原名；重名时补 (1)(2)… */
    private String uniqueEntryName(FileDevProcess p, String original, Set<String> used) {
        String base = (p.getSeqNo() == null ? "" : p.getSeqNo() + ".")
                + (StringUtils.isNotEmpty(p.getProcessName()) ? p.getProcessName() + "-" : "")
                + original;
        String name = base;
        int i = 1;
        while (used.contains(name)) {
            name = base + "(" + i++ + ")";
        }
        used.add(name);
        return name;
    }

    /**
     * 附件路径 → 物理路径；相对路径按 {@code Constants.RESOURCE_PREFIX} 拼接，已是物理路径的原样返回。
     */
    private String toPhysicalPath(String path) {
        if (StringUtils.isEmpty(path)) {
            return null;
        }
        if (path.startsWith(Constants.RESOURCE_PREFIX)) {
            return RuoYiConfig.getProfile() + path.substring(Constants.RESOURCE_PREFIX.length());
        }
        return path;
    }

    /** 下载类接口出错时回 JSON */
    private void writeJsonError(HttpServletResponse response, String msg) {
        try {
            response.setContentType("application/json;charset=utf-8");
            response.getWriter().write("{\"code\":500,\"msg\":\"" + msg + "\",\"data\":null}");
        } catch (Exception e) {
            log.error("[AssignAPI] 写错误响应失败", e);
        }
    }

    /**
     * 按组查询可派发的开发人员（持有该组角色标记且启用、未删除）。
     * /system/file/req/devUsers/system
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
     * 「我的任务」：当前登录用户的过程清单。
     * @param done '1' 已收取；'0'（默认）待收取
     */
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    @GetMapping("/req/data/list")
    public AjaxResult dataList(@RequestParam(value = "done", required = false) String done)
    {
        return AjaxResult.success(fileAssignService.listDataGroupLines(done));
    }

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
     * 开发人员标记过程完成（提交验收）。完成后状态为「待验收」(1)，需附件的过程必须一并上传附件。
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
     * 派发人员验收过程。
     * <p>
     * 请求体：{@code {processId, pass, remark}}；pass=true 通过，false 退回。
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

    /* ================================================================
       查询
       ================================================================ */

    /**
     * 「我的任务」页的派发人员待办，返回 {@code {pendingAssign, pendingSubAssign, reassignable, reworkable, myGroups}}。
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
     * 查询某需求的过程记录（按线路、序号排序）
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
     * 查询某需求的派发记录（按派发时间倒序）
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
