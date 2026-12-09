package com.ruoyi.file.mapper;

import java.util.List;

import com.ruoyi.file.domain.SysIndModule;
import org.apache.ibatis.annotations.Param;

/**
 * 工业化模块 Mapper
 *
 * @author ruoyi
 */
public interface SysIndModuleMapper
{
    List<SysIndModule> selectList(SysIndModule query);

    SysIndModule selectById(@Param("moduleId") String moduleId);

    /** 按型号取模块（含 code_hex），工业化单号生成用 */
    SysIndModule selectByCode(@Param("moduleCode") String moduleCode);

    /** 编码是否已被其他模块占用 */
    int countByCodeHex(@Param("codeHex") String codeHex);

    /** 型号是否已被占用；excludeId 用于编辑时排除自身 */
    int countByCode(@Param("moduleCode") String moduleCode, @Param("excludeId") String excludeId);

    /** 该型号被多少条未删除的工业化参数引用 */
    int countParamRef(@Param("moduleCode") String moduleCode);

    /** 启用状态的模块型号计数，下单校验用 */
    int countEnabledByCode(@Param("moduleCode") String moduleCode);

    int insert(SysIndModule module);

    int update(SysIndModule module);

    int softDelete(@Param("moduleId") String moduleId, @Param("updateBy") String updateBy);
}
