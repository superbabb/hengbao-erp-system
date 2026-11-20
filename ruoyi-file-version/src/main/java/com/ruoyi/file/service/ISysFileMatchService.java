package com.ruoyi.file.service;

import java.util.List;
import java.util.Map;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.file.domain.vo.FolderFileVo;
import com.ruoyi.file.domain.vo.FolderHideVo;
import com.ruoyi.file.domain.vo.FolderMatchVo;

/**
 * 文件夹新旧匹配 Service
 *
 * @author ruoyi
 */
public interface ISysFileMatchService
{
    /** 文件夹清单 */
    List<FolderMatchVo> selectFolderList(boolean onlyUnfinished, boolean onlyOld, String keyword);

    /** 文件夹内的文件（左旧右新由 fileRole 区分） */
    List<FolderFileVo> selectFolderFiles(String folderId);

    /**
     * 1 对 1 匹配：一个旧文件（doc/docx） + 一个新文件（xls/xlsx）建组。
     *
     * @param oldFileId 旧文件 file_id
     * @param newFileId 新文件 file_id
     */
    AjaxResult matchOne(String oldFileId, String newFileId);

    /**
     * 商务标记：选中的文件是旧文件，且没有新版。
     * 一律建 match_type='2' 组，不看后缀 —— 少数旧文件的后缀是 xls/xlsx，但语义仍是旧文件。
     *
     * @param fileId 文件 file_id
     */
    AjaxResult markBusiness(String fileId);

    /**
     * 标新文件：选中的新文件没有旧版需求表，单独成组。
     *
     * @param fileId 新文件（xls/xlsx）file_id
     */
    AjaxResult markNewFile(String fileId);

    /** 解除一个匹配组 */
    AjaxResult unmatch(String matchId);

    /** 某文件夹的概览（标题栏用） */
    Map<String, Object> folderSummary(String folderId);

    /** 根路径下的直接子文件夹，带隐藏标记 */
    List<FolderHideVo> listHideRoots();

    /**
     * 全量覆盖隐藏配置。
     *
     * @param folderIds 要隐藏的根级文件夹 file_id；空集合表示全部恢复显示
     */
    AjaxResult saveHide(List<String> folderIds);
}
