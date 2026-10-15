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
    public SysProject resolveOrCreate(String projectId, String projectName, boolean createNew)
    {
        /* 1. 新建项目：项目名为空时返回 null；ID 由后端生成，允许重名 */
        if (createNew)
        {
            if (StringUtils.isEmpty(projectName))
            {
                log.warn("[Project] 勾选了新建项目但未给名称，按「不涉及项目」处理");
                return null;
            }
            String name = projectName.trim();
            SysProject p = new SysProject();
            p.setProjectId("PRJ" + IdUtils.fastSimpleUUID());
            p.setProjectName(name);
            p.setDelFlag("0");
            p.setCreateBy(SecurityUtils.getUsername());
            p.setCreateTime(DateUtils.getNowDate());
            sysProjectMapper.insertSysProject(p);
            log.info("[Project] 新建项目：projectId={} projectName={} 用户={}", p.getProjectId(), name, p.getCreateBy());
            return p;
        }

        /* 2. 归入已有项目：未指定项目 ID 或项目不存在时返回 null */
        if (StringUtils.isEmpty(projectId))
        {
            log.warn("[Project] 未勾选新建且未指定项目 ID，不归入任何项目：projectName={}", projectName);
            return null;
        }
        SysProject exist = sysProjectMapper.selectSysProjectById(projectId);
        if (exist == null)
        {
            log.warn("[Project] 指定的项目不存在（已删或脏数据），本次不归入：projectId={}", projectId);
            return null;
        }
        return exist;
    }
}
