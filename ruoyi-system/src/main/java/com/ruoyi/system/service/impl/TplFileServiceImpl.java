package com.ruoyi.system.service.impl;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ruoyi.system.mapper.TplFileMapper;
import com.ruoyi.system.domain.TplFile;
import com.ruoyi.system.service.ITplFileService;

/**
 * 模板文件Service业务层处理
 * 
 * @author ruoyi
 * @date 2026-08-27
 */
@Service
public class TplFileServiceImpl implements ITplFileService 
{
    @Autowired
    private TplFileMapper tplFileMapper;

    /**
     * 查询模板文件
     * 
     * @param fId 模板文件主键
     * @return 模板文件
     */
    @Override
    public TplFile selectTplFileByFId(Long fId)
    {
        return tplFileMapper.selectTplFileByFId(fId);
    }

    /**
     * 查询模板文件列表
     * 
     * @param tplFile 模板文件
     * @return 模板文件
     */
    @Override
    public List<TplFile> selectTplFileList(TplFile tplFile)
    {
        return tplFileMapper.selectTplFileList(tplFile);
    }

    /**
     * 新增模板文件
     * 
     * @param tplFile 模板文件
     * @return 结果
     */
    @Override
    public int insertTplFile(TplFile tplFile)
    {
        return tplFileMapper.insertTplFile(tplFile);
    }

    /**
     * 修改模板文件
     * 
     * @param tplFile 模板文件
     * @return 结果
     */
    @Override
    public int updateTplFile(TplFile tplFile)
    {
        return tplFileMapper.updateTplFile(tplFile);
    }

    /**
     * 批量删除模板文件
     * 
     * @param fIds 需要删除的模板文件主键
     * @return 结果
     */
    @Override
    public int deleteTplFileByFIds(Long[] fIds)
    {
        return tplFileMapper.deleteTplFileByFIds(fIds);
    }

    /**
     * 删除模板文件信息
     * 
     * @param fId 模板文件主键
     * @return 结果
     */
    @Override
    public int deleteTplFileByFId(Long fId)
    {
        return tplFileMapper.deleteTplFileByFId(fId);
    }
}
