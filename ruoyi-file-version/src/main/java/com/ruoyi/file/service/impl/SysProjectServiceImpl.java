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
 * 项目 Service 实现（C-b / 2026-10-13）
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
    public List<String> pendingFilesOf(String projectId, String groupCode)
    {
        if (StringUtils.isEmpty(projectId) || StringUtils.isEmpty(groupCode))
        {
            return Collections.emptyList();
        }
        List<String> ids = sysProjectMapper.selectDispatchableProjectFiles(projectId, groupCode);
        return ids == null ? Collections.emptyList() : ids;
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
    public SysProject resolveOrCreate(String projectId, String projectName)
    {
        // 1. 选了已有项目 → 归入它，名称以库里的为准（用户输入可能只是检索片段）
        if (StringUtils.isNotEmpty(projectId))
        {
            SysProject exist = sysProjectMapper.selectSysProjectById(projectId);
            if (exist != null)
            {
                return exist;
            }
            // 项目 ID 存在但查不到（被删/脏数据）→ 落回按名称新建，不阻断派发
            log.warn("[Project] 传入的 projectId 查不到，按名称处理：projectId={} projectName={}", projectId, projectName);
        }

        // 2. 没给项目名 → 本次派发不涉及项目
        if (StringUtils.isEmpty(projectName))
        {
            return null;
        }

        // 3. 新建。允许重名 —— 不做查重拦截（同名是否归入由前端候选选择决定）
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
}
