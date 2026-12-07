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

    /** 挂单：给已存在的单补写绑定的需求表与版本 */
    int updateBind(@Param("paramId") String paramId,
                   @Param("fileId") String fileId,
                   @Param("versionId") String versionId,
                   @Param("updateBy") String updateBy);

    /** 某个版本上已挂的单（同一版本不应挂两张），建单前查重 */
    SysIndParam selectByVersion(@Param("fileId") String fileId,
                                @Param("versionId") String versionId,
                                @Param("excludeId") String excludeId);

    /** 某个组合上已挂的单（同一组合不应挂两张），建单前查重 */
    SysIndParam selectByCombo(@Param("comboId") String comboId,
                              @Param("excludeId") String excludeId);

    /** 未绑定版本的可挂单（历史导入单），用于手动挂单下拉 */
    List<SysIndParam> selectUnbound(@Param("keyword") String keyword);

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
}
