package com.ruoyi.file.service.impl;

import java.util.List;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.SysIndModule;
import com.ruoyi.file.mapper.SysIndModuleMapper;
import com.ruoyi.file.service.ISysIndModuleService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工业化模块 Service 实现
 *
 * @author ruoyi
 */
@Service
public class SysIndModuleServiceImpl implements ISysIndModuleService
{
    @Autowired
    private SysIndModuleMapper sysIndModuleMapper;

    @Override
    public List<SysIndModule> selectList(SysIndModule query)
    {
        return sysIndModuleMapper.selectList(query == null ? new SysIndModule() : query);
    }

    @Override
    public List<SysIndModule> selectOptions()
    {
        SysIndModule query = new SysIndModule();
        query.setStatus("0");
        return sysIndModuleMapper.selectList(query);
    }

    @Override
    public SysIndModule selectById(String moduleId)
    {
        return StringUtils.isEmpty(moduleId) ? null : sysIndModuleMapper.selectById(moduleId);
    }

    @Override
    @Transactional
    public AjaxResult insertModule(SysIndModule module)
    {
        if (module == null)
        {
            return AjaxResult.error("参数为空");
        }
        String code = trim(module.getModuleCode());
        if (StringUtils.isEmpty(code))
        {
            return AjaxResult.error("请填写模块型号");
        }
        if (sysIndModuleMapper.countByCode(code, null) > 0)
        {
            return AjaxResult.error("模块型号已存在：" + code);
        }
        module.setModuleId(newId());
        module.setModuleCode(code);
        if (StringUtils.isEmpty(module.getModuleName()))
        {
            module.setModuleName(code);
        }
        if (StringUtils.isEmpty(module.getStatus()))
        {
            module.setStatus("0");
        }
        if (module.getSortNo() == null)
        {
            module.setSortNo(0);
        }
        module.setCreateBy(SecurityUtils.getUsername());
        sysIndModuleMapper.insert(module);
        return AjaxResult.success(module);
    }

    @Override
    @Transactional
    public AjaxResult updateModule(SysIndModule module)
    {
        if (module == null || StringUtils.isEmpty(module.getModuleId()))
        {
            return AjaxResult.error("参数不存在");
        }
        SysIndModule old = sysIndModuleMapper.selectById(module.getModuleId());
        if (old == null || "1".equals(old.getDelFlag()))
        {
            return AjaxResult.error("参数不存在");
        }
        if (module.getModuleCode() != null)
        {
            String code = trim(module.getModuleCode());
            if (StringUtils.isEmpty(code))
            {
                return AjaxResult.error("请填写模块型号");
            }
            if (!code.equals(old.getModuleCode())
                    && sysIndModuleMapper.countByCode(code, old.getModuleId()) > 0)
            {
                return AjaxResult.error("模块型号已存在：" + code);
            }
            module.setModuleCode(code);
        }
        module.setUpdateBy(SecurityUtils.getUsername());
        sysIndModuleMapper.update(module);
        return AjaxResult.success();
    }

    @Override
    @Transactional
    public AjaxResult deleteModule(String moduleId)
    {
        SysIndModule old = sysIndModuleMapper.selectById(moduleId);
        if (old == null || "1".equals(old.getDelFlag()))
        {
            return AjaxResult.error("参数不存在");
        }
        int ref = sysIndModuleMapper.countParamRef(old.getModuleCode());
        if (ref > 0)
        {
            return AjaxResult.error("该模块已被 " + ref + " 条工业化单引用，不能删除");
        }
        sysIndModuleMapper.softDelete(moduleId, SecurityUtils.getUsername());
        return AjaxResult.success();
    }

    private static String trim(String v)
    {
        return v == null ? null : v.trim();
    }

    private static String newId()
    {
        return String.valueOf(IdUtil.getSnowflake().nextId());
    }
}
