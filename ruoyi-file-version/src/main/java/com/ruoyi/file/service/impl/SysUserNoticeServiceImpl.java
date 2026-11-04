package com.ruoyi.file.service.impl;

import com.ruoyi.file.domain.SysUserNotice;
import com.ruoyi.file.mapper.SysUserNoticeMapper;
import com.ruoyi.file.service.ISysUserNoticeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 用户站内通知 Service 实现
 */
@Service
public class SysUserNoticeServiceImpl implements ISysUserNoticeService
{
    private static final Logger log = LoggerFactory.getLogger(SysUserNoticeServiceImpl.class);

    /** 组编码 → 派发人员角色标识 */
    private static final Map<String, String> GROUP_DISPATCH_ROLE = new LinkedHashMap<>();

    static
    {
        GROUP_DISPATCH_ROLE.put("system", "system_leader");
        GROUP_DISPATCH_ROLE.put("industrial", "industrial_leader");
        GROUP_DISPATCH_ROLE.put("data", "data_leader");
    }

    @Autowired
    private SysUserNoticeMapper sysUserNoticeMapper;

    @Override
    public Map<String, Object> pullUnread(Long userId)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", userId == null ? 0 : sysUserNoticeMapper.countUnread(userId));
        result.put("items", userId == null ? new ArrayList<>() : sysUserNoticeMapper.selectUnread(userId));
        return result;
    }

    @Override
    public int markRead(Long userId, List<Long> ids)
    {
        if (userId == null || ids == null || ids.isEmpty())
        {
            return 0;
        }
        return sysUserNoticeMapper.markRead(userId, ids);
    }

    @Override
    public int markAllRead(Long userId)
    {
        return userId == null ? 0 : sysUserNoticeMapper.markAllRead(userId);
    }

    @Override
    public int push(Collection<Long> userIds, String noticeType, String bizId,
                    String title, String content, String linkPath)
    {
        if (userIds == null || userIds.isEmpty())
        {
            return 0;
        }
        Set<Long> targets = new LinkedHashSet<>();
        for (Long id : userIds)
        {
            if (id != null)
            {
                targets.add(id);
            }
        }
        int inserted = 0;
        for (Long userId : targets)
        {
            SysUserNotice notice = new SysUserNotice();
            notice.setUserId(userId);
            notice.setNoticeType(noticeType);
            notice.setBizId(bizId == null ? "" : bizId);
            notice.setTitle(title);
            notice.setContent(content);
            notice.setLinkPath(linkPath);
            try
            {
                inserted += sysUserNoticeMapper.insertIfUnreadAbsent(notice);
            }
            catch (Exception e)
            {
                // 通知属于附加能力，失败不能影响主业务
                log.warn("[Notice] 写入通知失败 userId={} type={} bizId={}", userId, noticeType, bizId, e);
            }
        }
        return inserted;
    }

    @Override
    public List<Long> dispatcherIdsOfGroup(String groupCode)
    {
        if (groupCode == null || groupCode.isEmpty())
        {
            return new ArrayList<>();
        }
        String roleKey = GROUP_DISPATCH_ROLE.get(groupCode);
        if (roleKey == null)
        {
            return new ArrayList<>();
        }
        List<Long> ids = sysUserNoticeMapper.selectUserIdsByRoleKey(roleKey);
        return ids == null ? new ArrayList<>() : ids;
    }

    @Override
    public int notifyTaskNew(Collection<Long> devUserIds, String taskNo, String taskName, int processCnt)
    {
        String name = taskName == null || taskName.isEmpty() ? "未命名任务" : taskName;
        String content = name + " 共 " + processCnt + " 道工序待处理";
        return push(devUserIds, "task_new", taskNo, "新任务", content, "/mytask?tab=0");
    }

    @Override
    public int notifyProcessSubmitted(String groupCode, String taskNo, String taskName, String devName)
    {
        List<Long> ids = dispatcherIdsOfGroup(groupCode);
        String name = taskName == null || taskName.isEmpty() ? "未命名任务" : taskName;
        String who = devName == null || devName.isEmpty() ? "开发人员" : devName;
        String content = who + " 已提交「" + name + "」，待验收";
        return push(ids, "process_done", taskNo, "待验收", content, "/mytask?tab=verify");
    }

    @Override
    public int notifyAssignNew(Collection<String> groupCodes, String fileId, String fileName)
    {
        if (groupCodes == null || groupCodes.isEmpty())
        {
            return 0;
        }
        Set<Long> targets = new LinkedHashSet<>();
        for (String code : groupCodes)
        {
            targets.addAll(dispatcherIdsOfGroup(code));
        }
        String name = fileName == null || fileName.isEmpty() ? "一张需求表" : fileName;
        return push(targets, "assign_new", fileId, "新需求派到本组", name, "/mytask?tab=pendingAssign");
    }

    @Override
    public int notifyReqSubmit(String fileId, String fileName, String submitBy)
    {
        List<Long> ids = sysUserNoticeMapper.selectUserIdsByRoleKey("audit");
        String name = fileName == null || fileName.isEmpty() ? "一份新需求" : fileName;
        String who = submitBy == null || submitBy.isEmpty() ? "提交人" : submitBy;
        return push(ids, "req_submit", fileId, "新需求待审核", who + " 提交了「" + name + "」",
                "/auditcenter?tab=pending");
    }
}
