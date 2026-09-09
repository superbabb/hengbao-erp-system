package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.FileManage;
import org.apache.ibatis.annotations.Param;
import java.util.List;

/**
 * 文件管理Mapper接口
 * 
 * @author ruoyi
 */
public interface FileManageMapper {
    /**
     * 查询文件管理
     * 
     * @param fileId 文件管理ID
     * @return 文件管理
     */
    public FileManage selectFileManageById(String fileId);

    /**
     * 查询文件管理列表
     * 
     * @param fileManage 文件管理
     * @return 文件管理集合
     */
    public List<FileManage> selectFileManageList(FileManage fileManage);

    /**
     * 新增文件管理
     * 
     * @param fileManage 文件管理
     * @return 结果
     */
    public int insertFileManage(FileManage fileManage);

    /**
     * 修改文件管理
     * 
     * @param fileManage 文件管理
     * @return 结果
     */
    public int updateFileManage(FileManage fileManage);

    /**
     * 删除文件管理
     * 
     * @param fileId 文件管理ID
     * @return 结果
     */
    public int deleteFileManageById(String fileId);

    /**
     * 批量删除文件管理
     * 
     * @param fileIds 需要删除的数据ID
     * @return 结果
     */
    public int deleteFileManageByIds(String[] fileIds);

    /*
     * 根据项目ID查询文件列表
     * 
     * @param projectId 项目ID
     * @return 文件列表
     */

    /**
     * 作废文件
     * 
     * @param fileIds 需要作废的文件ID
     * @return 结果
     */
    public int invalidFileByIds(String[] fileIds);

    /**
     * 恢复文件（取消作废）
     * 
     * @param fileIds 需要恢复的文件ID
     * @return 结果
     */
    public int restoreFileByIds(String[] fileIds);

    /**
     * 增加下载次数
     * 
     * @param fileId 文件ID
     * @return 结果
     */
    public int incrementDownloadCount(String fileId);
    
    /**
     * 根据路径和名称查询目录
     * 
     * @param fileManage 文件管理
     * @return 文件管理
     */
    public FileManage selectDirectoryByPathAndName(FileManage fileManage);

    List<FileManage> selectFileManageListByParam(FileManage dirQuery);

    /**
     * 根据父目录ID和文件名精确查询文件/文件夹（用于移动同名冲突检测）
     *
     * @param parentId 父目录ID
     * @param fileName 文件名
     * @return 文件管理集合
     */
    List<FileManage> selectFileManageByParentIdAndFileName(@Param("parentId") String parentId, @Param("fileName") String fileName);

    /**
     * 查询当前目录所有子孙（不带筛选条件，按 current_path 前缀匹配，用于搜索态内存剪枝）
     *
     * @param fileManage 含 params.parentPath 的查询对象
     * @return 所有子孙集合（平铺）
     */
    List<FileManage> selectFileManageDescendants(FileManage fileManage);
}
