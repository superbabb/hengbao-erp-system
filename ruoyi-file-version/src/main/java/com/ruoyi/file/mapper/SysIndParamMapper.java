package com.ruoyi.file.mapper;

import java.util.List;

import com.ruoyi.file.domain.SysIndParam;
import com.ruoyi.file.domain.SysIndParamLog;
import org.apache.ibatis.annotations.Param;

/**
 * 工业化参数总表 Mapper
 *
 * @author ruoyi
 */
public interface SysIndParamMapper
{
    SysIndParam selectById(@Param("paramId") String paramId);

    /** 按工业化编号查未删除行 */
    SysIndParam selectByCode(@Param("industrialCode") String industrialCode);

    /** 按五要素键查未删除行，导入幂等用 */
    SysIndParam selectByKey5(@Param("chipModel") String chipModel,
                             @Param("dataType") String dataType,
                             @Param("reqFileName") String reqFileName,
                             @Param("specName") String specName,
                             @Param("industrialCode") String industrialCode);

    /**
     * 该文件是否已导入过。用导入日志里记的文件指纹比对，防重复导入。
     */
    int countImportByHash(@Param("fileHash") String fileHash);

    List<SysIndParam> selectList(SysIndParam query);

    int insert(SysIndParam param);

    int update(SysIndParam param);

    int softDelete(@Param("paramId") String paramId, @Param("updateBy") String updateBy);

    /** 改休眠状态；status 1 时同时写 sleep_by / sleep_time */
    int updateSleepState(@Param("paramId") String paramId,
                         @Param("status") String status,
                         @Param("sleepBy") String sleepBy,
                         @Param("updateBy") String updateBy);

    /** 该单下已上传的检查表工序数；休眠前要求大于 0 */
    int countChecklistUploaded(@Param("paramId") String paramId);

    /** 回写组包名到工业化单 */
    int updatePackageNameByParamId(@Param("paramId") String paramId,
                                   @Param("packageName") String packageName);

    /** 组包提交时回写工业化编号 */
    int updateIndustrialCodeByParamId(@Param("paramId") String paramId,
                                      @Param("industrialCode") String industrialCode,
                                      @Param("updateBy") String updateBy);

    /** 挂单：给已存在的单补写绑定的需求表与版本 */
    int updateBind(@Param("paramId") String paramId,
                   @Param("fileId") String fileId,
                   @Param("versionId") String versionId,
                   @Param("updateBy") String updateBy);

    /** 该版本下的单；一个版本可有多个单（不同模块 / 数据类型），取最新一张 */
    SysIndParam selectByVersion(@Param("fileId") String fileId,
                                @Param("versionId") String versionId,
                                @Param("excludeId") String excludeId);

    /** 该版本下除自身外还有几张未删除的单 */
    int countByVersion(@Param("fileId") String fileId,
                       @Param("versionId") String versionId,
                       @Param("excludeId") String excludeId);

    /**
     * 按三要素查重：需求表（含版本）/ 组合 + 模块 + 数据类型。
     * <p>
     * 三者全部重合才视为重复；同表不同模块或不同数据类型可以各建一张单。
     * 组合单按 comboId 判定，其余按 fileId + versionId。
     *
     * @param fileId    需求表 ID；组合单传 null
     * @param versionId 需求表版本 ID；组合单传 null
     * @param comboId   需求组合 ID；单表传 null
     * @param chipModel 模块型号
     * @param dataType  数据类型
     * @param excludeId 需排除的 paramId（编辑时排除自身）；新建传 null
     * @return 命中的单；无重复返回 null
     */
    SysIndParam selectByTriple(@Param("fileId") String fileId,
                               @Param("versionId") String versionId,
                               @Param("comboId") String comboId,
                               @Param("chipModel") String chipModel,
                               @Param("dataType") String dataType,
                               @Param("excludeId") String excludeId);

    /** 某个组合上已挂的单，取最新一张（建单查重走 selectByTriple） */
    SysIndParam selectByCombo(@Param("comboId") String comboId,
                              @Param("excludeId") String excludeId);

    /** 未绑定版本的可挂单（历史导入单），用于手动挂单下拉 */
    List<SysIndParam> selectUnbound(@Param("keyword") String keyword);

    /** 未结束的工业化单：待分派页工业化组列表用 */
    List<SysIndParam> selectUnfinishedOrders();

    /**
     * 已派到工业化组、尚未建单的需求表版本。
     * 返回行的 paramId 带 P: 前缀，不是真实单号。
     */
    List<SysIndParam> selectPendingOrders();

    /** 已派到工业化组的需求表（表级）：含已有单的与旧方式已派过任务的 */
    List<SysIndParam> selectAssignedFiles();

    /**
     * 已绑版本的可派单，供待派发页选单下拉。
     *
     * @param keyword 编号 / 模块 / 需求表名 模糊匹配
     * @param fileId  需求表 ID；非空时只返回该表下已挂的单
     * @return 可派单列表
     */
    List<SysIndParam> selectBound(@Param("keyword") String keyword,
                                  @Param("fileId") String fileId);

    /** 写入变更日志 */
    int insertLog(SysIndParamLog log);

    /** 某参数的变更历史，按时间倒序 */
    List<SysIndParamLog> selectLogs(@Param("paramId") String paramId);

    /**
     * 某模块编码下已用的最大序号。
     * 历史单号是 14 位（前缀2+模块8+序号4），新单号是 15 位（前缀2+预留1+模块8+序号4），
     * 两者模块段起位不同，两种都要算，否则新单号可能与历史重码。
     *
     * @param codeHex 8 位模块编码
     * @return 最大序号；没有可用行时返回 null
     */
    Integer selectMaxTailByCodeHex(@Param("codeHex") String codeHex);

    /** 某模块编码在已有单号里被用过几次（14 位与 15 位两种结构都算） */
    int countByCodeHexInOrders(@Param("codeHex") String codeHex);
}
