package com.ruoyi.file.mapper;

import java.util.List;

import com.ruoyi.file.domain.SysIndProdTask;
import org.apache.ibatis.annotations.Param;

/**
 * 工业化单与开发任务的关联 Mapper
 *
 * @author ruoyi
 */
public interface SysIndProdTaskMapper
{
    /** 任务挂的工业化单；未关联返回 null */
    SysIndProdTask selectByTaskId(@Param("taskId") Long taskId);

    /** 按「派发记录 + 需求表」定位单；派发页查当前单用 */
    SysIndProdTask selectByAssignAndFile(@Param("assignId") String assignId,
                                         @Param("fileId") String fileId);

    /** 某工业化单下的全部任务，按创建时间倒序 */
    List<SysIndProdTask> selectByParamId(@Param("paramId") String paramId);

    int countByTaskId(@Param("taskId") Long taskId);

    int insert(SysIndProdTask row);

    /**
     * 改绑：同一任务换成另一张单（派发页「换工业化单」）。
     * 改了必须同步，否则页面显示的单与结单口径不一致。
     */
    int rebindTask(@Param("taskId") Long taskId,
                   @Param("paramId") String paramId,
                   @Param("dataType") String dataType);

    int deleteByTaskId(@Param("taskId") Long taskId);

    /** 该版本下未挂单的工业化任务；该版本只有一张单时自动收拢 */
    List<Long> selectUnboundIndustrialTasks(@Param("fileId") String fileId,
                                            @Param("versionId") String versionId);

    /** 该单已派工序数；大于 0 时不允许再改数据类型 */
    int countProcessByParam(@Param("paramId") String paramId);

    /** 该单未结单任务数 */
    int countOpenTaskByParam(@Param("paramId") String paramId);

    /** 还没派工序时，把绑定行上的数据类型改成与单一致 */
    int updateDataTypeByParam(@Param("paramId") String paramId,
                              @Param("dataType") String dataType);
}
