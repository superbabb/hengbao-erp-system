package com.ruoyi.file.devtask;

import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.SysIndParam;
import com.ruoyi.file.domain.SysIndParamLog;
import com.ruoyi.file.mapper.FileDevProcessMapper;
import com.ruoyi.file.mapper.SysIndParamMapper;
import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.utils.SecurityUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 任务与工业化单的关联查询。
 * <p>
 * 单号记在工序行上（sys_file_dev_process.param_id），
 * 只有「组工业化包」及之后的工序才带值 —— 检测表开发完成前尚未建单。
 */
@Slf4j
@Component
public class IndOrderLookup
{
    @Autowired
    private FileDevProcessMapper fileDevProcessMapper;

    @Autowired
    private SysIndParamMapper sysIndParamMapper;

    /**
     * 任务挂的工业化单 ID
     *
     * @param taskId 任务 ID
     * @return 单 ID；未挂单返回 null
     */
    public String paramIdOfTask(Long taskId)
    {
        if (taskId == null)
        {
            return null;
        }
        String paramId = fileDevProcessMapper.selectParamIdByTaskId(taskId);
        return StringUtils.isEmpty(paramId) ? null : paramId;
    }

    /**
     * 任务挂的工业化单
     *
     * @param taskId 任务 ID
     * @return 单；未挂单或已删除返回 null
     */
    public SysIndParam orderOfTask(Long taskId)
    {
        String paramId = paramIdOfTask(taskId);
        if (paramId == null)
        {
            return null;
        }
        SysIndParam order = sysIndParamMapper.selectById(paramId);
        return order == null || "1".equals(order.getDelFlag()) ? null : order;
    }

    /**
     * 任务挂的单的数据类型。工业化线末端工序按它二选一。
     *
     * @param taskId 任务 ID
     * @return 数据类型；未挂单返回 null
     */
    public String dataTypeOfTask(Long taskId)
    {
        SysIndParam order = orderOfTask(taskId);
        return order == null ? null : order.getDataType();
    }

    /**
     * 任务是否挂在指定单上
     *
     * @param taskId  任务 ID
     * @param paramId 单 ID
     * @return 挂在该单上返回 true
     */
    public boolean holdsTask(Long taskId, String paramId)
    {
        if (taskId == null || StringUtils.isEmpty(paramId))
        {
            return false;
        }
        return paramId.equals(paramIdOfTask(taskId));
    }

    /**
     * 任务是否挂在任意一张单上
     *
     * @param taskId 任务 ID
     * @return 已挂单返回 true
     */
    public boolean holdsAnyOrder(Long taskId)
    {
        return paramIdOfTask(taskId) != null;
    }

    /**
     * 把单号写到任务下已派出的组包及其后工序，并记一条派发日志。
     * <p>
     * 任务已挂到另一张单时拒绝；同一张单重复派发只补日志。
     *
     * @param paramId 单 ID
     * @param taskId  任务 ID
     * @param taskNo  任务编号，写日志用
     * @param detail  本次派了什么，写日志的新值
     */
    public void bindToTask(String paramId, Long taskId, String taskNo, String detail)
    {
        if (StringUtils.isEmpty(paramId) || taskId == null)
        {
            return;
        }
        String bound = paramIdOfTask(taskId);
        if (bound != null && !paramId.equals(bound))
        {
            SysIndParam other = sysIndParamMapper.selectById(bound);
            String code = other != null && StringUtils.isNotEmpty(other.getIndustrialCode())
                    ? other.getIndustrialCode() : bound;
            throw new com.ruoyi.common.exception.ServiceException(
                    "该任务已绑定工业化单「" + code + "」，不能改绑");
        }
        fileDevProcessMapper.bindParamIdToTaskProcesses(taskId, paramId);
        if (StringUtils.isNotEmpty(detail))
        {
            writeLog(paramId, (StringUtils.isNotEmpty(taskNo) ? taskNo : String.valueOf(taskId)) + "：" + detail);
        }
    }

    private void writeLog(String paramId, String detail)
    {
        try
        {
            SysIndParam ind = sysIndParamMapper.selectById(paramId);
            SysIndParamLog entry = new SysIndParamLog();
            entry.setLogId(String.valueOf(IdUtil.getSnowflake().nextId()));
            entry.setParamId(paramId);
            entry.setIndustrialCode(ind == null ? "" : ind.getIndustrialCode());
            entry.setChangeType("assign");
            entry.setFieldName("派发工序");
            entry.setOldValue("");
            entry.setNewValue(detail);
            entry.setOperBy(SecurityUtils.getUsername());
            sysIndParamMapper.insertLog(entry);
        }
        catch (Exception e)
        {
            log.warn("[DevTask]   工单日志写入失败 paramId={}", paramId, e);
        }
    }
}
