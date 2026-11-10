package com.ruoyi.file.service.impl;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import cn.hutool.core.util.IdUtil;
import com.github.pagehelper.PageHelper;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.file.domain.FileDict;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.mapper.FileDictMapper;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.service.IFileVersionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 文件与版本标签的维护，含文件夹标签的下行级联。
 */
@Component
public class FileTagHandler {

    @Autowired
    private FileDictMapper fileDictMapper;

    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private IFileVersionService fileVersionService;

    /**
     * 保存文件标签（全量覆盖）
     *
     * @param fileId 文件ID
     * @param tags   标签值列表
     * @return 结果
     */
    public int saveFileTags(String fileId, List<String> tags) {
        if (fileId == null || fileId.isEmpty()) {
            return 0;
        }
        // 仅覆盖“文件级”标签（文件夹标签 / 无当前版本时的兜底），不触碰版本级标签
        fileDictMapper.deleteFileLevelDictByFileId(fileId);
        if (tags == null || tags.isEmpty()) {
            return 0;
        }
        String username = SecurityUtils.getUsername();
        Date now = DateUtils.getNowDate();
        Set<String> seen = new HashSet<>();
        List<FileDict> list = new ArrayList<>();
        for (String tag : tags) {
            if (tag == null || tag.trim().isEmpty()) {
                continue;
            }
            String v = tag.trim();
            if (!seen.add(v)) {
                continue;
            }
            FileDict fd = new FileDict();
            fd.setFileTagId(String.valueOf(IdUtil.getSnowflake().nextId()));
            fd.setFileId(fileId);
            fd.setDictValue(v);
            fd.setCreateBy(username);
            fd.setCreateTime(now);
            list.add(fd);
        }
        return list.isEmpty() ? 0 : fileDictMapper.batchInsertFileDict(list);
    }

    /**
     * 保存版本标签（全量覆盖，仅作用于指定版本）
     *
     * @param versionId 版本ID
     * @param fileId    文件ID
     * @param tags      标签值列表
     * @return 结果
     */
    public int saveVersionTags(String versionId, String fileId, List<String> tags) {
        if (versionId == null || versionId.isEmpty()) {
            return 0;
        }
        fileDictMapper.deleteFileDictByVersionId(versionId);
        if (tags == null || tags.isEmpty()) {
            return 0;
        }
        String username = SecurityUtils.getUsername();
        Date now = DateUtils.getNowDate();
        Set<String> seen = new HashSet<>();
        List<FileDict> list = new ArrayList<>();
        for (String tag : tags) {
            if (tag == null || tag.trim().isEmpty()) {
                continue;
            }
            String v = tag.trim();
            if (!seen.add(v)) {
                continue;
            }
            FileDict fd = new FileDict();
            fd.setFileTagId(String.valueOf(IdUtil.getSnowflake().nextId()));
            fd.setFileId(fileId);
            fd.setVersionId(versionId);
            fd.setDictValue(v);
            fd.setCreateBy(username);
            fd.setCreateTime(now);
            list.add(fd);
        }
        return list.isEmpty() ? 0 : fileDictMapper.batchInsertFileDict(list);
    }

    /**
     * 查询文件的有效标签：版本级标签为空时取文件级标签
     *
     * @param fileId 文件ID
     * @return 标签值列表
     */
    public List<String> selectFileTags(String fileId) {
        List<String> tags = fileDictMapper.selectEffectiveTagsByFileId(fileId);
        if (tags == null || tags.isEmpty()) {
            // 无当前版本时（如文件夹）取文件级标签
            tags = fileDictMapper.selectDictValuesByFileId(fileId);
        }
        return tags;
    }

    /**
     * 查询指定版本的标签值列表
     *
     * @param versionId 版本ID
     * @return 标签值列表
     */
    public List<String> selectVersionTags(String versionId) {
        return fileDictMapper.selectDictValuesByVersionId(versionId);
    }

    /**
     * 设置文件夹标签并级联到所有子文件/子文件夹（新增的向下追加，移除的向下删除）
     *
     * @param folderId 文件夹ID
     * @param tags     标签值列表
     * @return 结果
     */
    @Transactional
    public int saveFolderTagsWithCascade(String folderId, List<String> tags) {
        // 1. 计算本次新增/移除的标签（与现有标签的差集）
        List<String> oldTags = fileDictMapper.selectDictValuesByFileId(folderId);
        Set<String> oldSet = oldTags == null ? new HashSet<>() : new HashSet<>(oldTags);
        List<String> addedTags = new ArrayList<>();
        if (tags != null) {
            for (String tag : tags) {
                if (tag != null && !tag.trim().isEmpty() && !oldSet.contains(tag.trim())) {
                    addedTags.add(tag.trim());
                }
            }
        }
        Set<String> newSet = new HashSet<>();
        if (tags != null) {
            for (String tag : tags) {
                if (tag != null && !tag.trim().isEmpty()) {
                    newSet.add(tag.trim());
                }
            }
        }
        List<String> removedTags = new ArrayList<>();
        for (String old : oldSet) {
            if (!newSet.contains(old)) {
                removedTags.add(old);
            }
        }

        // 2. 保存文件夹自身的标签（全量覆盖）
        int count = saveFileTags(folderId, tags);

        // 3. 级联：先删除被移除的标签，再追加新增标签（dict_value 比较不区分大小写，反序会误删本次新增）
        if (!removedTags.isEmpty()) {
            cascadeRemoveTags(folderId, removedTags);
        }
        if (!addedTags.isEmpty()) {
            cascadeAddTags(folderId, addedTags);
        }
        return count;
    }

    /**
     * 递归给指定文件夹下的所有子项（含子文件夹递归）追加缺失的标签
     *
     * @param parentFolderId 父文件夹ID
     * @param tags           需要追加的标签值列表
     */
    private void cascadeAddTags(String parentFolderId, List<String> tags) {
        // 清除可能残留的分页参数，确保递归查询能获取全部子项
        PageHelper.clearPage();
        FileManage query = new FileManage();
        query.setParentId(parentFolderId);
        List<FileManage> children = fileManageMapper.selectFileManageList(query);
        if (children == null || children.isEmpty()) {
            return;
        }
        for (FileManage child : children) {
            if ("1".equals(child.getIsFolder())) {
                // 子文件夹：标签记在文件级（并继续向下递归）
                addMissingFileTags(child.getFileId(), tags);
                cascadeAddTags(child.getFileId(), tags);
            } else {
                // 子文件：写入其“当前版本”的版本级标签
                addMissingVersionTags(child.getFileId(), tags);
            }
        }
    }

    /**
     * 追加文件/文件夹缺失的“文件级”标签（不删除已有标签）
     *
     * @param fileId 文件/文件夹ID
     * @param tags   需要追加的标签值列表
     */
    private void addMissingFileTags(String fileId, List<String> tags) {
        if (fileId == null || fileId.isEmpty() || tags == null || tags.isEmpty()) {
            return;
        }
        List<String> existing = fileDictMapper.selectDictValuesByFileId(fileId);
        Set<String> existingSet = existing == null ? new HashSet<>() : new HashSet<>(existing);
        String username = SecurityUtils.getUsername();
        Date now = DateUtils.getNowDate();
        List<FileDict> toInsert = new ArrayList<>();
        for (String tag : tags) {
            if (tag == null || tag.trim().isEmpty() || existingSet.contains(tag.trim())) {
                continue;
            }
            FileDict fd = new FileDict();
            fd.setFileTagId(String.valueOf(IdUtil.getSnowflake().nextId()));
            fd.setFileId(fileId);
            fd.setDictValue(tag.trim());
            fd.setCreateBy(username);
            fd.setCreateTime(now);
            toInsert.add(fd);
            existingSet.add(tag.trim());
        }
        if (!toInsert.isEmpty()) {
            fileDictMapper.batchInsertFileDict(toInsert);
        }
    }

    /**
     * 追加文件“当前版本”缺失的版本级标签（不删除已有标签）；无当前版本时回退文件级
     *
     * @param fileId 文件ID
     * @param tags   需要追加的标签值列表
     */
    private void addMissingVersionTags(String fileId, List<String> tags) {
        if (fileId == null || fileId.isEmpty() || tags == null || tags.isEmpty()) {
            return;
        }
        FileVersion current = fileVersionService.selectCurrentVersionByFileId(fileId);
        if (current == null) {
            addMissingFileTags(fileId, tags);
            return;
        }
        String versionId = current.getVersionId();
        List<String> existing = fileDictMapper.selectDictValuesByVersionId(versionId);
        Set<String> existingSet = existing == null ? new HashSet<>() : new HashSet<>(existing);
        String username = SecurityUtils.getUsername();
        Date now = DateUtils.getNowDate();
        List<FileDict> toInsert = new ArrayList<>();
        for (String tag : tags) {
            if (tag == null || tag.trim().isEmpty() || existingSet.contains(tag.trim())) {
                continue;
            }
            FileDict fd = new FileDict();
            fd.setFileTagId(String.valueOf(IdUtil.getSnowflake().nextId()));
            fd.setFileId(fileId);
            fd.setVersionId(versionId);
            fd.setDictValue(tag.trim());
            fd.setCreateBy(username);
            fd.setCreateTime(now);
            toInsert.add(fd);
            existingSet.add(tag.trim());
        }
        if (!toInsert.isEmpty()) {
            fileDictMapper.batchInsertFileDict(toInsert);
        }
    }

    /**
     * 递归从指定文件夹下的所有子项（含子文件夹递归）删除指定标签，没有则跳过
     *
     * @param parentFolderId 父文件夹ID
     * @param tags           需要删除的标签值列表
     */
    private void cascadeRemoveTags(String parentFolderId, List<String> tags) {
        // 清除可能残留的分页参数，确保递归查询能获取全部子项
        PageHelper.clearPage();
        FileManage query = new FileManage();
        query.setParentId(parentFolderId);
        List<FileManage> children = fileManageMapper.selectFileManageList(query);
        if (children == null || children.isEmpty()) {
            return;
        }
        for (FileManage child : children) {
            if ("1".equals(child.getIsFolder())) {
                // 子文件夹：标签记在文件级（并继续向下递归）
                removeFileLevelTags(child.getFileId(), tags);
                cascadeRemoveTags(child.getFileId(), tags);
            } else {
                // 子文件：删除当前版本级与文件级标签
                removeVersionTags(child.getFileId(), tags);
            }
        }
    }

    /**
     * 按标签值删除文件/文件夹的“文件级”标签
     *
     * @param fileId 文件/文件夹ID
     * @param tags   需要删除的标签值列表
     */
    private void removeFileLevelTags(String fileId, List<String> tags) {
        if (fileId == null || fileId.isEmpty() || tags == null || tags.isEmpty()) {
            return;
        }
        fileDictMapper.deleteFileLevelDictByValues(fileId, tags);
    }

    /**
     * 按标签值删除文件的版本级标签与文件级标签。
     * 文件标签展示口径是当前版本级优先、无版本级时回退文件级，两级都删才不会从回退口径重新出现。
     *
     * @param fileId 文件ID
     * @param tags   需要删除的标签值列表
     */
    private void removeVersionTags(String fileId, List<String> tags) {
        if (fileId == null || fileId.isEmpty() || tags == null || tags.isEmpty()) {
            return;
        }
        FileVersion current = fileVersionService.selectCurrentVersionByFileId(fileId);
        if (current != null) {
            fileDictMapper.deleteVersionDictByValues(current.getVersionId(), tags);
        }
        fileDictMapper.deleteFileLevelDictByValues(fileId, tags);
    }
}
