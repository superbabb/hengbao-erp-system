package com.ruoyi.file.service.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.SysIndChecklist;
import com.ruoyi.file.domain.SysIndChecklistFile;
import com.ruoyi.file.domain.SysIndParam;
import com.ruoyi.file.mapper.SysIndChecklistMapper;
import com.ruoyi.file.mapper.SysIndParamMapper;
import com.ruoyi.file.service.ISysIndChecklistService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工业化检查表 Service 实现
 *
 * @author ruoyi
 */
@Service
public class SysIndChecklistServiceImpl implements ISysIndChecklistService
{
    /** 开发人员提交的检查表来源标记 */
    private static final String SOURCE_DEV = "dev";

    @Autowired
    private SysIndChecklistMapper sysIndChecklistMapper;

    @Autowired
    private SysIndParamMapper sysIndParamMapper;

    @Override
    public List<SysIndChecklist> selectByOrder(String paramId, String industrialCode)
    {
        if (StringUtils.isNotEmpty(paramId))
        {
            List<SysIndChecklist> rows = sysIndChecklistMapper.selectByParamId(paramId);
            if (!rows.isEmpty())
            {
                return rows;
            }
        }
        if (StringUtils.isNotEmpty(industrialCode))
        {
            return sysIndChecklistMapper.selectByIndustrialCode(industrialCode);
        }
        return Collections.emptyList();
    }

    @Override
    public List<SysIndChecklistFile> selectFiles(String checklistId)
    {
        if (StringUtils.isEmpty(checklistId))
        {
            return Collections.emptyList();
        }
        return sysIndChecklistMapper.selectFiles(checklistId);
    }

    @Override
    public List<SysIndChecklistFile> selectFilesByOrder(String paramId)
    {
        if (StringUtils.isEmpty(paramId))
        {
            return Collections.emptyList();
        }
        return sysIndChecklistMapper.selectFilesByParamId(paramId);
    }

    /**
     * 保存开发人员提交的 SVN 地址。
     * 每个工业化单固定一条 source=dev 的检查表，再次提交时追加到已有内容后面：
     * 已存在同地址的跳过，序号接在现有最大序号后，不删旧行。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int saveDevFiles(String paramId, List<String> svnUrls, String operBy)
    {
        if (StringUtils.isEmpty(paramId) || svnUrls == null || svnUrls.isEmpty())
        {
            return 0;
        }
        // 去空白、去重，保持填写顺序
        List<String> urls = new ArrayList<>();
        for (String u : svnUrls)
        {
            String s = StringUtils.trim(u);
            if (StringUtils.isNotEmpty(s) && !urls.contains(s))
            {
                urls.add(s);
            }
        }
        if (urls.isEmpty())
        {
            return 0;
        }

        String checkCode = devCheckCode(paramId);
        SysIndChecklist exist = sysIndChecklistMapper.selectByCheckCode(checkCode);
        String checklistId = exist == null ? newId() : exist.getChecklistId();

        // 已有地址与最大序号：本次只追加不覆盖，已存过的地址跳过
        List<String> existUrls = new ArrayList<>();
        int nextSeq = 1;
        if (exist != null)
        {
            List<SysIndChecklistFile> old = sysIndChecklistMapper.selectFiles(checklistId);
            if (old != null)
            {
                for (SysIndChecklistFile o : old)
                {
                    if (StringUtils.isNotEmpty(o.getSvnUrl()))
                    {
                        existUrls.add(o.getSvnUrl());
                    }
                    if (o.getSortNo() != null && o.getSortNo() >= nextSeq)
                    {
                        nextSeq = o.getSortNo() + 1;
                    }
                }
            }
        }

        if (exist == null)
        {
            SysIndParam order = sysIndParamMapper.selectById(paramId);
            SysIndChecklist row = new SysIndChecklist();
            row.setChecklistId(checklistId);
            row.setCheckCode(checkCode);
            row.setParamId(paramId);
            row.setSource(SOURCE_DEV);
            row.setCreateBy(operBy);
            if (order != null)
            {
                row.setIndustrialCode(order.getIndustrialCode());
                row.setSourceProductId(order.getIndustrialCode());
                row.setReqFileName(order.getReqFileName());
                row.setChipModel(order.getChipModel());
                row.setDataType(order.getDataType());
            }
            sysIndChecklistMapper.insertChecklist(row);
        }

        List<SysIndChecklistFile> files = new ArrayList<>();
        for (String url : urls)
        {
            if (existUrls.contains(url))
            {
                continue;
            }
            SysIndChecklistFile f = new SysIndChecklistFile();
            f.setFileId(newId());
            f.setChecklistId(checklistId);
            f.setCheckCode(checkCode);
            f.setSvnUrl(url);
            f.setFileName(fileNameOf(url));
            f.setSortNo(nextSeq++);
            files.add(f);
        }
        if (files.isEmpty())
        {
            return 0;
        }
        sysIndChecklistMapper.batchInsertFiles(files);
        return files.size();
    }

    /** 追加一条附件：单上没有开发检查表时现建一条，地址重复不写入 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int addFile(String paramId, String fileName, String svnUrl, String operBy)
    {
        if (StringUtils.isEmpty(paramId) || StringUtils.isEmpty(svnUrl))
        {
            return 0;
        }
        String checkCode = devCheckCode(paramId);
        SysIndChecklist exist = sysIndChecklistMapper.selectByCheckCode(checkCode);
        String checklistId = exist == null ? newId() : exist.getChecklistId();

        List<String> existUrls = new ArrayList<>();
        int nextSeq = 1;
        if (exist != null)
        {
            List<SysIndChecklistFile> old = sysIndChecklistMapper.selectFiles(checklistId);
            if (old != null)
            {
                for (SysIndChecklistFile o : old)
                {
                    if (StringUtils.isNotEmpty(o.getSvnUrl()))
                    {
                        existUrls.add(o.getSvnUrl());
                    }
                    if (o.getSortNo() != null && o.getSortNo() >= nextSeq)
                    {
                        nextSeq = o.getSortNo() + 1;
                    }
                }
            }
        }
        if (existUrls.contains(svnUrl))
        {
            return 0;
        }

        if (exist == null)
        {
            SysIndParam order = sysIndParamMapper.selectById(paramId);
            SysIndChecklist row = new SysIndChecklist();
            row.setChecklistId(checklistId);
            row.setCheckCode(checkCode);
            row.setParamId(paramId);
            row.setSource(SOURCE_DEV);
            row.setCreateBy(operBy);
            if (order != null)
            {
                row.setIndustrialCode(order.getIndustrialCode());
                row.setSourceProductId(order.getIndustrialCode());
                row.setReqFileName(order.getReqFileName());
                row.setChipModel(order.getChipModel());
                row.setDataType(order.getDataType());
            }
            sysIndChecklistMapper.insertChecklist(row);
        }

        SysIndChecklistFile f = new SysIndChecklistFile();
        f.setFileId(newId());
        f.setChecklistId(checklistId);
        f.setCheckCode(checkCode);
        f.setSvnUrl(svnUrl);
        f.setFileName(StringUtils.isEmpty(fileName) ? fileNameOf(svnUrl) : fileName);
        f.setSortNo(nextSeq);
        return sysIndChecklistMapper.batchInsertFiles(java.util.Collections.singletonList(f));
    }

    @Override
    public int updateFile(String fileId, String fileName, String svnUrl)
    {
        if (StringUtils.isEmpty(fileId) || StringUtils.isEmpty(svnUrl))
        {
            return 0;
        }
        String name = StringUtils.isEmpty(fileName) ? fileNameOf(svnUrl) : fileName;
        return sysIndChecklistMapper.updateFile(fileId, name, svnUrl);
    }

    @Override
    public int deleteFile(String fileId)
    {
        if (StringUtils.isEmpty(fileId))
        {
            return 0;
        }
        return sysIndChecklistMapper.softDeleteFile(fileId);
    }

    /**
     * 开发提交的检查表编号：由单 ID 派生，保证一单一条且长度不超 20。    /**
     * 开发提交的检查表编号：由单 ID 派生，保证一单一条且长度不超 20。
     * 单 ID 是雪花号或测试造号，取末尾 17 位足以区分。
     */
    private String devCheckCode(String paramId)
    {
        String tail = paramId.length() > 17 ? paramId.substring(paramId.length() - 17) : paramId;
        return "DEV" + tail;
    }

    /** 地址末段作为文件名；无末段时整串兜底 */
    private String fileNameOf(String url)
    {
        String s = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        int i = s.lastIndexOf('/');
        String name = i >= 0 ? s.substring(i + 1) : s;
        return StringUtils.isEmpty(name) ? url : name;
    }

    private String newId()
    {
        return String.valueOf(IdUtil.getSnowflake().nextId());
    }
}
