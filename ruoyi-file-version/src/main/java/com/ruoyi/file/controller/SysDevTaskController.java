package com.ruoyi.file.controller;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.file.FileUploadUtils;
import com.ruoyi.common.config.RuoYiConfig;
import com.ruoyi.file.domain.SysDevTask;
import com.ruoyi.file.domain.enums.DevLineEnum;
import com.ruoyi.file.service.ISysDevTaskService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletResponse;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 开发任务台账 Controller（第三阶段 S2，2026-09-22）。
 *
 * <h3>流程</h3>
 * <pre>
 *   建任务(10 待派发) → 派发(20 进行中) → 接受 → 提交完成(30 待结单)
 *     → 一级验收（底层派发人员，不占状态）→ 组长确认关闭(40 已结单)
 * </pre>
 *
 * <p>权限沿用 S1 建的 {@code system:dev:task:*} 一组标识。
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file/devtask")
public class SysDevTaskController extends BaseController
{
    private static final Logger log = LoggerFactory.getLogger(SysDevTaskController.class);

    @Autowired
    private ISysDevTaskService sysDevTaskService;

    /* ================================================================
       查询
       ================================================================ */

    /** 任务列表（分页；排序口径：期望完成时间升序、空值最后） */
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysDevTask query)
    {
        startPage();
        return getDataTable(sysDevTaskService.selectSysDevTaskList(query));
    }

    /** 任务详情 */
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    @GetMapping("/{taskId}")
    public AjaxResult detail(@PathVariable("taskId") Long taskId)
    {
        SysDevTask task = sysDevTaskService.selectSysDevTaskById(taskId);
        return task == null ? AjaxResult.error("任务不存在") : AjaxResult.success(task);
    }

    /**
     * 预览下一个任务编号。
     * <p>
     * 前端选完「分类」后调它，把编号显示在表单里；用户仍可手工改。
     * 纯预演不占号。
     */
    /**
     * 预演下一个任务编号（纯预览，不占号）。
     * <p>
     * 2026-09-30：加 {@code lineType} —— 派人弹窗要实时显示「这次派下去会拿到什么号」。
     * 前缀规则：工业化线固定 {@code IN}；其余按分类，箱盒贴 {@code QS}、其它 {@code DS}。
     * 流水号取**当天已有的最大号 + 1**，当天没有则为 {@code 01}。
     * <p>
     * 权限从 {@code dev:task:add} 换成 {@code assign:staff} —— 调它的是派人弹窗，
     * 派发人员手里没有 dev:task:add，原来这个接口对他们会 403。
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    @GetMapping("/nextNo")
    public AjaxResult nextNo(String category, String lineType)
    {
        String no = sysDevTaskService.previewNextTaskNo(category, lineType);
        AjaxResult result = AjaxResult.success();
        result.put("taskNo", no);
        return result;
    }

  /** 可选开发人员（派发时的下拉） */
  @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
  @GetMapping("/users")
  public AjaxResult users()
  {
      return AjaxResult.success(sysDevTaskService.listDevelopUsers());
  }

  /**
   * 某条线的**工序定义清单**（S3.5 / 2026-09-22）。
   * <p>
   * 逐工序派人时，前端得先知道这条线有几道工序、哪几道必须带附件。
   * 工序定义写在 {@link DevLineEnum} 里（不在库里），所以这里直接读枚举 ——
   * 与建任务时用的是**同一份定义**，不会出现两边对不上的情况。
   */
  @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
  @GetMapping("/processDefs")
  public AjaxResult processDefs(String lineType, String fileId)
  {
      if (DevLineEnum.of(lineType) == null)
      {
          return AjaxResult.error("未知支线：" + lineType);
      }
      /*
       * 带上 fileId 时，每道工序会多出两个标记（2026-09-30）：
       *   dispatched   —— 已经派过人
       *   dispatchable —— 现在能派（未派过，且前面每道都已完结）
       * 前端据此只显示可派的那一道；判定与后端派发时的校验**同源**，不会两边漂移。
       */
      return AjaxResult.success(sysDevTaskService.listProcessDefs(fileId, lineType));
  }

  /**
   * **本组不再派发**（2026-09-30）：把本组还没派过的支线一次性收口。
   * <p>
   * body：{@code { fileId, groupCode, remark }}。
   * 权限点与派人共用 {@code assign:staff}，Service 里还会按组再判一道。
   */
  @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
  @Log(title = "开发任务", businessType = BusinessType.UPDATE)
  @PostMapping("/closeLines")
  public AjaxResult closeLines(@RequestBody Map<String, Object> body)
  {
      String fileId = str(body.get("fileId"));
      String groupCode = str(body.get("groupCode"));
      String remark = str(body.get("remark"));
      log.info("[DevTaskAPI] >>> 本组不再派发 fileId={} groupCode={}", fileId, groupCode);
      return sysDevTaskService.closeGroupLines(fileId, groupCode, remark);
  }

  /**
   * **管理员专用**：全部任务 / 每个任务的工序 / 数据组工序（2026-09-30）。
   * <p>
   * ⚠ 按用户要求**不挂 @PreAuthorize**（不建权限标识）——
   * 卡口在 Service 里（{@code SecurityUtils.isAdmin()}），非管理员返回 null。
   */
  @GetMapping("/admin/all")
  public AjaxResult allForAdmin()
  {
      log.info("[DevTaskAPI] >>> GET /admin/all（管理员全部任务视图）当前用户：{}",
              com.ruoyi.common.utils.SecurityUtils.getUsername());
      java.util.Map<String, Object> data = sysDevTaskService.listAllForAdmin();
      if (data == null)
      {
          return AjaxResult.error("仅管理员可见");
      }
      return AjaxResult.success(data);
  }

  /**
   * 下载任务的成果附件。
   * <p>
   * 路径兼容两种存法（与 T26 报告汇总同一套处理）：
   * 过程附件存的是 {@code /profile/upload/...} 相对路径，
   * 而 {@code FileUtils.writeBytes} 要物理路径。
   */
  @PreAuthorize("@ss.hasPermi('system:file:task:list')")
  @GetMapping("/attach/{taskId}")
  public void downloadAttach(@PathVariable("taskId") Long taskId, HttpServletResponse response)
  {
      SysDevTask task = sysDevTaskService.getForDownload(taskId);
      if (task == null)
      {
          writeJsonError(response, "任务不存在");
          return;
      }
      if (StringUtils.isEmpty(task.getAttachPath()))
      {
          writeJsonError(response, "该任务没有成果附件");
          return;
      }
      String physical = toPhysicalPath(task.getAttachPath());
      File f = new File(physical);
      if (!f.exists() || !f.isFile())
      {
          log.warn("[DevTaskAPI] 附件物理文件缺失：{}", physical);
          writeJsonError(response, "附件文件已丢失");
          return;
      }
      try
      {
          String name = StringUtils.isNotEmpty(task.getAttachName())
                  ? task.getAttachName() : f.getName();
          com.ruoyi.common.utils.file.FileUtils.setAttachmentResponseHeader(response, name);
          com.ruoyi.common.utils.file.FileUtils.writeBytes(physical, response.getOutputStream());
          log.info("[DevTaskAPI] 已下发任务附件 {} → {}", name, physical);
      }
      catch (Exception e)
      {
          log.error("[DevTaskAPI] 任务附件下载失败：{}", taskId, e);
      }
  }

  /** 附件路径 → 物理路径（与 FileAssignController 同一套处理） */
  private String toPhysicalPath(String path)
  {
      if (StringUtils.isEmpty(path))
      {
          return null;
      }
      if (path.startsWith(com.ruoyi.common.constant.Constants.RESOURCE_PREFIX))
      {
          return RuoYiConfig.getProfile()
                  + path.substring(com.ruoyi.common.constant.Constants.RESOURCE_PREFIX.length());
      }
      return path;
  }

  /** 下载类接口出错时回 JSON */
  private void writeJsonError(HttpServletResponse response, String msg)
  {
      try
      {
          response.setContentType("application/json;charset=utf-8");
          response.getWriter().write("{\"code\":500,\"msg\":\"" + msg + "\",\"data\":null}");
      }
      catch (Exception e)
      {
          log.error("[DevTaskAPI] 写错误响应失败", e);
      }
  }

  /* ================================================================
      S3.5：派发层 → 任务
     ================================================================ */

  /**
   * .**按工序派人并建任务**（S3.5 核心）
   * <p>
   * 请求体：
   * <pre>
   * {
   *   "fileId":   "...",
   *   "assignId": "...",            // 组级派发记录，用作幂等判据
   *   "lineType": "system",         // system / industrial_dev / industrial_test
   *   "items": [
   *     { "processCode": "sys_xxx", "devUserId": 12, "expectFinishTime": "2026-10-01 18:00:00" }
   *   ],
   *   "remark": "可选"
   * }
   * </pre>
   * 每道工序建一个任务，并生成对应工序记录（挂 {@code task_id}）。
   * 同一道工序只能派一次。
   */
  @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
  @Log(title = "开发任务", businessType = BusinessType.UPDATE)
  @PostMapping("/dispatch")
  @SuppressWarnings("unchecked")
  public AjaxResult dispatch(@RequestBody Map<String, Object> body)
  {
      log.info("[DevTaskAPI] >>> 按工序派人：{}", body);
      String fileId = str(body.get("fileId"));
      String assignId = str(body.get("assignId"));
      String lineType = str(body.get("lineType"));
      // 项目类型 / 分类（2026-09-30）：系统线必填，工业化线不用填（编号走 IN）
      String projectType = str(body.get("projectType"));
      String category = str(body.get("category"));
      // 施工单号（2026-09-30）：手工录入、可选，不做校验
      String orderNo = str(body.get("orderNo"));
      String remark = str(body.get("remark"));
      java.util.List<Map<String, Object>> items = new java.util.ArrayList<>();
      Object raw = body.get("items");
      if (raw instanceof java.util.List)
      {
          for (Object o : (java.util.List<Object>) raw)
          {
              if (o instanceof Map)
              {
                  items.add((Map<String, Object>) o);
              }
          }
      }
      return sysDevTaskService.dispatchTasks(fileId, assignId, lineType,
              projectType, category, orderNo, items, remark);
  }

  /** .待派发：已派到本组、还没建过任务的需求 */
  @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
  @GetMapping("/pendingDispatch")
  public AjaxResult pendingDispatch(String groupCode)
  {
      return AjaxResult.success(sysDevTaskService.listPendingDispatch(groupCode));
  }

  /** .待二级验收的任务（状态 30 且工序全部完成）—— 开发组派发组长的「待我验收」 */
  // 2026-09-22：派发人员用 dev:verify 进；**开发组派发组长**手里只有 assign:team
  // （他的活是关任务、不是验工序），所以两个都放行 —— 否则组长的
  // 「待我验收」第二块表永远 403（管理员因 isAdmin 绕过，所以只他看得到）
  @PreAuthorize("@ss.hasPermi('system:file:dev:verify') or @ss.hasPermi('system:file:assign:team')")
  @GetMapping("/pendingUpperVerify")
  public AjaxResult pendingUpperVerify()
  {
      return AjaxResult.success(sysDevTaskService.listPendingUpperVerify());
  }

  /**
   * 临时派单：按关键词搜可派发的需求（S3.5 / 2026-09-22）。
   * <p>
   * 已归档的需求都在候选里 —— 临时派单就是「主动挑一个需求来干」，
   * 所以不像 /pendingDispatch 那样要求「已经派到本组」。
   */
  @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
  @GetMapping("/searchFiles")
  public AjaxResult searchFiles(String keyword)
  {
      return AjaxResult.success(sysDevTaskService.searchDispatchableFiles(keyword));
  }

  /** .更新执行备注（开发人员随时可写） */
  @PreAuthorize("@ss.hasPermi('system:file:dev:finish')")
  @PostMapping("/workerRemark")
  public AjaxResult workerRemark(@RequestBody Map<String, Object> body)
  {
      log.info("[DevTaskAPI] >>> 执行备注：{}", body);
      return sysDevTaskService.updateWorkerRemark(toLong(body.get("taskId")), str(body.get("remark")));
  }

  /**
   * 工序级换人（S3.5 第 2 项 / 2026-09-22）：把某道工序换给另一个人。
   * <p>
   * 只换**这一道**，同任务下其它工序不动 —— 这是「每个工序都可以更换」的落点。
   * 线级换人是另一个接口（T13 那套）。
   */
  @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
  @Log(title = "开发任务", businessType = BusinessType.UPDATE)
  @PostMapping("/reassignProcess")
  public AjaxResult reassignProcess(@RequestBody Map<String, Object> body)
  {
      log.info("[DevTaskAPI] >>> 工序换人：{}", body);
      return sysDevTaskService.reassignProcess(str(body.get("processId")),
              toLong(body.get("devUserId")), str(body.get("remark")));
  }

  /**
   * 我的任务（S3.5 第 2 项 / 2026-09-22）：待完成 / 待验收 / 已完成。
   * <p>
   * 按**工序负责人**筛（不是任务负责人），每个任务带上工序清单，
   * 供前端展开逐工序干活。
   */
  /*
   * S3.5（2026-09-22）：这批接口是给「我的任务」页用的，权限换成**页面实际那一套**。
   * 之前用的是任务台账的 system:dev:task:* —— 开发/派发角色的手里是 system:file:*，
   * 两套不交叉，于是除管理员外人人 403（前端右上角弹「当前操作没有权限」）。
   * 台账页（/list、/{taskId}、/attach）仍用 system:dev:task:list，不动。
   */
  @PreAuthorize("@ss.hasPermi('system:file:task:list')")
  @GetMapping("/myTasks")
  public AjaxResult myTasks(String tab)
  {
      return AjaxResult.success(sysDevTaskService.listMyDevTasks(tab));
  }

  /** 字符串取值（null 安全） */
  private String str(Object o)
  {
      return o == null ? null : String.valueOf(o);
  }

  /* ================================================================
      增删改
      ================================================================ */

    @PreAuthorize("@ss.hasPermi('system:dev:task:add')")
    @Log(title = "开发任务", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody SysDevTask task)
    {
        log.info("[DevTaskAPI] >>> 新增任务：{}", task);
        return sysDevTaskService.insertSysDevTask(task);
    }

    @PreAuthorize("@ss.hasPermi('system:dev:task:edit')")
    @Log(title = "开发任务", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody SysDevTask task)
    {
        log.info("[DevTaskAPI] >>> 修改任务：{}", task);
        return sysDevTaskService.updateSysDevTask(task);
    }

    @PreAuthorize("@ss.hasPermi('system:dev:task:edit')")
    @Log(title = "开发任务", businessType = BusinessType.DELETE)
    @DeleteMapping("/{taskId}")
    public AjaxResult remove(@PathVariable("taskId") Long taskId)
    {
        log.info("[DevTaskAPI] >>> 删除任务 taskId={}", taskId);
        return sysDevTaskService.deleteSysDevTaskById(taskId);
    }

    /* ================================================================
       状态流转
       ================================================================ */

    /**
     * 派发给开发人员（10 待派发 → 20 进行中）。
     * <p>
     * 请求体：{@code { taskId, developUserId, expectFinishTime, remark }}
     */
    @PreAuthorize("@ss.hasPermi('system:dev:task:assign')")
    @Log(title = "开发任务", businessType = BusinessType.UPDATE)
    @PostMapping("/assign")
    public AjaxResult assign(@RequestBody Map<String, Object> body)
    {
        log.info("[DevTaskAPI] >>> 派发任务：{}", body);
        Long taskId = toLong(body.get("taskId"));
        Long developUserId = toLong(body.get("developUserId"));
        Date expect = parseDate(body.get("expectFinishTime"));
        String remark = body.get("remark") == null ? null : String.valueOf(body.get("remark"));
        return sysDevTaskService.assignTask(taskId, developUserId, expect, remark);
    }

    /** 接受任务（开发人员） */
    @PreAuthorize("@ss.hasPermi('system:dev:task:accept')")
    @Log(title = "开发任务", businessType = BusinessType.UPDATE)
    @PostMapping("/accept/{taskId}")
    public AjaxResult accept(@PathVariable("taskId") Long taskId)
    {
        return sysDevTaskService.acceptTask(taskId);
    }

    /**
     * 提交完成（20 进行中 → 30 待结单）。
     * <p>
     * 用 multipart 传，附件可选 —— 需要附件的场景由前端约束，后端不强制。
     */
    @PreAuthorize("@ss.hasPermi('system:dev:task:finish')")
    @Log(title = "开发任务", businessType = BusinessType.UPDATE)
    @PostMapping("/finish")
    public AjaxResult finish(MultipartFile file, Long taskId, String submitRemark)
    {
        log.info("[DevTaskAPI] >>> 提交完成 taskId={} 附件={}", taskId,
                file == null ? "无" : (file.getOriginalFilename() + "/" + file.getSize() + "B"));
        if (taskId == null)
        {
            return AjaxResult.error("任务ID不能为空");
        }
        String attachPath = null;
        String attachName = null;
        if (file != null && !file.isEmpty())
        {
            try
            {
                String uploadDir = RuoYiConfig.getUploadPath() + "/devtask";
                attachPath = FileUploadUtils.upload(uploadDir, file);
                attachName = file.getOriginalFilename();
            }
            catch (Exception e)
            {
                log.error("[DevTaskAPI] 任务附件上传失败：{}", taskId, e);
                return AjaxResult.error("附件上传失败：" + e.getMessage());
            }
        }
        return sysDevTaskService.finishTask(taskId, attachPath, attachName, submitRemark);
    }

    /**
     * 一级验收（底层派发人员）。通过后仍停在 30 待结单，等组长关闭；驳回退回 20。
     * <p>
     * 请求体：{@code { taskId, pass, remark }}
     */
    @PreAuthorize("@ss.hasPermi('system:dev:task:verify')")
    @Log(title = "开发任务", businessType = BusinessType.UPDATE)
    @PostMapping("/verify")
    public AjaxResult verify(@RequestBody Map<String, Object> body)
    {
        log.info("[DevTaskAPI] >>> 一级验收：{}", body);
        Long taskId = toLong(body.get("taskId"));
        Object rawPass = body.get("pass");
        boolean pass = rawPass != null && Boolean.parseBoolean(String.valueOf(rawPass));
        String remark = body.get("remark") == null ? null : String.valueOf(body.get("remark"));
        return sysDevTaskService.verifyTask(taskId, pass, remark);
    }

    /** 组长确认关闭（30 待结单 → 40 已结单） */
    /**
     * S11（2026-09-22）：工业化组「删除重派」—— 撤掉整个任务（含其工序），
     * 该支线随之回到「待派发」。系统线不走这里，用工序级换人。
     * <p>
     * 请求体：{@code { taskId }}
     */
    @PreAuthorize("@ss.hasPermi('system:dev:task:assign')")
    @Log(title = "开发任务", businessType = BusinessType.DELETE)
    @PostMapping("/deleteAndRedispatch")
    public AjaxResult deleteAndRedispatch(@RequestBody Map<String, Object> body)
    {
        log.info("[DevTaskAPI] >>> 删除重派：{}", body);
        String fileId = body.get("fileId") == null ? null : String.valueOf(body.get("fileId"));
        String lineType = body.get("lineType") == null ? null : String.valueOf(body.get("lineType"));
        return sysDevTaskService.deleteAndRedispatch(fileId, lineType);
    }

    /**
     * 关闭 / 完成任务（→ 40 已结单）。
     * <p>
     * 2026-09-29：执行人由各组派发人员接手（权限点随之改）。body 里两个开关：
     * <ul>
     *   <li>{@code finishAll=true} —— **完成**：未完结的工序一并标记为已完成；</li>
     *   <li>{@code force=true} —— **强行关闭**：未完结的工序一并置为已作废。</li>
     * </ul>
     * 两者都不传就是普通关闭（要求工序已全部验收完）。前端会做二次确认。
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    @Log(title = "开发任务", businessType = BusinessType.UPDATE)
    @PostMapping("/close")
    public AjaxResult close(@RequestBody Map<String, Object> body)
    {
        Long taskId = toLong(body.get("taskId"));
        String remark = body.get("remark") == null ? null : String.valueOf(body.get("remark"));
        Object rawForce = body.get("force");
        boolean force = rawForce != null && Boolean.parseBoolean(String.valueOf(rawForce));
        Object rawFinishAll = body.get("finishAll");
        boolean finishAll = rawFinishAll != null && Boolean.parseBoolean(String.valueOf(rawFinishAll));
        log.info("[DevTaskAPI] >>> 关闭/完成任务 taskId={} force={} finishAll={}",
                taskId, force, finishAll);
        return sysDevTaskService.closeTask(taskId, remark, force, finishAll);
    }

    /* ================================================================
       辅助
       ================================================================ */

    private Long toLong(Object o)
    {
        if (o == null || StringUtils.isEmpty(String.valueOf(o)))
        {
            return null;
        }
        try
        {
            return Long.valueOf(String.valueOf(o));
        }
        catch (NumberFormatException e)
        {
            return null;
        }
    }

    /** 解析日期：接受 {@code yyyy-MM-dd} 与 {@code yyyy-MM-dd HH:mm:ss} */
    private Date parseDate(Object o)
    {
        if (o == null || StringUtils.isEmpty(String.valueOf(o)))
        {
            return null;
        }
        String s = String.valueOf(o).trim();
        String[] patterns = { "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd" };
        for (String p : patterns)
        {
            try
            {
                return new SimpleDateFormat(p).parse(s);
            }
            catch (Exception ignored)
            {
                // 试下一种格式
            }
        }
        return null;
    }
}
