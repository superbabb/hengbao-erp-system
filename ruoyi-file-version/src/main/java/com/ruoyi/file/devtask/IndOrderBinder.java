package com.ruoyi.file.devtask;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.SysIndParam;
import com.ruoyi.file.domain.SysIndParamLog;
import com.ruoyi.file.domain.SysIndProdTask;
import com.ruoyi.file.mapper.SysIndParamMapper;
import com.ruoyi.file.mapper.SysIndProdTaskMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** 派发时把任务绑到工业化单，并写工单日志。日志失败不影响派发。 */
@Slf4j
@Component
public class IndOrderBinder
{
    @Autowired
    private SysIndProdTaskMapper sysIndProdTaskMapper;

    @Autowired
    private SysIndParamMapper sysIndParamMapper;

    /**
     * @param detail 本次派了什么，写进日志的新值
     */
    public void bind(String paramId, String dataType, Long taskId, String taskNo, String detail)
    {
        if (StringUtils.isEmpty(paramId) || taskId == null)
        {
            return;
        }
        SysIndProdTask exist = sysIndProdTaskMapper.selectByTaskId(taskId);
        if (exist != null)
        {
            if (!paramId.equals(exist.getParamId()))
            {
                String code = exist.getParamId();
                SysIndParam other = sysIndParamMapper.selectById(exist.getParamId());
                if (other != null && StringUtils.isNotEmpty(other.getIndustrialCode()))
                {
                    code = other.getIndustrialCode();
                }
                throw new ServiceException("该任务已绑定工业化单「" + code + "」，不能改绑");
            }
            else if (StringUtils.isNotEmpty(detail))
            {
                writeLog(paramId, "assign", "派发工序", "",
                        (StringUtils.isNotEmpty(taskNo) ? taskNo : String.valueOf(taskId)) + "：" + detail);
            }
            return;
        }
        SysIndProdTask row = new SysIndProdTask();
        row.setId(String.valueOf(IdUtil.getSnowflake().nextId()));
        row.setParamId(paramId);
        row.setTaskId(taskId);
        row.setDataType(dataType);
        row.setCreateBy(SecurityUtils.getUsername());
        sysIndProdTaskMapper.insert(row);
        log.info("[DevTask]   任务 {} 已绑定工业化单 {}（{}）", taskId, paramId, dataType);
        writeLog(paramId, "assign", "派发工序", "",
                (StringUtils.isNotEmpty(taskNo) ? taskNo : String.valueOf(taskId)) + "：" + detail);
    }

    private void writeLog(String paramId, String changeType, String fieldName, String oldValue, String newValue)
    {
        try
        {
            SysIndParam ind = sysIndParamMapper.selectById(paramId);
            SysIndParamLog entry = new SysIndParamLog();
            entry.setLogId(String.valueOf(IdUtil.getSnowflake().nextId()));
            entry.setParamId(paramId);
            entry.setIndustrialCode(ind == null ? "" : ind.getIndustrialCode());
            entry.setChangeType(changeType);
            entry.setFieldName(fieldName);
            entry.setOldValue(oldValue == null ? "" : oldValue);
            entry.setNewValue(newValue == null ? "" : newValue);
            entry.setOperBy(SecurityUtils.getUsername());
            sysIndParamMapper.insertLog(entry);
        }
        catch (Exception e)
        {
            log.warn("[DevTask]   工单日志写入失败 paramId={} type={}", paramId, changeType, e);
        }
    }
}
