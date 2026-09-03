package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.TplFile;
import org.springframework.web.multipart.MultipartFile;

/**
 * 模板文件Service接口
 * 
 * @author ruoyi
 * @date 2026-08-27
 */
public interface ITplFileService 
{
    /**
     * 查询模板文件
     * 
     * @param fId 模板文件主键
     * @return 模板文件
     */
    public TplFile selectTplFileByFId(Long fId);

    /**
     * 查询模板文件列表
     * 
     * @param tplFile 模板文件
     * @return 模板文件集合
     */
    public List<TplFile> selectTplFileList(TplFile tplFile);

    /**
     * 新增模板文件
     * 
     * @param file 上传的文件
     * @param tplFile 模板文件
     * @return 结果
     */
    public int insertTplFile(MultipartFile file, TplFile tplFile);

    /**
     * 修改模板文件
     * 
     * @param file 上传的文件（可为空，为空则不替换原文件）
     * @param tplFile 模板文件
     * @return 结果
     */
    public int updateTplFile(MultipartFile file, TplFile tplFile);

    /**
     * 批量删除模板文件
     * 
     * @param fIds 需要删除的模板文件主键集合
     * @return 结果
     */
    public int deleteTplFileByFIds(Long[] fIds);

    /**
     * 删除模板文件信息
     * 
     * @param fId 模板文件主键
     * @return 结果
     */
    public int deleteTplFileByFId(Long fId);
}
