package com.ruoyi.file.mapper;

import java.util.List;

import com.ruoyi.file.domain.SysIndProduction;
import com.ruoyi.file.domain.SysIndProductionCode;
import org.apache.ibatis.annotations.Param;

/**
 * 工业化生产单 Mapper
 *
 * @author ruoyi
 */
public interface SysIndProductionMapper
{
    SysIndProduction selectById(@Param("productionId") String productionId);

    /**
     * 按三要素查未删除生产单。
     * <p>
     * fileId 非空按 file_id 认需求表，为空按 req_key 认（历史导入未绑定文件的情况）。
     */
    SysIndProduction selectByKey3(@Param("fileId") String fileId,
                                  @Param("reqKey") String reqKey,
                                  @Param("chipModel") String chipModel,
                                  @Param("dataType") String dataType);

    /** 按任务查生产单（1:1） */
    SysIndProduction selectByTaskId(@Param("taskId") Long taskId);

    List<SysIndProduction> selectList(SysIndProduction query);

    /** 休眠管理页：只查已休眠的 */
    List<SysIndProduction> selectSleeping(@Param("reqKey") String reqKey,
                                          @Param("chipModel") String chipModel,
                                          @Param("dataType") String dataType);

    /** 某需求表下的全部生产单 */
    List<SysIndProduction> selectByFileId(@Param("fileId") String fileId);

    int insert(SysIndProduction p);

    int update(SysIndProduction p);

    /** 改状态；sourceStatus 非空时只在该状态下才改，用于并发保护 */
    int updateStatus(@Param("productionId") String productionId,
                     @Param("status") String status,
                     @Param("sourceStatus") String sourceStatus,
                     @Param("updateBy") String updateBy);

    /** 休眠：状态置 25 并记录原因 */
    int markSleep(@Param("productionId") String productionId,
                  @Param("pauseReason") String pauseReason,
                  @Param("operBy") String operBy);

    /** 重启：状态 25 → 20，清空休眠原因 */
    int markResume(@Param("productionId") String productionId,
                   @Param("operBy") String operBy);

    /** 完成：状态置 40 并记录完成时间 */
    int markDone(@Param("productionId") String productionId,
                 @Param("operBy") String operBy);

    /** 记录组包输出的包名 */
    int updatePackageName(@Param("productionId") String productionId,
                          @Param("packageName") String packageName,
                          @Param("updateBy") String updateBy);

    /** 挂上任务 */
    int bindTask(@Param("productionId") String productionId,
                 @Param("taskId") Long taskId,
                 @Param("productionNo") String productionNo,
                 @Param("updateBy") String updateBy);

    int softDelete(@Param("productionId") String productionId,
                   @Param("updateBy") String updateBy);

    /* =============== 子表：工业化编号 =============== */

    List<SysIndProductionCode> selectCodes(@Param("productionId") String productionId);

    int insertCode(SysIndProductionCode code);

    int deleteCodes(@Param("productionId") String productionId);

    /** 按工业化编号反查生产单，建单时判断该编号是否已被占用 */
    List<SysIndProductionCode> selectCodesByCode(@Param("industrialCode") String industrialCode);
}
