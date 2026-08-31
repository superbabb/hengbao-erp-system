package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.TplFile;

/**
 * 模板文件Mapper接口
 * 
 * @author ruoyi
 * @date 2026-08-27
 */
public interface TplFileMapper 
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
     * @param tplFile 模板文件
     * @return 结果
     */
    public int insertTplFile(TplFile tplFile);

    /**
     * 修改模板文件
     * 
     * @param tplFile 模板文件
     * @return 结果
     */
    public int updateTplFile(TplFile tplFile);

    /**
     * 删除模板文件
     * 
     * @param fId 模板文件主键
     * @return 结果
     */
    public int deleteTplFileByFId(Long fId);

    /**
     * 批量删除模板文件
     * 
     * @param fIds 需要删除的数据主键集合
     * @return 结果
     */
    public int deleteTplFileByFIds(Long[] fIds);
}
