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

    /** 写入变更日志 */
    int insertLog(SysIndParamLog log);

    /** 某参数的变更历史，按时间倒序 */
    List<SysIndParamLog> selectLogs(@Param("paramId") String paramId);
}
