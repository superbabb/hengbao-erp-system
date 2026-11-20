package com.ruoyi.file.service.impl;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.SysFileMatch;
import com.ruoyi.file.domain.vo.FolderFileVo;
import com.ruoyi.file.domain.vo.FolderHideVo;
import com.ruoyi.file.domain.vo.FolderMatchVo;
import com.ruoyi.file.mapper.SysFileMatchMapper;
import com.ruoyi.file.service.ISysFileMatchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 文件夹新旧匹配 Service 实现
 * <p>
 * 规则见 doc/计划-工业化参数与匹配.md §7.3：
 * 左列只认 doc/docx，右列只认 xls/xlsx，只能左↔右配；本期 1 对 1。
 *
 * @author ruoyi
 */
@Slf4j
@Service
public class SysFileMatchServiceImpl implements ISysFileMatchService
{
    private static final List<String> OLD_EXTS = Arrays.asList("doc", "docx");
    private static final List<String> NEW_EXTS = Arrays.asList("xls", "xlsx");

    /** match_type：1 新旧配对 / 2 商务（旧文件无新版）/ 3 仅新（新文件无旧版） */
    private static final String TYPE_WITH_OLD = "1";
    private static final String TYPE_BUSINESS = "2";
    private static final String TYPE_NEW_ONLY = "3";

    @Autowired
    private SysFileMatchMapper sysFileMatchMapper;

    @Override
    public List<FolderMatchVo> selectFolderList(boolean onlyUnfinished, boolean onlyOld, String keyword)
    {
        return sysFileMatchMapper.selectFolderList(onlyUnfinished, onlyOld, keyword);
    }

    @Override
    public List<FolderFileVo> selectFolderFiles(String folderId)
    {
        return StringUtils.isEmpty(folderId) ? Collections.emptyList()
                : sysFileMatchMapper.selectFolderFiles(folderId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult matchOne(String oldFileId, String newFileId)
    {
        FolderFileVo oldFile = sysFileMatchMapper.selectFileById(oldFileId);
        FolderFileVo newFile = sysFileMatchMapper.selectFileById(newFileId);
        if (oldFile == null || newFile == null)
        {
            return AjaxResult.error("文件不存在");
        }
        // 只做后缀校验：左必须 doc/docx，右必须 xls/xlsx
        if (!OLD_EXTS.contains(oldFile.getFileType()))
        {
            return AjaxResult.error("左侧只能选 doc/docx 文件");
        }
        if (!NEW_EXTS.contains(newFile.getFileType()))
        {
            return AjaxResult.error("右侧只能选 xls/xlsx 文件");
        }
        if (!StringUtils.equals(oldFile.getFolderId(), newFile.getFolderId()))
        {
            return AjaxResult.error("两个文件不在同一文件夹");
        }
        if (sysFileMatchMapper.countFileTaken(oldFileId) > 0)
        {
            return AjaxResult.error("旧文件已匹配，请先解除");
        }
        if (sysFileMatchMapper.countFileTaken(newFileId) > 0)
        {
            return AjaxResult.error("新文件已处理，请先解除");
        }

        SysFileMatch match = new SysFileMatch();
        match.setMatchId(newId());
        match.setNewFileId(newFileId);
        match.setMatchType(TYPE_WITH_OLD);
        match.setFolderId(oldFile.getFolderId());
        match.setCreateBy(SecurityUtils.getUsername());
        sysFileMatchMapper.insert(match);
        sysFileMatchMapper.bindOldFiles(match.getMatchId(), Collections.singletonList(oldFileId));
        return AjaxResult.success("已匹配");
    }

    /**
     * 商务标记：选中的文件是旧文件，且没有新版。
     * 一律建 match_type='2' 组，new_file_id 留空，文件靠 match_id 挂到组上。
     * 后缀是 xls/xlsx 的少数旧文件也走这里 —— 商务的语义是「无新版」，不看后缀。
     *
     * @param fileId 文件 file_id
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult markBusiness(String fileId)
    {
        FolderFileVo file = sysFileMatchMapper.selectFileById(fileId);
        if (file == null)
        {
            return AjaxResult.error("文件不存在");
        }
        if (sysFileMatchMapper.countFileTaken(fileId) > 0)
        {
            return AjaxResult.error("该文件已处理，请先解除");
        }

        SysFileMatch match = new SysFileMatch();
        match.setMatchId(newId());
        // 商务组没有新文件
        match.setNewFileId(null);
        match.setMatchType(TYPE_BUSINESS);
        match.setFolderId(file.getFolderId());
        match.setCreateBy(SecurityUtils.getUsername());
        sysFileMatchMapper.insert(match);
        sysFileMatchMapper.bindOldFiles(match.getMatchId(), Collections.singletonList(fileId));
        return AjaxResult.success("已标记");
    }

    /**
     * 标新文件：选中的新文件没有旧版需求表。
     * 建一个 match_type='3' 的组，new_file_id 指向它自己，旧文件侧为空。
     *
     * @param fileId 新文件 file_id
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult markNewFile(String fileId)
    {
        FolderFileVo file = sysFileMatchMapper.selectFileById(fileId);
        if (file == null)
        {
            return AjaxResult.error("文件不存在");
        }
        if (!NEW_EXTS.contains(file.getFileType()))
        {
            return AjaxResult.error("只能对 xls/xlsx 文件标新");
        }
        if (sysFileMatchMapper.countFileTaken(fileId) > 0)
        {
            return AjaxResult.error("该文件已处理，请先解除");
        }

        SysFileMatch match = new SysFileMatch();
        match.setMatchId(newId());
        // 组里唯一的成员就是这个新文件本身
        match.setNewFileId(fileId);
        match.setMatchType(TYPE_NEW_ONLY);
        match.setFolderId(file.getFolderId());
        match.setCreateBy(SecurityUtils.getUsername());
        sysFileMatchMapper.insert(match);
        return AjaxResult.success("已标新");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult unmatch(String matchId)
    {
        SysFileMatch match = sysFileMatchMapper.selectById(matchId);
        if (match == null)
        {
            return AjaxResult.error("匹配记录不存在");
        }
        sysFileMatchMapper.unbindByMatchId(matchId);
        sysFileMatchMapper.deleteById(matchId);
        return AjaxResult.success("已解除");
    }

    @Override
    public Map<String, Object> folderSummary(String folderId)
    {
        Map<String, Object> out = new LinkedHashMap<>();
        List<FolderFileVo> files = selectFolderFiles(folderId);
        long oldCnt = files.stream().filter(f -> "old".equals(f.getFileRole())).count();
        long newCnt = files.stream().filter(f -> "new".equals(f.getFileRole())).count();
        long matchedOld = files.stream()
                .filter(f -> "old".equals(f.getFileRole()) && f.getMatchId() != null).count();
        long handledNew = files.stream()
                .filter(f -> "new".equals(f.getFileRole()) && "1".equals(f.getHandled())).count();
        out.put("oldCount", oldCnt);
        out.put("newCount", newCnt);
        out.put("matchedOldCount", matchedOld);
        out.put("handledNewCount", handledNew);
        out.put("done", oldCnt == matchedOld && newCnt == handledNew);
        return out;
    }

    @Override
    public List<FolderHideVo> listHideRoots()
    {
        return sysFileMatchMapper.selectRootFolders();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult saveHide(List<String> folderIds)
    {
        // 全量覆盖：先清空再按勾选项重建
        sysFileMatchMapper.deleteAllHide();
        if (folderIds != null)
        {
            String user = SecurityUtils.getUsername();
            for (String folderId : folderIds)
            {
                if (StringUtils.isEmpty(folderId))
                {
                    continue;
                }
                sysFileMatchMapper.insertHide(newId(), folderId, user);
            }
        }
        return AjaxResult.success("已保存");
    }

    private static String newId()
    {
        return String.valueOf(IdUtil.getSnowflake().nextId());
    }
}
