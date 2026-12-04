package com.ruoyi.file.service.impl;

import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.enums.DevGroupEnum;
import com.ruoyi.file.domain.enums.DevLineEnum;
import com.ruoyi.file.mapper.SysDevTaskMapper;
import java.text.SimpleDateFormat;
import java.util.Date;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** 开发任务共享工具：支线判定、编号生成、工序序号、需求条目与当前用户。 */
@Slf4j
@Component
public class DevTaskSupport
{

    /** 进行中 */
    public static final String TASK_DOING = "20";

    /** 已结单 */
    public static final String TASK_CLOSED = "40";

    /** 分类：箱盒贴 */
    public static final String CAT_BOXLABEL = "BOXLABEL";
    /** 前缀：箱盒贴 */
    public static final String PREFIX_BOXLABEL = "QS";
    /** 前缀：其余分类 */
    public static final String PREFIX_DEFAULT = "DS";

    /** 工业化线的任务前缀 */
    public static final String PREFIX_INDUSTRIAL = "IN";

    /** 撞号重试上限 */
    public static final int MAX_RETRY = 20;

    /** 工序记录初始状态：未开始 */
    public static final String PROCESS_NOT_STARTED = "0";

    @Autowired
    private SysDevTaskMapper sysDevTaskMapper;

    /** 任务级需求条目：无需求表建任务时由派发人员填写 */
    @Autowired
    private com.ruoyi.file.mapper.SysDevTaskRequirementMapper taskRequirementMapper;

    /** 是不是工业化线的支线（industrial_dev） */
    public boolean isIndustrialLine(String lineType)
    {
        return lineType != null && lineType.startsWith("industrial");
    }

    /** 把一批工序编码并入集合；null 安全 */
    public void addAll(java.util.Set<String> target, java.util.List<String> codes)
    {
        if (codes != null)
        {
            target.addAll(codes);
        }
    }

    /**
     * 标记当前事务只能回滚。
     * {@code AjaxResult.error} 正常返回时已执行的写操作会被提交，用它避免半成品落库。
     */
    public void markRollbackOnly()
    {
        try
        {
            org.springframework.transaction.interceptor.TransactionAspectSupport
                    .currentTransactionStatus().setRollbackOnly();
        }
        catch (Exception e)
        {
            log.warn("[DevTask] 标记回滚失败（可能不在事务中）：{}", e.getMessage());
        }
    }

    /* ================================================================
    编号生成
    ================================================================ */

    /**
     * 造下一个编号：{@code 前缀 + yyMMdd + "-" + 序号}，序号按天递增。
     * 仅预演，不占号。
     */
    public String buildNextTaskNo(String category, String lineType)
    {
        // 前缀优先级：工业化线 → IN；其余按分类 QS / DS
        String prefix = isIndustrialLine(lineType)
        ? PREFIX_INDUSTRIAL
        : (CAT_BOXLABEL.equals(category) ? PREFIX_BOXLABEL : PREFIX_DEFAULT);
        return nextTaskNoFor(prefix, new SimpleDateFormat("yyMMdd").format(new Date()));
    }

    /** 造「前缀 + 指定日期段 + 新序号」的编号（编辑任务重算时复用） */
    public String nextTaskNoFor(String prefix, String datePart)
    {
        String head = prefix + datePart + "-";
        String max = sysDevTaskMapper.selectMaxTaskNoByPrefix(head);
        int seq = 1;
        if (StringUtils.isNotEmpty(max))
        {
            int dash = max.lastIndexOf('-');
            if (dash >= 0 && dash + 1 < max.length())
            {
                try
                {
                    seq = Integer.parseInt(max.substring(dash + 1).trim()) + 1;
                }
                catch (NumberFormatException e)
                {
                    // 序号无法解析时按 1 处理
                    log.warn("[DevTask] 编号序号无法解析，按序 1 处理：{}", max);
                }
            }
        }
        return head + String.format("%02d", seq);
    }

    /** 由支线找组 */
    public DevGroupEnum groupOfLine(DevLineEnum line)
    {
        return line == null ? null : DevGroupEnum.ofMemberRole(line.getRoleKey());
    }

    /** 工序在清单里的序号（从 1 开始） */
    public int seqOf(DevLineEnum line, String processCode)
    {
        java.util.List<DevLineEnum.ProcessDef> defs = line.allProcesses();
        int fixed = line.getEndProcesses().isEmpty()
                ? defs.size()
                : defs.size() - line.getEndProcesses().size();
        int i = 1;
        for (DevLineEnum.ProcessDef def : defs)
        {
            if (def.getCode().equals(processCode))
            {
                // 末端候选（PPT 测试 / 送检）共用同一序号
                return i > fixed ? fixed + 1 : i;
            }
            i++;
        }
        return i;
    }

    /**
     * 保存任务级需求条目。
     * <p>
     * 只在系统线生效。无需求表建任务、以及临时派单重开已有需求表的任务时，
     * 都由派发人员填写或确认，存到任务级（{@code sys_dev_task_requirement}），
     * 与需求表级条目（{@code file_requirement_item}）互不影响。
     * <p>
     * 整表覆盖（与审核派发同口径）：同一任务再次派发并改了列表时，以本次为准。
     * 传 null 表示「本次未提交需求列表」，不动已有条目 —— 便于只追加工序时保留原内容。
     *
     * @param taskId       任务 ID
     * @param line         支线
     * @param requirements 需求描述列表；null 表示不修改
     */
    public void saveTaskRequirements(Long taskId, DevLineEnum line,
    java.util.List<String> requirements)
    {
        if (taskId == null || requirements == null || DevLineEnum.SYSTEM != line)
        {
            return;
        }
        java.util.List<com.ruoyi.file.domain.SysDevTaskRequirement> rows = new java.util.ArrayList<>();
        int seq = 0;
        for (String s : requirements)
        {
            if (s == null || s.trim().isEmpty())
            {
                continue;
            }
            seq++;
            com.ruoyi.file.domain.SysDevTaskRequirement it =
            new com.ruoyi.file.domain.SysDevTaskRequirement();
            it.setRequirementId(com.ruoyi.common.utils.uuid.IdUtils.fastSimpleUUID());
            it.setTaskId(taskId);
            it.setSeqNo(seq);
            it.setContent(s.trim());
            it.setCreateBy(SecurityUtils.getUsername());
            it.setCreateTime(DateUtils.getNowDate());
            rows.add(it);
        }
        // 先删后插：整表覆盖
        taskRequirementMapper.deleteByTaskId(taskId);
        if (!rows.isEmpty())
        {
            taskRequirementMapper.batchInsert(rows);
            log.info("[DevTask]   任务级需求条目已保存：taskId={} {} 条", taskId, rows.size());
        }
        else
        {
            log.info("[DevTask]   任务级需求条目已清空：taskId={}", taskId);
        }
    }

    /** 当前登录用户（调试日志用） */
    public String curUser()
    {
        try
        {
            return SecurityUtils.getUsername() + "/" + nick();
        }
        catch (Exception e)
        {
            return "<未登录>";
        }
    }

    private String nick()
    {
        try
        {
            SysUser u = SecurityUtils.getLoginUser().getUser();
            return u == null || StringUtils.isEmpty(u.getNickName())
            ? SecurityUtils.getUsername() : u.getNickName();
        }
        catch (Exception e)
        {
            return SecurityUtils.getUsername();
        }
    }
}
