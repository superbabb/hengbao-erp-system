package com.ruoyi.file.service.impl;

import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.uuid.IdUtils;
import com.ruoyi.file.domain.SysProject;
import com.ruoyi.file.domain.vo.SysProjectVo;
import com.ruoyi.file.mapper.SysProjectMapper;
import com.ruoyi.file.service.ISysProjectService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 项目 Service 实现
 *
 * @author ruoyi
 */
@Service
public class SysProjectServiceImpl implements ISysProjectService
{
    private static final Logger log = LoggerFactory.getLogger(SysProjectServiceImpl.class);

    @Autowired
    private SysProjectMapper sysProjectMapper;

    @Override
    public List<SysProjectVo> search(String keyword)
    {
        String kw = keyword == null ? null : keyword.trim();
        if (kw != null && kw.isEmpty())
        {
            kw = null;
        }
        List<SysProjectVo> list = sysProjectMapper.searchCandidates(kw);
        return list == null ? Collections.emptyList() : list;
    }

    @Override
    public List<SysProjectVo> list(SysProject query)
    {
        // projectName 为空串时归为 null，避免 like '%%' 的多余条件
        if (query != null && query.getProjectName() != null)
        {
            String name = query.getProjectName().trim();
            query.setProjectName(name.isEmpty() ? null : name);
        }
        List<SysProjectVo> rows = sysProjectMapper.selectProjectList(query);
        return rows == null ? Collections.emptyList() : rows;
    }

    @Override
    public List<java.util.Map<String, Object>> filesOf(String projectId, String groupCode)
    {
        if (StringUtils.isEmpty(projectId))
        {
            return Collections.emptyList();
        }
        return sysProjectMapper.selectProjectFiles(projectId, groupCode);
    }

    @Override
    public java.util.Map<String, Object> statusOf(String projectId)
    {
        if (StringUtils.isEmpty(projectId))
        {
            return null;
        }
        return sysProjectMapper.selectProjectStatus(projectId);
    }

    @Override
    public List<SysProject> selectByName(String projectName)
    {
        if (StringUtils.isEmpty(projectName))
        {
            return new ArrayList<>();
        }
        return sysProjectMapper.selectByName(projectName.trim());
    }

    @Override
    public java.util.Map<String, Object> latestTaskAttrs(String projectId)
    {
        if (StringUtils.isEmpty(projectId))
        {
            return null;
        }
        return sysProjectMapper.selectLatestTaskAttrs(projectId);
    }

    @Override
    public SysProject resolveByName(String projectName)
    {
        if (StringUtils.isEmpty(projectName))
        {
            log.warn("[Project] 未提供项目名称，本次派发不涉及项目");
            return null;
        }
        String name = projectName.trim();

        /* 1. 同名项目已存在 → 合并到该已有项目 */
        List<SysProject> same = sysProjectMapper.selectByName(name);
        if (same != null && !same.isEmpty())
        {
            if (same.size() > 1)
            {
                log.warn("[Project] 名称「{}」存在 {} 个同名项目，取建得最早的：{}",
                        name, same.size(), same.get(0).getProjectId());
            }
            SysProject exist = same.get(0);
            log.info("[Project] 合并到已有项目：projectId={} projectName={}",
                    exist.getProjectId(), exist.getProjectName());
            return exist;
        }

        /* 2. 无同名项目 → 新建（ID 由后端生成） */
        SysProject p = new SysProject();
        p.setProjectId("PRJ" + IdUtils.fastSimpleUUID());
        p.setProjectName(name);
        p.setDelFlag("0");
        p.setCreateBy(SecurityUtils.getUsername());
        p.setCreateTime(DateUtils.getNowDate());
        sysProjectMapper.insertSysProject(p);
        log.info("[Project] 新建项目：projectId={} projectName={} 用户={}",
                p.getProjectId(), name, p.getCreateBy());
        return p;
    }
}
