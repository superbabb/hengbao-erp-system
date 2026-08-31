package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.TplFileTag;

/**
 * 模板文件标签Service接口
 * 
 * @author ruoyi
 * @date 2026-08-27
 */
public interface ITplFileTagService 
{
    /**
     * 查询模板文件标签
     * 
     * @param tagId 模板文件标签主键
     * @return 模板文件标签
     */
    public TplFileTag selectTplFileTagByTagId(Long tagId);

    /**
     * 查询模板文件标签列表
     * 
     * @param tplFileTag 模板文件标签
     * @return 模板文件标签集合
     */
    public List<TplFileTag> selectTplFileTagList(TplFileTag tplFileTag);

    /**
     * 新增模板文件标签
     * 
     * @param tplFileTag 模板文件标签
     * @return 结果
     */
    public int insertTplFileTag(TplFileTag tplFileTag);

    /**
     * 修改模板文件标签
     * 
     * @param tplFileTag 模板文件标签
     * @return 结果
     */
    public int updateTplFileTag(TplFileTag tplFileTag);

    /**
     * 批量删除模板文件标签
     * 
     * @param tagIds 需要删除的模板文件标签主键集合
     * @return 结果
     */
    public int deleteTplFileTagByTagIds(Long[] tagIds);

    /**
     * 删除模板文件标签信息
     * 
     * @param tagId 模板文件标签主键
     * @return 结果
     */
    public int deleteTplFileTagByTagId(Long tagId);
}
