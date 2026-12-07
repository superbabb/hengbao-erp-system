package com.hengbao.file.service;

import cn.hutool.core.util.IdUtil;
import com.hengbao.common.exception.ServiceException;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.FileRow;
import com.hengbao.file.domain.PublishComboItem;
import com.hengbao.file.mapper.FileEntryMapper;
import com.hengbao.file.mapper.FileVersionMapper;
import com.hengbao.file.mapper.GroupDispatchMapper;
import com.hengbao.file.mapper.GroupDispatchMapper.Assignment;
import com.hengbao.file.mapper.PublishComboMapper;
import com.hengbao.file.service.FileOperationLog.Action;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.PatternMatchUtils;
import org.springframework.util.StringUtils;

/**
 * 将需求或组合派到业务组，并管理尚未开工的组级派发。
 * @author pigzhu
 */
@Service
public class GroupDispatchService {
    private static final Set<String> GROUPS = Set.of("system", "industrial", "data");
    private final GroupDispatchMapper mapper;
    private final FileEntryMapper entries;
    private final FileVersionMapper versions;
    private final PublishComboMapper combos;
    private final FileEntryChanges changes;
    private final FileOperationLog logs;
    private final ApplicationEventPublisher events;

    /**
     * 初始化组级派发业务依赖。
     * @param mapper 组派发 Mapper
     * @param entries 文件主表 Mapper
     * @param versions 版本 Mapper
     * @param combos 发布组合 Mapper
     * @param changes 文件锁及更新服务
     * @param logs 文件业务日志
     * @param events 派发事件发布器
     */
    public GroupDispatchService(GroupDispatchMapper mapper, FileEntryMapper entries, FileVersionMapper versions,
                                PublishComboMapper combos, FileEntryChanges changes, FileOperationLog logs,
                                ApplicationEventPublisher events) {
        this.mapper = mapper;
        this.entries = entries;
        this.versions = versions;
        this.combos = combos;
        this.changes = changes;
        this.logs = logs;
        this.events = events;
    }

    /**
     * 将当前需求版本派到指定组。
     * @param fileId 需求 ID
     * @param selected 目标组编码
     * @param remark 派发说明
     * @param requirements 系统线需求列表
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     */
    @Transactional
    public void assign(String fileId, List<String> selected, String remark, List<String> requirements,
                       CurrentUser user, String ip) {
        var file = changes.lockRequirement(fileId);
        if (!assignable(file)) {
            throw new ServiceException("当前需求不可派发");
        }
        boolean hasCombo = mapper.combos(fileId) != 0;
        var groups = requireGroups(selected).stream().filter(group -> !hasCombo || !"industrial".equals(group)).toList();
        if (groups.isEmpty()) {
            throw new ServiceException("此需求须按组合派发到工业化组");
        }
        var version = versions.current(fileId);
        String versionId = version == null ? null : version.getVersionId();
        for (String group : groups) {
            if (mapper.assigned(fileId, group, versionId, false) != 0) {
                throw new ServiceException("需求当前版本已派到该组");
            }
        }
        for (String group : groups) {
            if ("system".equals(group)) {
                mapper.closeOldSystemProcesses(fileId);
            }
            dispatch(fileId, versionId, group, remark, user);
        }
        if (groups.contains("system") && requirements != null && !requirements.isEmpty()) {
            mapper.clearRequirements(fileId);
            int sequence = 0;
            for (String value : requirements) {
                if (StringUtils.hasText(value)) {
                    mapper.requirement(IdUtil.getSnowflakeNextIdStr(), fileId, ++sequence,
                            value.trim(), user.account().getUserName());
                }
            }
        }
        advance(file, remark, user, ip);
        events.publishEvent(new Assigned(fileId, file.getFileName(), groups));
    }

    /**
     * 将工业化组合及其成员派到选中的业务组。
     * @param comboId 发布组合 ID
     * @param selected 目标组编码
     * @param remark 派发说明
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     * @return 新增派发的数量
     */
    @Transactional
    public int assignCombo(String comboId, List<String> selected, String remark, CurrentUser user, String ip) {
        var groups = requireGroups(selected);
        String state = mapper.lockCombo(comboId);
        if (state == null) {
            throw new ServiceException("组合不存在");
        }
        var memberIds = combos.items(List.of(comboId)).stream().map(PublishComboItem::getFileId)
                .filter(Objects::nonNull).distinct().sorted().toList();
        if (memberIds.isEmpty()) {
            throw new ServiceException("组合没有成员");
        }
        var files = memberIds.stream().map(entries::lock).toList();
        int assigned = 0;
        if (groups.contains("industrial") && "0".equals(state)) {
            for (FileRow file : files) {
                if (file == null || "1".equals(file.getDeleteFlag()) || "1".equals(file.getIsFolder())
                        || !RequirementLifecycle.released(file.getAuditStatus())
                        || mapper.assigned(file.getFileId(), "industrial", null, true) != 0
                        || mapper.taskCount(file.getFileId(), "industrial", true) != 0) {
                    throw new ServiceException("组合含不可派发的需求");
                }
            }
            int changed = mapper.assignCombo(comboId, user.account().getUserName());
            assigned += changed;
            if (changed > 0) {
                events.publishEvent(new Assigned(comboId, files.getFirst().getFileName(), List.of("industrial")));
            }
        } else if (groups.equals(List.of("industrial"))) {
            throw new ServiceException("组合已派发");
        }
        for (FileRow file : files) {
            if (file == null || "1".equals(file.getDeleteFlag()) || "1".equals(file.getIsFolder()) || !assignable(file)) {
                continue;
            }
            var groupsToAssign = groups.stream().filter(group -> !"industrial".equals(group)
                    && mapper.assigned(file.getFileId(), group, null, true) == 0).toList();
            if (groupsToAssign.isEmpty()) {
                continue;
            }
            var current = versions.current(file.getFileId());
            for (String group : groupsToAssign) {
                dispatch(file.getFileId(), current == null ? null : current.getVersionId(), group, remark, user);
                assigned++;
            }
            advance(file, remark, user, ip);
            events.publishEvent(new Assigned(file.getFileId(), file.getFileName(), groupsToAssign));
        }
        return assigned;
    }

    /**
     * 关闭尚未生成任务或支线的组派发。
     * @param assignId 组派发 ID
     * @param remark 关闭原因
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     */
    @Transactional
    public void close(String assignId, String remark, CurrentUser user, String ip) {
        var assignment = mapper.group(assignId);
        if (assignment == null || "1".equals(assignment.getCloseFlag())) {
            throw new ServiceException("派发不存在或已关闭");
        }
        String group = assignment.getGroupCode();
        if (!manages(user, group)) {
            throw new ServiceException("无权关闭该组派发");
        }
        var head = entries.selectById(assignment.getFileId());
        if (head == null) {
            throw new ServiceException("需求不存在");
        }
        List<String> ids = "system".equals(group) && StringUtils.hasText(head.getProjectId())
                ? mapper.projectFiles(head.getProjectId()) : List.of(head.getFileId());
        var files = ids.stream().sorted().map(changes::lock).toList();
        for (FileRow file : files) {
            if (mapper.taskCount(file.getFileId(), group, false) != 0 || mapper.lines(file.getFileId(), group) != 0) {
                throw new ServiceException("已有任务或工序，不能关闭派发");
            }
        }
        int closed = 0;
        for (FileRow file : files) {
            var actor = user.account();
            int changed = mapper.close(file.getFileId(), group, actor.getUserName(), actor.getNickName(), remark);
            if (changed == 0) {
                continue;
            }
            closed += changed;
            boolean restore = "50".equals(file.getAuditStatus()) && mapper.openGroups(file.getFileId()) == 0;
            if (restore) {
                file.setAuditStatus("40");
                changes.update(file, user);
            }
            logs.record(file, user, ip, new Action("close_assign", null, null, remark,
                    restore ? "50" : null, restore ? "40" : null));
        }
        if (closed == 0) {
            throw new ServiceException("派发已关闭");
        }
    }

    /**
     * 检查账号是不是指定组的派发人。
     * @param user 当前认证用户
     * @param group 组编码
     * @return 可管理该组时为 true
     */
    public static boolean manages(CurrentUser user, String group) {
        return group != null && GROUPS.contains(group) && (user.account().isAdmin() || user.roles().stream()
                .anyMatch(role -> PatternMatchUtils.simpleMatch(role, group + "_leader")));
    }

    /**
     * 检查并去重派发去向。
     * @param groups 目标组编码
     * @return 去重后的目标组
     */
    private List<String> requireGroups(List<String> groups) {
        if (groups == null || groups.isEmpty() || groups.stream().anyMatch(group -> group == null || !GROUPS.contains(group))) {
            throw new ServiceException("请选择有效的派发组");
        }
        return groups.stream().distinct().toList();
    }

    /**
     * 判断需求能否发起组派发。
     * @param file 待派发需求
     * @return 已归档或开发中时为 true
     */
    private boolean assignable(FileRow file) {
        return "40".equals(file.getAuditStatus()) || "50".equals(file.getAuditStatus());
    }

    /**
     * 写入组级派发，数据组同步产生接收工序。
     * @param fileId 需求 ID
     * @param versionId 当前版本 ID
     * @param group 目标组
     * @param remark 派发说明
     * @param user 当前认证用户
     */
    private void dispatch(String fileId, String versionId, String group, String remark, CurrentUser user) {
        String assignId = IdUtil.getSnowflakeNextIdStr();
        var actor = user.account();
        String name = Objects.toString(actor.getNickName(), actor.getUserName());
        mapper.insert(new Assignment(assignId, fileId, group, versionId, "group", null, null,
                actor.getUserName(), name, remark));
        if ("data".equals(group)) {
            String lineId = IdUtil.getSnowflakeNextIdStr();
            mapper.insert(new Assignment(lineId, fileId, group, versionId, "staff", assignId, "data",
                    actor.getUserName(), name, remark));
            mapper.openDataProcess(IdUtil.getSnowflakeNextIdStr(), fileId, lineId, actor.getUserName());
        }
    }

    /**
     * 在首次派发时推进需求状态并写日志。
     * @param file 派发需求
     * @param remark 派发说明
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     */
    private void advance(FileRow file, String remark, CurrentUser user, String ip) {
        if ("40".equals(file.getAuditStatus())) {
            file.setAuditStatus("50");
            changes.update(file, user);
            logs.record(file, user, ip, new Action("assign", null, null, remark, "40", "50"));
        }
    }

    /**
     * 需求派到业务组后的提醒数据。
     * @author pigzhu
     */
    public record Assigned(String fileId, String fileName, List<String> groups) {}
}
