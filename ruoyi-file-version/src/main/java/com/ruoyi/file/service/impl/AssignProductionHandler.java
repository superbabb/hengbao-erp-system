package com.ruoyi.file.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileDevProcess;
import com.ruoyi.file.domain.SysDevTask;
import com.ruoyi.file.domain.SysIndProduction;
import com.ruoyi.file.domain.enums.DevLineEnum;
import com.ruoyi.file.mapper.FileDevProcessMapper;
import com.ruoyi.file.mapper.SysDevTaskMapper;
import com.ruoyi.file.mapper.SysIndProductionMapper;
import com.ruoyi.file.service.ISysDevTaskService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工业化生产单派发处理器。
 * <p>
 * 生产单派发 = 在工业化线上派工序；派完按数据类型把不适用的末端工序置为「不适用」。
 *
 * @author ruoyi
 */
@Slf4j
@Component
public class AssignProductionHandler
{
    /** 不适用备注前缀，与 AssignSupport 保持一致 */
    private static final String NOT_APPLICABLE_MARK = AssignSupport.NOT_APPLICABLE_MARK;

    /** 正式数据走 PPT 测试，不送检 */
    private static final String PROCESS_PPT = "ind_ppt_test";

    /** 测试数据 / 无数据走送检，做 PPT 测试 */
    private static final String PROCESS_INSPECT = "ind_inspect";

    @Autowired
    private SysIndProductionMapper sysIndProductionMapper;

    @Autowired
    private SysDevTaskMapper sysDevTaskMapper;

    @Autowired
    private FileDevProcessMapper fileDevProcessMapper;

    @Autowired
    private ISysDevTaskService sysDevTaskService;

    @Autowired
    private AssignSupport support;

    /**
     * 按生产单派工序。
     *
     * @param productionId 生产单 ID
     * @param items        每项 {@code {processCode, devUserId, expectFinishTime}}
     * @param remark       派发说明
     * @return 结果
     */
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult dispatchProduction(String productionId,
                                         List<Map<String, Object>> items, String remark)
    {
        SysIndProduction p = sysIndProductionMapper.selectById(productionId);
        if (p == null)
        {
            return AjaxResult.error("生产单不存在");
        }
        if (!SysIndProduction.STATUS_PENDING.equals(p.getStatus()))
        {
            return AjaxResult.error("该生产单已派发");
        }
        if (StringUtils.isEmpty(p.getFileId()))
        {
            return AjaxResult.error("历史生产单没有关联需求表，无法派发");
        }
        if (items == null || items.isEmpty())
        {
            return AjaxResult.error("请至少为一道工序选择开发人员");
        }

        DevLineEnum line = DevLineEnum.INDUSTRIAL_DEV;
        AjaxResult r = sysDevTaskService.dispatchTasks(
                p.getFileId(), null, line.getCode(),
                null, null, null, null, null,
                items, remark, null, null, null);
        if (!isSuccess(r))
        {
            support.markRollbackOnly();
            return r;
        }

        // 派发成功：定位任务并把生产单挂上去
        List<SysDevTask> opens = sysDevTaskMapper.selectOpenTaskByFileAndLine(
                p.getFileId(), line.getCode());
        Long taskId = null;
        if (opens != null)
        {
            for (SysDevTask t : opens)
            {
                if (t.getTaskStatus() != null && !"40".equals(t.getTaskStatus()))
                {
                    taskId = t.getTaskId();
                    break;
                }
            }
        }
        if (taskId == null)
        {
            support.markRollbackOnly();
            return AjaxResult.error("派发成功但未找到任务，请联系管理员");
        }

        int skipped = markNotApplicableTail(taskId, p.getFileId(), p.getDataType());
        fileDevProcessMapper.bindProduction(taskId, productionId);
        sysIndProductionMapper.bindTask(productionId, taskId, null, SecurityUtils.getUsername());

        String msg = "已派发";
        if (skipped > 0)
        {
            msg += "；按" + p.getDataType() + "跳过末端工序";
        }
        log.info("[IndProd] 生产单 {} 已派发，任务={}，跳过末端工序 {} 道", productionId, taskId, skipped);
        return AjaxResult.success(msg);
    }

    /**
     * 按数据类型把不适用的末端工序补建为「不适用」。
     * <p>
     * 正式数据 → 不做送检；测试数据 / 无数据 → 不做 PPT 测试。
     * 已有记录的工序不动（可能是派发人员手工派的）。
     *
     * @param taskId   任务 ID
     * @param fileId   需求表 ID
     * @param dataType 数据类型
     * @return 补建的工序数
     */
    private int markNotApplicableTail(Long taskId, String fileId, String dataType)
    {
        String skipCode;
        if (SysIndProduction.TYPE_FORMAL.equals(dataType))
        {
            skipCode = PROCESS_INSPECT;
        }
        else
        {
            skipCode = PROCESS_PPT;
        }

        List<FileDevProcess> existing = fileDevProcessMapper.selectByTaskId(taskId);
        Set<String> seen = new LinkedHashSet<>();
        if (existing != null)
        {
            for (FileDevProcess fp : existing)
            {
                seen.add(fp.getFileId() + "|" + fp.getProcessCode());
            }
        }
        if (seen.contains(fileId + "|" + skipCode))
        {
            return 0;
        }

        DevLineEnum.ProcessDef def = null;
        List<DevLineEnum.ProcessDef> defs = DevLineEnum.INDUSTRIAL_DEV.getProcesses();
        for (int i = 0; i < defs.size(); i++)
        {
            if (defs.get(i).getCode().equals(skipCode))
            {
                def = defs.get(i);
                FileDevProcess np = new FileDevProcess();
                np.setProcessId(String.valueOf(IdUtil.getSnowflake().nextId()));
                np.setFileId(fileId);
                np.setTaskId(taskId);
                np.setLineType(DevLineEnum.INDUSTRIAL_DEV.getCode());
                np.setProcessCode(def.getCode());
                np.setProcessName(def.getName());
                np.setSeqNo(i + 1);
                np.setNeedAttach(def.isNeedAttach() ? "1" : "0");
                np.setStatus("9");
                np.setDevRemark(NOT_APPLICABLE_MARK + "数据类型为「" + dataType + "」，本工序不适用");
                np.setCreateBy(SecurityUtils.getUsername());
                List<FileDevProcess> one = new ArrayList<>();
                one.add(np);
                fileDevProcessMapper.batchInsertFileDevProcess(one);
                return 1;
            }
        }
        return 0;
    }

    /**
     * 判断派发结果是否成功。
     *
     * @param r 结果
     * @return 是否成功
     */
    private boolean isSuccess(AjaxResult r)
    {
        return support.isSuccess(r);
    }
}
