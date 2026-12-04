package com.ruoyi.file.service;

import java.util.List;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.file.domain.SysIndModule;

/**
 * 工业化模块 Service
 *
 * @author ruoyi
 */
public interface ISysIndModuleService
{
    List<SysIndModule> selectList(SysIndModule query);

    /** 启用状态的模块，供工业化单下单下拉使用 */
    List<SysIndModule> selectOptions();

    SysIndModule selectById(String moduleId);

    /** 新增；型号重复时拒绝 */
    AjaxResult insertModule(SysIndModule module);

    /** 编辑；改型号时校验重复 */
    AjaxResult updateModule(SysIndModule module);

    /** 逻辑删；已被工业化参数引用时拒绝 */
    AjaxResult deleteModule(String moduleId);
}
