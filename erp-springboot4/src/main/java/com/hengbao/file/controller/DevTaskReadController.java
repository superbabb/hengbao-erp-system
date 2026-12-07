package com.hengbao.file.controller;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.PageRequest;
import com.hengbao.common.TableDataInfo;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.DevTaskRow;
import com.hengbao.file.mapper.DevTaskReadMapper;
import com.hengbao.file.service.DevTaskReadService;
import com.hengbao.file.service.DevTaskReadService.ProcessScope;
import com.hengbao.file.service.DevTaskReadService.TaskFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

/**
 * 提供开发任务列表、查询详情、派发候选和工序查询。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/file")
public class DevTaskReadController {
    private final DevTaskReadService service;
    private final DevTaskReadMapper mapper;

    /**
     * 初始化开发任务查询接口依赖。
     * @param service 开发任务查询服务
     * @param mapper 开发任务查询 Mapper
     */
    public DevTaskReadController(DevTaskReadService service, DevTaskReadMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    /**
     * 分页查询可见开发任务。
     * @param statusIn 可选的任务状态列表
     * @param user 当前认证用户
     * @param request 分页参数
     * @return 任务分页行和总数
     */
    @GetMapping("/devtask/list")
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    public TableDataInfo<DevTaskRow> list(@RequestParam(required = false) List<String> statusIn,
                                          @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        var account = user.account();
        return PageRequest.from(request).query(Set.of(),
                () -> mapper.visibleTasks(account.getUserId(), account.isAdmin(), service.groups(user), statusIn));
    }

    /**
     * 查询本人的任务及工序。
     * @param tab 任务状态页签
     * @param user 当前认证用户
     * @return 个人任务列表
     */
    @GetMapping("/devtask/myTasks")
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    public AjaxResult mine(@RequestParam(required = false) String tab, @AuthenticationPrincipal CurrentUser user) {
        return AjaxResult.success(service.mine(tab, user));
    }

    /**
     * 查询本人及所属自助组工序。
     * @param status 可选工序状态
     * @param user 当前认证用户
     * @return 当前账号可办理的工序
     */
    @GetMapping("/req/myTasks")
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    public AjaxResult myProcesses(@RequestParam(required = false) String status, @AuthenticationPrincipal CurrentUser user) {
        return AjaxResult.success(service.myProcesses(status, user));
    }

    /**
     * 查询已收取或待收取的数据组工序。
     * @param done 是否查询已收取
     * @return 数据组接收记录
     */
    @GetMapping("/req/data/list")
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    public AjaxResult data(@RequestParam(defaultValue = "0") String done) {
        return AjaxResult.success(mapper.dataLines("0".equals(done) ? "0" : "1"));
    }

    /**
     * 查询派发人员的待办及可管理组。
     * @param user 当前认证用户
     * @return 派发人员待办
     */
    @GetMapping("/req/dispatcher/tasks")
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    public AjaxResult dispatcher(@AuthenticationPrincipal CurrentUser user) {
        return AjaxResult.success(service.dispatcher(user));
    }

    /**
     * 查询管辖组待分派的需求和发布组合。
     * @param groupCode 可选的组编码
     * @param user 当前认证用户
     * @return 待派发候选
     */
    @GetMapping("/devtask/pendingDispatch")
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    public AjaxResult pending(@RequestParam(required = false) String groupCode, @AuthenticationPrincipal CurrentUser user) {
        return AjaxResult.success(service.pending(groupCode, user));
    }

    /**
     * 查询本人负责组的待验收任务。
     * @param user 当前认证用户
     * @return 待验收任务
     */
    @GetMapping("/devtask/pendingUpperVerify")
    @PreAuthorize("@ss.hasPermi('system:file:dev:verify') or @ss.hasPermi('system:file:assign:team')")
    public AjaxResult verify(@AuthenticationPrincipal CurrentUser user) {
        return AjaxResult.success(service.verify(user));
    }

    /**
     * 分页查询管理视图中有权查看的任务。
     * @param user 当前认证用户
     * @param pageNum 页码
     * @param pageSize 页大小
     * @param keyword 任务搜索词
     * @param groupCodes 组筛选
     * @param categories 分类筛选
     * @param developUserId 当前开发人员 ID
     * @param finishBegin 完成日期起点
     * @param finishEnd 完成日期终点
     * @param sortBy 排序模式
     * @return 管理视图任务和分页信息
     */
    @GetMapping("/devtask/admin/all")
    public AjaxResult all(@AuthenticationPrincipal CurrentUser user,
                          @RequestParam(defaultValue = "1") int pageNum, @RequestParam(defaultValue = "25") int pageSize,
                          @RequestParam(required = false) String keyword, @RequestParam(required = false) List<String> groupCodes,
                          @RequestParam(required = false) List<String> categories, @RequestParam(required = false) Long developUserId,
                          @RequestParam(required = false) String finishBegin, @RequestParam(required = false) String finishEnd,
                          @RequestParam(required = false) String sortBy) {
        return AjaxResult.success(service.all(user, new TaskFilter(pageNum, pageSize, keyword, groupCodes, categories,
                developUserId, finishBegin, finishEnd, sortBy)));
    }

    /**
     * 查询用于临时派单的需求候选。
     * @param keyword 搜索关键词
     * @param groupCode 可选的派发组
     * @param user 当前认证用户
     * @return 可以参与派发的需求列表
     */
    @GetMapping("/devtask/searchFiles")
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    public AjaxResult search(@RequestParam(required = false) String keyword, @RequestParam(required = false) String groupCode,
                             @AuthenticationPrincipal CurrentUser user) {
        return AjaxResult.success(service.search(keyword, groupCode, user));
    }

    /**
     * 查询同项目的其他归档需求。
     * @param projectId 项目 ID
     * @param excludeFileId 已选择的需求 ID
     * @return 同项目候选需求
     */
    @GetMapping({"/devtask/searchArchivedByProject", "/devtask/process/searchArchivedByProject"})
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    public AjaxResult archived(@RequestParam(required = false) String projectId,
                               @RequestParam(required = false) String excludeFileId) {
        return AjaxResult.success(StringUtils.hasText(projectId) ? mapper.archived(projectId, excludeFileId) : List.of());
    }

    /**
     * 查询任务仍可添加的归档需求。
     * @param taskId 任务 ID
     * @param keyword 搜索关键词
     * @param user 当前认证用户
     * @return 可挂接文件列表
     */
    @GetMapping("/devtask/searchAttachable/{taskId}")
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    public AjaxResult attachable(@PathVariable long taskId, @RequestParam(required = false) String keyword,
                                 @AuthenticationPrincipal CurrentUser user) {
        return AjaxResult.success(service.attachable(taskId, keyword, user));
    }

    /**
     * 查询派发页需求条目的预填内容。
     * @param fileId 需求 ID
     * @param lineType 工序线编码
     * @return 需求条目和数据来源
     */
    @GetMapping("/devtask/reqItems")
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    public AjaxResult requirements(@RequestParam(required = false) String fileId,
                                   @RequestParam(required = false) String lineType) {
        return service.requirements(fileId, lineType);
    }

    /**
     * 预览新建工序任务的编号。
     * @param category 任务分类
     * @param lineType 工序线编码
     * @return 预览任务编号
     */
    @GetMapping("/devtask/nextNo")
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    public AjaxResult nextNo(@RequestParam(required = false) String category, @RequestParam(required = false) String lineType) {
        return AjaxResult.success().with("taskNo", service.nextNumber(category, lineType));
    }

    /**
     * 查询本轮工序定义和派发状态。
     * @param lineType 工序线编码
     * @param fileId 可选的需求 ID
     * @param taskId 可选的任务 ID
     * @param comboId 可选的组合 ID
     * @param assignId 可选的派发 ID
     * @param paramId 可选的工业化参数单 ID
     * @param user 当前认证用户
     * @return 工序列表及已派发、已完成状态
     */
    @GetMapping("/devtask/processDefs")
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    public AjaxResult processDefinitions(@RequestParam(required = false) String lineType,
                                         @RequestParam(required = false) String fileId,
                                         @RequestParam(required = false) Long taskId,
                                         @RequestParam(required = false) String comboId,
                                         @RequestParam(required = false) String assignId,
                                         @RequestParam(required = false) String paramId,
                                         @AuthenticationPrincipal CurrentUser user) {
        return AjaxResult.success(service.processDefinitions(new ProcessScope(lineType, taskId, fileId, comboId, assignId, paramId), user));
    }

    /**
     * 查询任务详情、关联需求和工序。
     * @param taskId 任务 ID
     * @param user 当前认证用户
     * @return 任务详情
     */
    @GetMapping("/devtask/taskFiles/{taskId}")
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    public AjaxResult details(@PathVariable long taskId, @AuthenticationPrincipal CurrentUser user) {
        return AjaxResult.success(service.details(taskId, user));
    }

    /**
     * 查询任务的编辑日志。
     * @param taskId 任务 ID
     * @param user 当前认证用户
     * @return 任务变更记录
     */
    @GetMapping("/devtask/changeLogs/{taskId}")
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    public AjaxResult changes(@PathVariable long taskId, @AuthenticationPrincipal CurrentUser user) {
        return AjaxResult.success(service.history(taskId, user, false));
    }

    /**
     * 查询返工前归档的工序记录。
     * @param taskId 任务 ID
     * @param user 当前认证用户
     * @return 历史工序记录
     */
    @GetMapping("/devtask/processHistory/{taskId}")
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    public AjaxResult history(@PathVariable long taskId, @AuthenticationPrincipal CurrentUser user) {
        return AjaxResult.success(service.history(taskId, user, true));
    }

    /**
     * 查询指定需求的工序。
     * @param fileId 需求 ID
     * @return 工序记录
     */
    @GetMapping("/req/process/list/{fileId}")
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    public AjaxResult fileProcesses(@PathVariable String fileId) {
        return AjaxResult.success(mapper.fileProcesses(fileId));
    }
}
