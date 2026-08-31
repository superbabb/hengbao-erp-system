package com.ruoyi.system.service.impl;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ruoyi.system.mapper.TplFileTagMapper;
import com.ruoyi.system.domain.TplFileTag;
import com.ruoyi.system.service.ITplFileTagService;

/**
 * 模板文件标签Service业务层处理
 * 
 * @author ruoyi
 * @date 2026-08-27
 */
@Service
public class TplFileTagServiceImpl implements ITplFileTagService 
{
    @Autowired
    private TplFileTagMapper tplFileTagMapper;

    /**
     * 查询模板文件标签
     * 
     * @param tagId 模板文件标签主键
     * @return 模板文件标签
     */
    @Override
    public TplFileTag selectTplFileTagByTagId(Long tagId)
    {
        return tplFileTagMapper.selectTplFileTagByTagId(tagId);
    }

    /**
     * 查询模板文件标签列表
     * 
     * @param tplFileTag 模板文件标签
     * @return 模板文件标签
     */
    @Override
    public List<TplFileTag> selectTplFileTagList(TplFileTag tplFileTag)
    {
        return tplFileTagMapper.selectTplFileTagList(tplFileTag);
    }

    /**
     * 新增模板文件标签
     * 
     * @param tplFileTag 模板文件标签
     * @return 结果
     */
    @Override
    public int insertTplFileTag(TplFileTag tplFileTag)
    {
        return tplFileTagMapper.insertTplFileTag(tplFileTag);
    }

    /**
     * 修改模板文件标签
     * 
     * @param tplFileTag 模板文件标签
     * @return 结果
     */
    @Override
    public int updateTplFileTag(TplFileTag tplFileTag)
    {
        return tplFileTagMapper.updateTplFileTag(tplFileTag);
    }

    /**
     * 批量删除模板文件标签
     * 
     * @param tagIds 需要删除的模板文件标签主键
     * @return 结果
     */
    @Override
    public int deleteTplFileTagByTagIds(Long[] tagIds)
    {
        return tplFileTagMapper.deleteTplFileTagByTagIds(tagIds);
    }

    /**
     * 删除模板文件标签信息
     * 
     * @param tagId 模板文件标签主键
     * @return 结果
     */
    @Override
    public int deleteTplFileTagByTagId(Long tagId)
    {
        return tplFileTagMapper.deleteTplFileTagByTagId(tagId);
    }
}
