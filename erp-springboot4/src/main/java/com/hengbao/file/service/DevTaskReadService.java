package com.hengbao.file.service;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.exception.ServiceException;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.DevProcessRow;
import com.hengbao.file.domain.DevTaskRow;
import com.hengbao.file.domain.DispatchCandidate;
import com.hengbao.file.mapper.DevTaskReadMapper;
import com.hengbao.file.mapper.DevTaskReadMapper.AdminQuery;
import com.hengbao.file.mapper.FileEntryMapper;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.jdbc.support.JdbcUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.PatternMatchUtils;
import org.springframework.util.StringUtils;

/**
 * 汇总开发任务、派发待办、工序和历史记录。
 * @author pigzhu
 */
@Service
public class DevTaskReadService {
    private static final List<String> GROUPS = List.of("system", "industrial", "data");
    private static final int PROCESS_BATCH = 1000;
    private static final Set<String> COMPLETED = Set.of("2", "9");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.of("Asia/Shanghai"));
    private final DevTaskReadMapper mapper;
    private final FileEntryMapper entries;

    /**
     * 初始化开发任务查询依赖。
     * @param mapper 开发任务 Mapper
     * @param entries 需求文件 Mapper
     */
    public DevTaskReadService(DevTaskReadMapper mapper, FileEntryMapper entries) {
        this.mapper = mapper;
        this.entries = entries;
    }

    /**
     * 查询当前开发人员的任务和工序。
     * @param tab 任务页签
     * @param user 当前认证用户
     * @return 符合个人范围的任务
     */
    public List<DevTaskRow> mine(String tab, CurrentUser user) {
        String processStatus = "0".equals(tab) || "1".equals(tab) ? tab : null;
        String taskStatus = processStatus != null ? "20" : "2".equals(tab) ? "40" : null;
        return attachProcesses(mapper.mine(user.account().getUserId(), processStatus, taskStatus));
    }

    /**
     * 查询本人负责组的待验收开发任务。
     * @param user 当前认证用户
     * @return 待验收任务及其工序
     */
    public List<DevTaskRow> verify(CurrentUser user) {
        var groups = groups(user).stream().filter(group -> !"data".equals(group)).toList();
        return groups.isEmpty() ? List.of() : attachProcesses(mapper.upperVerify(groups));
    }

    /**
     * 查询个人及所属自助组的工序。
     * @param status 可选状态筛选
     * @param user 当前认证用户
     * @return 当前用户可办理的工序
     */
    public List<DevProcessRow> myProcesses(String status, CurrentUser user) {
        var memberGroups = GROUPS.stream().filter(group -> user.account().isAdmin() || user.roles().stream()
                .anyMatch(role -> PatternMatchUtils.simpleMatch(role, group))).toList();
        return mapper.myProcesses(user.account().getUserId(), status, memberGroups);
    }

    /**
     * 查询可负责组的待派发需求及组合。
     * @param requested 可指定目标组
     * @param user 当前认证用户
     * @return 待派发候选
     */
    public List<DispatchCandidate> pending(String requested, CurrentUser user) {
        return groups(user).stream().filter(group -> !StringUtils.hasText(requested) || group.equals(requested))
                .flatMap(group -> mapper.pending(group).stream()).toList();
    }

    /**
     * 查询派发人员的待派人、换人和返工候选。
     * @param user 当前认证用户
     * @return 按业务分区组织的派发视图数据
     */
    public Map<String, Object> dispatcher(CurrentUser user) {
        var groups = groups(user).stream().filter(group -> !"data".equals(group)).toList();
        List<DispatchCandidate> reassignable = new ArrayList<>();
        var system = groups.contains("system") ? mapper.reworkSystem("system") : List.<DispatchCandidate>of();
        var industrial = groups.contains("industrial") ? mapper.reworkIndustrial("industrial") : List.<DispatchCandidate>of();
        if (groups.contains("system")) {
            reassignable.addAll(mapper.reassignSystem("system"));
        }
        if (groups.contains("industrial")) {
            var items = mapper.reassignProcesses(List.of("industrial_dev"));
            items.forEach(row -> row.setGroupCode("industrial"));
            reassignable.addAll(items);
        }
        return Map.of("pendingAssign", groups.stream().flatMap(group -> mapper.pendingStaff(group).stream()).toList(),
                "pendingSubAssign", List.of(), "reassignable", reassignable, "reworkableSystem", system,
                "reworkableIndustrial", industrial, "reworkable", Stream.concat(system.stream(), industrial.stream()).toList(),
                "myGroups", groups.stream().map(group -> Map.of("groupCode", group,
                        "groupLabel", "system".equals(group) ? "系统组" : "工业化组")).toList());
    }

    /**
     * 查询当前账号能查看的全部任务页。
     * @param user 当前认证用户
     * @param filter 筛选与翻页参数
     * @return 任务页、总数及数据组工序
     */
    public Map<String, Object> all(CurrentUser user, TaskFilter filter) {
        var allowed = groups(user);
        if (allowed.isEmpty()) {
            throw new ServiceException("无权查看任务视图");
        }
        var scope = filter.groups() == null || filter.groups().isEmpty() ? allowed
                : allowed.stream().filter(filter.groups()::contains).toList();
        int page = Math.max(1, filter.page());
        int size = Math.clamp(filter.size(), 1, 100);
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("groupCodes", user.account().isAdmin() && scope.equals(GROUPS) ? List.of() : scope);
        parameters.put("keyword", filter.keyword());
        parameters.put("categories", filter.categories());
        parameters.put("developUserId", filter.developUserId());
        parameters.put("finishBegin", filter.finishBegin());
        parameters.put("finishEnd", filter.finishEnd());
        parameters.put("sortBy", filter.sortBy());
        parameters.put("limit", size);
        parameters.put("offset", (page - 1L) * size);
        var query = new AdminQuery(parameters);
        var tasks = scope.isEmpty() ? List.<DevTaskRow>of() : attachProcesses(mapper.page(query));
        long total = scope.isEmpty() ? 0 : mapper.count(query);
        return Map.of("tasks", tasks, "total", total, "pageNum", page, "pageSize", size,
                "hasMore", (long) page * size < total,
                "dataProcesses", page == 1 && scope.contains("data") ? mapper.dataProcesses() : List.of());
    }

    /**
     * 查询可访问的任务资料、需求及工序。
     * @param taskId 任务 ID
     * @param user 当前认证用户
     * @return 任务详情
     */
    public DevTaskRow details(long taskId, CurrentUser user) {
        var task = requireTask(taskId, user);
        task.setFiles(mapper.taskFiles(taskId));
        if (!"system".equals(task.getLineType())) {
            task.setProjectName(null);
        }
        return task;
    }

    /**
     * 校验任务在当前用户的查看范围内。
     * @param taskId 任务 ID
     * @param user 当前认证用户
     * @return 含工序的任务
     */
    public DevTaskRow requireTask(long taskId, CurrentUser user) {
        var task = mapper.task(taskId);
        if (task == null || (task.getDelFlag() != null && !"0".equals(task.getDelFlag()))) {
            throw new ServiceException("任务不存在");
        }
        var processes = mapper.taskProcesses(taskId);
        Long id = user.account().getUserId();
        if (!user.account().isAdmin() && !GroupDispatchService.manages(user, task.getGroupCode())
                && !id.equals(task.getDevelopUserId()) && processes.stream().noneMatch(process -> id.equals(process.getDevUserId()))) {
            throw new ServiceException("无权查看该任务");
        }
        task.setProcesses(processes);
        return task;
    }

    /**
     * 查询可访问任务的变更记录。
     * @param taskId 任务 ID
     * @param user 当前认证用户
     * @param process 是否读取历史工序
     * @return 历次修改日志
     */
    public List<Map<String, Object>> history(long taskId, CurrentUser user, boolean process) {
        requireTask(taskId, user);
        return (process ? mapper.history(taskId) : mapper.changes(taskId)).stream().map(this::historyFields).toList();
    }

    /**
     * 查询可挂接到当前任务的归档需求。
     * @param taskId 任务 ID
     * @param keyword 可选关键字
     * @param user 当前认证用户
     * @return 可用需求候选
     */
    public List<DispatchCandidate> attachable(long taskId, String keyword, CurrentUser user) {
        var task = requireTask(taskId, user);
        if (!GroupDispatchService.manages(user, task.getGroupCode())) {
            throw new ServiceException("无权操作该组任务");
        }
        return mapper.attachable(taskId, task.getLineType(), keyword);
    }

    /**
     * 按派发组权限查询可单独派发的需求。
     * @param keyword 可选关键字
     * @param group 可选的组范围
     * @param user 当前认证用户
     * @return 需求候选
     */
    public List<DispatchCandidate> search(String keyword, String group, CurrentUser user) {
        if (StringUtils.hasText(group) && !GroupDispatchService.manages(user, group)) {
            return List.of();
        }
        return mapper.search(keyword, group);
    }

    /**
     * 按任务、文件和项目的顺序加载开发需求条目。
     * @param fileId 需求 ID
     * @param lineType 任务支线
     * @return 需求条目及其来源
     */
    public AjaxResult requirements(String fileId, String lineType) {
        if (StringUtils.hasText(fileId)) {
            Long taskId = StringUtils.hasText(lineType) ? mapper.openTask(fileId, lineType) : null;
            var task = taskId == null ? List.<String>of() : mapper.taskRequirements(taskId);
            if (!task.isEmpty()) {
                return AjaxResult.success(task).with("source", "task");
            }
            var file = mapper.fileRequirements(fileId);
            if (!file.isEmpty()) {
                return AjaxResult.success(file).with("source", "file");
            }
            var row = entries.selectById(fileId);
            if (row != null && StringUtils.hasText(row.getProjectId())) {
                var project = mapper.projectRequirements(row.getProjectId()).stream().distinct().toList();
                if (!project.isEmpty()) {
                    return AjaxResult.success(project).with("source", "project");
                }
            }
        }
        return AjaxResult.success(List.of()).with("source", "none");
    }

    /**
     * 预览按支线、分类和日期生成的任务编号。
     * @param category 项目分类
     * @param lineType 任务支线
     * @return 任务编号
     */
    public String nextNumber(String category, String lineType) {
        String head = ("industrial_dev".equals(lineType) ? "IN" : "BOXLABEL".equals(category) ? "QS" : "DS")
                + LocalDate.now(ZoneId.of("Asia/Shanghai")).format(DateTimeFormatter.ofPattern("yyMMdd")) + "-";
        return head + String.format(Locale.ROOT, "%02d", mapper.maxTaskSequence(head) + 1);
    }

    /**
     * 查询工序模板及当前派发轮次的完成情况。
     * @param scope 工序及派发来源参数
     * @param user 当前认证用户
     * @return 可参与派发的工序定义和状态
     */
    public List<Map<String, Object>> processDefinitions(ProcessScope scope, CurrentUser user) {
        String line = scope.line();
        String group = "industrial_dev".equals(line) ? "industrial" : line;
        if (!GroupDispatchService.manages(user, group)) {
            return List.of();
        }
        String fileId = scope.fileId();
        String comboId = scope.comboId();
        String assignId = scope.assignId();
        DevTaskRow selected = scope.taskId() == null
                ? fileId == null && comboId == null ? null : mapper.latestTask(line, fileId, comboId, assignId)
                : requireTask(scope.taskId(), user);
        if (selected != null && !line.equals(selected.getLineType())) {
            return List.of();
        }
        boolean newRound = scope.taskId() == null && selected != null && "40".equals(selected.getTaskStatus());
        List<DevProcessRow> processes = selected == null
                ? fileId != null && comboId == null && assignId == null ? mapper.fileProcesses(fileId) : List.of()
                : newRound ? List.of() : mapper.taskProcesses(selected.getTaskId());
        var byCode = processes.stream().filter(p -> line.equals(p.getLineType()) && p.getProcessCode() != null)
                .collect(Collectors.groupingBy(DevProcessRow::getProcessCode));
        String type = "industrial_dev".equals(line)
                ? scope.paramId() != null ? mapper.paramDataType(scope.paramId())
                    : selected == null ? null : mapper.taskDataType(selected.getTaskId())
                : null;
        List<Map<String, Object>> result = new ArrayList<>();
        boolean predecessorsDone = true;
        for (Step definition : steps(line, "正式数据".equals(type))) {
            var records = byCode.getOrDefault(definition.code(), List.of());
            boolean dispatched = records.stream().anyMatch(row -> !"9".equals(row.getStatus())
                    || !Objects.toString(row.getDevRemark(), "").startsWith("【不适用】"));
            boolean finished = records.stream().anyMatch(DevTaskReadService::complete);
            var record = records.isEmpty() ? null : records.getLast();
            Map<String, Object> value = new LinkedHashMap<>();
            value.put("processCode", definition.code());
            value.put("processName", definition.name());
            value.put("needAttach", definition.attachment() ? "1" : "0");
            value.put("dispatched", dispatched);
            value.put("finished", finished);
            value.put("dispatchable", !dispatched && (predecessorsDone || fileId == null && scope.taskId() == null));
            value.put("previousRoundClosed", newRound);
            value.put("processId", record == null ? null : record.getProcessId());
            value.put("seqNo", record == null ? null : record.getSeqNo());
            value.put("status", record == null ? null : record.getStatus());
            value.put("devUserName", record == null ? null : record.getDevUserName());
            value.put("devUserNickName", record == null ? null : record.getDevUserNickName());
            value.put("devFinishTime", record == null ? null : timestamp(record.getDevFinishTime()));
            value.put("devRemark", record == null ? null : record.getDevRemark());
            result.add(value);
            predecessorsDone &= finished;
        }
        return result;
    }

    /**
     * 列出当前用户可管理的业务组。
     * @param user 当前认证用户
     * @return 有派发权限的组编码
     */
    public List<String> groups(CurrentUser user) {
        return GROUPS.stream().filter(group -> GroupDispatchService.manages(user, group)).toList();
    }

    /**
     * 批量装配任务工序与支线完结状态。
     * @param tasks 任务记录
     * @return 带工序的任务
     */
    private List<DevTaskRow> attachProcesses(List<DevTaskRow> tasks) {
        List<Long> ids = tasks.stream().map(DevTaskRow::getTaskId).distinct().toList();
        var byTask = new HashMap<Long, List<DevProcessRow>>();
        for (int start = 0; start < ids.size(); start += PROCESS_BATCH) {
            byTask.putAll(mapper.processes(ids.subList(start, Math.min(start + PROCESS_BATCH, ids.size())))
                    .stream().collect(Collectors.groupingBy(DevProcessRow::getTaskId)));
        }
        for (DevTaskRow task : tasks) {
            var records = byTask.getOrDefault(task.getTaskId(), List.of());
            task.setProcesses(records);
            var present = records.stream().map(DevProcessRow::getProcessCode).collect(Collectors.toSet());
            var expected = steps(task.getLineType(), present.contains("ind_ppt_test"));
            task.setLineAllDone(!expected.isEmpty() && records.stream().allMatch(DevTaskReadService::complete)
                    && expected.stream().allMatch(step -> present.contains(step.code())));
        }
        return tasks;
    }

    /**
     * 检查工序是否已完结。
     * @param process 工序记录
     * @return 已验收或作废时为 true
     */
    static boolean complete(DevProcessRow process) {
        return process.getStatus() != null && COMPLETED.contains(process.getStatus());
    }

    /**
     * 获取支线固定工序及工业化末端工序。
     * @param line 工序线编码
     * @param formal 工业化是否使用正式数据
     * @return 按办理顺序排列的工序
     */
    static List<Step> steps(String line, boolean formal) {
        if (line == null) {
            return List.of();
        }
        return switch (line) {
            case "system" -> List.of(new Step("sys_dev", "", false));
            case "data" -> List.of(new Step("data_deploy", "更新生产配置", false));
            case "industrial_dev" -> List.of(new Step("ind_dev", "工业化开发", false),
                    new Step("ind_checklist", "检测表开发", true), new Step("ind_package", "组工业化包", false),
                    formal ? new Step("ind_ppt_test", "PPT测试", true) : new Step("ind_inspect", "送检出送检报告", true));
            default -> List.of();
        };
    }

    /**
     * 将历史记录转换为接口字段名和东八区时间。
     * @param record 数据库历史记录
     * @return 前端所需的历史字段
     */
    private Map<String, Object> historyFields(Map<String, Object> record) {
        Map<String, Object> result = new LinkedHashMap<>();
        record.forEach((key, value) -> {
            String name = JdbcUtils.convertUnderscoreNameToPropertyName(key.toLowerCase(Locale.ROOT));
            if (!"attachPath".equals(name)) {
                result.put(name, value instanceof Date date ? timestamp(date)
                        : name.endsWith("Id") && value instanceof Number ? value.toString() : value);
            }
        });
        return result;
    }

    /**
     * 以 ERP 约定的时区格式化工序时间。
     * @param value 时间值
     * @return 格式化时间，可为空
     */
    private String timestamp(Date value) {
        return value == null ? null : TIME.format(value.toInstant());
    }

    /**
     * 全部任务视图的筛选条件。
     * @author pigzhu
     */
    public record TaskFilter(int page, int size, String keyword, List<String> groups, List<String> categories,
                             Long developUserId, String finishBegin, String finishEnd, String sortBy) {}

    /**
     * 工序派发的任务、需求、组合或源派发范围。
     * @author pigzhu
     */
    public record ProcessScope(String line, Long taskId, String fileId, String comboId, String assignId, String paramId) {}

    /**
     * 工序编码、展示名和附件要求。
     * @author pigzhu
     */
    record Step(String code, String name, boolean attachment) {}
}
