package com.ruoyi.file.service;

import java.util.List;
import java.util.Map;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.file.domain.SysIndParam;
import com.ruoyi.file.domain.SysIndParamLog;
import org.springframework.web.multipart.MultipartFile;

/**
 * 工业化参数总表 Service
 *
 * @author ruoyi
 */
public interface ISysIndParamService
{
    List<SysIndParam> selectList(SysIndParam query);

    SysIndParam selectById(String paramId);

    List<SysIndParamLog> selectLogs(String paramId);

    /**
     * 导入预览：只解析不落库，返回表头映射结果、行数与异常统计。
     */
    Map<String, Object> previewImport(MultipartFile file);

    /**
     * 执行导入：按五要素键幂等 upsert；工业化编号为空的行剔除。
     */
    AjaxResult doImport(MultipartFile file);

    /** 页面编辑，逐字段记变更日志 */
    AjaxResult updateParam(SysIndParam param);

    /**
     * 建工业化单：需求表 + 模块 + 数据类型 + 单号 → sys_ind_param 写一行。
     * <p>
     * 模块必须存在于 sys_ind_module 且为启用状态；单号不得重复。
     */
    AjaxResult createOrder(SysIndParam param);

    /** 休眠：检查表需已上传，休眠后从派发页与我的任务中隐藏 */
    AjaxResult sleepOrder(String paramId);

    /** 重启：休眠单恢复为正常，可继续派工序 */
    AjaxResult wakeOrder(String paramId);

    /** 待重启列表：status=1 的单，按三要素或单号模糊查 */
    List<SysIndParam> selectSleeping(SysIndParam query);

    /** 派发页查当前单：按派发记录 + 需求表定位；未建任务时返回 null */
    SysIndParam selectByAssign(String assignId, String fileId);

    /** 某需求表某版本上挂的单（多单时取最新一张）；无单返回 null */
    SysIndParam selectByVersion(String fileId, String versionId);

    /** 某需求组合上挂的单（多单时取最新一张）；无单返回 null */
    SysIndParam selectByCombo(String comboId);

    /** 历史遗留：未绑版本的单，供手动挂单下拉 */
    List<SysIndParam> selectUnbound(String keyword);

    /** 未结束的工业化单：待分派页工业化组列表用 */
    List<SysIndParam> selectUnfinishedOrders();

    /**
     * 已绑版本、未休眠的单：待派发页选单下拉。
     *
     * @param keyword 编号 / 模块 / 需求表名 模糊匹配
     * @param fileId  需求表 ID；非空时只返回该表下已挂的单
     * @return 可派单列表
     */
    List<SysIndParam> selectBound(String keyword, String fileId);

    /** 该版本在工业化组的组级派发记录；无记录时返回 null */
    java.util.Map<String, Object> findGroupAssign(String fileId, String versionId);

    /** 手动挂单：把历史单绑到需求表版本，并把指定任务挂上去 */
    AjaxResult bindOrder(String paramId, String fileId, String versionId, List<Long> taskIds);

    /**
     * 按模块与数据类型生成建议单号。
     * 15 位：数据类型前缀(2) + 预留位(1，固定 0) + 模块编码(8) + 模块内序号(4)。
     * 例：0B0 00000066 1014
     *
     * @param chipModel 模块型号
     * @param dataType  数据类型
     * @return 建议单号；模块没有编码或数据类型非法时返回 null
     */
    String suggestCode(String chipModel, String dataType);

    /** 逻辑删 */
    AjaxResult deleteParam(String paramId);

    /**
     * 工业化单详情：基本信息 + 该单下已派工序。
     *
     * @param paramId 工业化单 ID
     * @return 单不存在时返回 null
     */
    Map<String, Object> selectDetailWithProcesses(String paramId);
}
