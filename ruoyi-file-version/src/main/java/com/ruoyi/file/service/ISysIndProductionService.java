package com.ruoyi.file.service;

import java.util.List;
import java.util.Map;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.file.domain.SysIndProduction;

/**
 * 工业化生产单 Service。
 *
 * @author ruoyi
 */
public interface ISysIndProductionService
{
    SysIndProduction selectById(String productionId);

    /** 生产单连同工业化编号一起返回 */
    SysIndProduction selectDetail(String productionId);

    List<SysIndProduction> selectList(SysIndProduction query);

    /** 休眠管理页：已休眠的生产单 */
    List<SysIndProduction> selectSleeping(String reqKey, String chipModel, String dataType);

    /** 某需求表下的生产单 */
    List<SysIndProduction> selectByFileId(String fileId);

    /** 按任务查生产单（1:1） */
    SysIndProduction selectByTaskId(Long taskId);

    /**
     * 建单时给派发组长用的参考数据：该需求表历史上用过的芯片型号与数据类型。
     *
     * @param fileId 需求表 ID
     * @return 芯片型号清单、数据类型清单、以及参数总表里的历史组合
     */
    Map<String, Object> selectCreateOptions(String fileId);

    /**
     * 新建生产单。
     *
     * @param production 三要素必填
     * @return 结果，成功时 data 为新生产单
     */
    AjaxResult create(SysIndProduction production);

    /**
     * 改三要素之外的信息（包名、工业化编号）。
     *
     * @param production 生产单
     * @return 结果
     */
    AjaxResult update(SysIndProduction production);

    /**
     * 休眠：进行中 → 已休眠。
     *
     * @param productionId 生产单 ID
     * @param reason       休眠原因
     * @return 结果
     */
    AjaxResult sleep(String productionId, String reason);

    /**
     * 重启：已休眠 → 进行中。
     *
     * @param productionId 生产单 ID
     * @return 结果
     */
    AjaxResult resume(String productionId);

    /**
     * 记录组包输出的包名。
     *
     * @param productionId 生产单 ID
     * @param packageName  包名
     * @return 结果
     */
    AjaxResult savePackageName(String productionId, String packageName);

    /**
     * 按生产单派工序。
     *
     * @param productionId 生产单 ID
     * @param items        每项 {@code {processCode, devUserId, expectFinishTime}}
     * @param remark       派发说明
     * @return 结果
     */
    AjaxResult dispatch(String productionId, List<Map<String, Object>> items, String remark);

    AjaxResult delete(String productionId);
}
