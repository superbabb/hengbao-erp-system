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

import javax.servlet.http.HttpServletResponse;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 开发任务台账 Controller
 */
@RestController
@RequestMapping("/system/file/devtask")
public class SysDevTaskController extends BaseController
{
    private static final Logger log = LoggerFactory.getLogger(SysDevTaskController.class);

    @Autowired
    private ISysDevTaskService sysDevTaskService;

    @Autowired
    private com.ruoyi.file.service.IFileAssignService fileAssignService;

    /* ================================================================
       查询
       ================================================================ */

    /** 任务列表（分页；按期望完成时间升序、空值最后） */
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysDevTask query)
    {
        startPage();
        return getDataTable(sysDevTaskService.selectSysDevTaskList(query));
    }

    /**
     * 预演下一个任务编号。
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

  /**
   * 某条线的工序定义清单
   */
  @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
  @GetMapping("/processDefs")
  public AjaxResult processDefs(String lineType, String fileId, Long taskId, String comboId, String assignId,
                                String paramId)
  {
      if (DevLineEnum.of(lineType) == null)
      {
          return AjaxResult.error("未知支线：" + lineType);
      }
      return AjaxResult.success(sysDevTaskService.listProcessDefs(fileId, lineType, taskId, comboId, assignId, paramId));
  }

  /**
   * 开发需求列表预填（逐工序派发页的编辑器）。
   * <p>
   * {@code data} 仍是字符串数组（不改前端解析）；
   * 顶层额外带 {@code source}，取值 task / file / project / none，
   * 前端据此在走了项目级兼底时提示“本表未录入”。
   */
  @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
  @GetMapping("/reqItems")
  public AjaxResult reqItems(String fileId, String lineType)
  {
      Map<String, Object> detail = sysDevTaskService.prefillRequirementDetail(fileId, lineType);
      AjaxResult result = AjaxResult.success(detail.get("items"));
      result.put("source", detail.get("source"));
      return result;
  }

  /**
   * 全部任务（分页） / 每个任务的工序 / 数据组工序。
   * <p>
   * 管理员看全部；系统组 / 工业化组的派发人员只看本组线路（组范围由服务端按角色圈定）。
   */
  @GetMapping("/admin/all")
  public AjaxResult allForAdmin(@RequestParam(value = "pageNum", required = false) Integer pageNum,
                                @RequestParam(value = "pageSize", required = false) Integer pageSize,
                                @RequestParam(value = "keyword", required = false) String keyword,
                                @RequestParam(value = "groupCodes", required = false) java.util.List<String> groupCodes,
                                @RequestParam(value = "categories", required = false) String categories,
                                @RequestParam(value = "developUserId", required = false) String developUserId,
                                @RequestParam(value = "finishBegin", required = false) String finishBegin,
                                @RequestParam(value = "finishEnd", required = false) String finishEnd,
                                @RequestParam(value = "sortBy", required = false) String sortBy)
  {
      java.util.Map<String, Object> filters = new java.util.LinkedHashMap<>();
      filters.put("categories", categories);
      filters.put("developUserId", developUserId);
      filters.put("finishBegin", finishBegin);
      filters.put("finishEnd", finishEnd);
      filters.put("sortBy", sortBy);

      long begin = System.currentTimeMillis();
      Map<String, Object> data = sysDevTaskService.listAllForAdmin(pageNum, pageSize, keyword, groupCodes, filters);
      long cost = System.currentTimeMillis() - begin;
      if (data == null)
      {
          log.warn("[DevTaskAPI] GET /admin/all 被拒（无任务视图权限）用户={} 耗时={}ms",
                  com.ruoyi.common.utils.SecurityUtils.getUsername(), cost);
          return AjaxResult.error("无权查看任务视图（仅管理员与本组派发人员）");
      }
      // 一次请求只留一条日志：带上范围、结果和耗时，排查时不必再拼两条看
      log.info("[DevTaskAPI] GET /admin/all 用户={} 页={} 每页={} 关键字=[{}] 组={} 筛选={} 总条数={} 耗时={}ms",
              com.ruoyi.common.utils.SecurityUtils.getUsername(), pageNum, pageSize,
              keyword == null ? "" : keyword, groupCodes, filters, data.get("total"), cost);
      return AjaxResult.success(data);
  }

  /**
   * 下载任务的成果附件。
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
      派发层 → 任务
     ================================================================ */

  /**
   * 按工序派人并建任务。
   * <p>
   * 请求体：{@code {fileId, assignId, lineType, items[], remark}}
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
      // 项目类型 / 分类：系统线必填，工业化线不用填（编号走 IN）
      String projectType = str(body.get("projectType"));
      String category = str(body.get("category"));
      // 施工单号：手工录入、可选，不做校验
      String orderNo = str(body.get("orderNo"));
      // 项目名称：系统线派发时传入，其他线为 null
      String projectName = str(body.get("projectName"));
      String remark = str(body.get("remark"));
      // 无需求表补派：指定要追加工序的目标任务；有表任务不传
      Long taskId = longVal(body.get("taskId"));
      // 系统线可一次派发项目下多张表，经 fileIds 传入；其余线不传。
      java.util.List<String> fileIds = new java.util.ArrayList<>();
      Object rawIds = body.get("fileIds");
      if (rawIds instanceof java.util.List)
      {
          for (Object o : (java.util.List<Object>) rawIds)
          {
              if (o != null && !"".equals(String.valueOf(o)))
              {
                  fileIds.add(String.valueOf(o));
              }
          }
      }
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
      /*
       * 开发需求列表：无需求表建任务、或临时派单补写时由派发人员填写。
       * 为 null 表示本次未提交，不动任务级已有条目；空列表表示清空。
       */
      java.util.List<String> requirements = null;
      Object rawReq = body.get("requirements");
      if (rawReq instanceof java.util.List)
      {
          requirements = new java.util.ArrayList<>();
          for (Object o : (java.util.List<Object>) rawReq)
          {
              if (o != null)
              {
                  requirements.add(String.valueOf(o));
              }
          }
      }
      /*
       * 组合 ID：工业化组从待派发页派工序时传，任务挂到组合上，
       * 防重与结单都按组合而不是按表。
       */
      String comboId = body.get("comboId") == null ? null : String.valueOf(body.get("comboId"));
      /* 工业化单 ID：工业化组从派发页建单后带入，任务与单绑定 */
      String paramId = body.get("paramId") == null ? null : String.valueOf(body.get("paramId"));
      return sysDevTaskService.dispatchTasks(fileId, assignId, lineType,
              projectType, category, orderNo, projectName,
              fileIds, items, remark, requirements, taskId, comboId, paramId);
  }

  /** 请求体里的数字字段：支持 number 与数字字符串，空值返回 null */
  private Long longVal(Object v)
  {
      if (v == null)
      {
          return null;
      }
      if (v instanceof Number)
      {
          return ((Number) v).longValue();
      }
      String s = String.valueOf(v).trim();
      if (s.isEmpty())
      {
          return null;
      }
      try
      {
          return Long.valueOf(s);
      }
      catch (NumberFormatException e)
      {
          return null;
      }
  }

  /** 待派发：已派到本组、还没建过任务的需求 */
  @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
  @GetMapping("/pendingDispatch")
  public AjaxResult pendingDispatch(String groupCode)
  {
      return AjaxResult.success(sysDevTaskService.listPendingDispatch(groupCode));
  }

  /** 待二级验收的任务（状态 30 且工序全部完成）—— 开发组派发组长的「待我验收」 */
  @PreAuthorize("@ss.hasPermi('system:file:dev:verify') or @ss.hasPermi('system:file:assign:team')")
  @GetMapping("/pendingUpperVerify")
  public AjaxResult pendingUpperVerify()
  {
      return AjaxResult.success(sysDevTaskService.listPendingUpperVerify());
  }

  /**
   * 临时派单：按关键词搜可派发的需求
   */
  @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
  @GetMapping("/searchFiles")
  public AjaxResult searchFiles(String keyword, String groupCode)
  {
      return AjaxResult.success(sysDevTaskService.searchDispatchableFiles(keyword, groupCode));
  }

  /**
   * 编辑任务：保存基本信息、增减需求表、重算编号。
   */
  @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
  @Log(title = "开发任务", businessType = BusinessType.UPDATE)
  @PostMapping("/updateInfo")
  public AjaxResult updateInfo(@RequestBody Map<String, Object> body)
  {
      log.info("[DevTaskAPI] >>> 编辑任务：{}", body);
      return sysDevTaskService.updateTaskInfo(body);
  }

  /**
   * 编辑任务：「添加需求表」候选。
   */
  @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
  @GetMapping("/searchAttachable/{taskId}")
  public AjaxResult searchAttachable(@PathVariable("taskId") Long taskId, String keyword)
  {
      return AjaxResult.success(sysDevTaskService.searchAttachableFiles(taskId, keyword));
  }

  /**
   * 某任务的编辑变更记录（详情页「修改记录」用）。
   */
  @PreAuthorize("@ss.hasPermi('system:file:task:list')")
  @GetMapping("/changeLogs/{taskId}")
  public AjaxResult changeLogs(@PathVariable("taskId") Long taskId)
  {
      return AjaxResult.success(sysDevTaskService.listChangeLogs(taskId));
  }

  /**
   * 临时派单多选：同项目下的其他已归档需求表。
   */
  @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
  @GetMapping("/searchArchivedByProject")
  public AjaxResult searchArchivedByProject(String projectId, String excludeFileId)
  {
      return AjaxResult.success(sysDevTaskService.searchArchivedByProject(projectId, excludeFileId));
  }

  /**
   * 把某道工序换给另一个人。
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
   * 任务休眠：检测表开发完成后不能继续派时先停手。
   */
  @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
  @Log(title = "开发任务", businessType = BusinessType.UPDATE)
  @PostMapping("/{taskId}/sleep")
  public AjaxResult sleepTask(@PathVariable("taskId") Long taskId)
  {
      log.info("[DevTaskAPI] >>> 任务休眠：taskId={}", taskId);
      return sysDevTaskService.sleepTask(taskId);
  }

  /**
   * 任务重启：回到可继续派发的状态。
   */
  @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
  @Log(title = "开发任务", businessType = BusinessType.UPDATE)
  @PostMapping("/{taskId}/wake")
  public AjaxResult wakeTask(@PathVariable("taskId") Long taskId)
  {
      log.info("[DevTaskAPI] >>> 任务重启：taskId={}", taskId);
      return sysDevTaskService.wakeTask(taskId);
  }

  /**
   * 休眠中的任务：待重启页列表。
   */
  @PreAuthorize("@ss.hasPermi('system:file:task:list')")
  @GetMapping("/sleeping")
  public AjaxResult sleepingTasks(String keyword)
  {
      return AjaxResult.success(sysDevTaskService.listSleepingTasks(StringUtils.trim(keyword)));
  }

  /**
   * 我的任务：待完成 / 待验收 / 已完成。
   */
  @PreAuthorize("@ss.hasPermi('system:file:task:list')")
  @GetMapping("/myTasks")
  public AjaxResult myTasks(String tab)
  {
      return AjaxResult.success(sysDevTaskService.listMyDevTasks(tab));
  }

  /**
   * 某任务关联的需求表清单（「我的任务」的「详情」弹窗）。
   * 系统线任务额外回传项目名，供前端展示「项目 → 需求表」。
   */
  @PreAuthorize("@ss.hasPermi('system:file:task:list')")
  @GetMapping("/taskFiles/{taskId}")
  public AjaxResult taskFiles(@PathVariable("taskId") Long taskId)
  {
      Map<String, Object> data = sysDevTaskService.taskFilesOf(taskId);
      if (data == null)
      {
          return AjaxResult.error("任务不存在");
      }
      return AjaxResult.success(data);
  }

  /** 字符串取值（null 安全） */
  private String str(Object o)
  {
      return o == null ? null : String.valueOf(o);
  }

    /**
     * 某任务的历史工序（返工前各轮）。
     * <p>
     * 返工不再就地归零，而是把旧行整行搬进 {@code sys_file_dev_process_hist}，
     * 主表删除。本接口供任务详情页的「历史轮次」区展示，
     * 同时让上一轮的附件仍可下载（按 processId 走 /req/report/attach 的 fallback）。
     * <p>
     * 返回按 {@code reworkRound asc, seqNo asc} 排序的列表；从未返工返回空数组。
     */
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    @GetMapping("/processHistory/{taskId}")
    public AjaxResult processHistory(@PathVariable("taskId") Long taskId)
    {
        log.info("[DevTaskAPI] >>> GET /processHistory/{}（历史工序）", taskId);
        return AjaxResult.success(fileAssignService.listProcessHistory(taskId));
    }

    /* ================================================================
       状态流转
       ================================================================ */

    /**
     * 工业化组「删除重派」：撤掉整个任务（含其工序），该支线回到「待派发」。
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
     * 关闭任务的能力已移除（一项目多任务后不再需要「整个项目停工」这个动作）。
     * <p>
     * 任务的结单只有一个途径：该支线在每张关联表上的每道工序都验收通过时，
     * 由 {@code FileAssignServiceImpl} 自动置为 40；需求随即自动收口。
     * 强行关闭曾把未完成工序置为作废、并误把需求推成已完成，故一并删除。
     */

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
}
