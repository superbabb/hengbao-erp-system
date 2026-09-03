package com.ruoyi.system.service.impl;

import java.io.IOException;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.config.RuoYiConfig;
import com.ruoyi.common.constant.Constants;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.file.FileUploadUtils;
import com.ruoyi.common.utils.file.FileUtils;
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
     * @param file 上传的文件
     * @param tplFile 模板文件
     * @return 结果
     */
    @Override
    public int insertTplFile(MultipartFile file, TplFile tplFile)
    {
        tplFile.setFilePath(uploadFile(file));
        return tplFileMapper.insertTplFile(tplFile);
    }

    /**
     * 修改模板文件
     * 
     * @param file 上传的文件（可为空，为空则不替换原文件）
     * @param tplFile 模板文件
     * @return 结果
     */
    @Override
    public int updateTplFile(MultipartFile file, TplFile tplFile)
    {
        // 若上传了新文件，删除旧文件并替换路径
        if (file != null && !file.isEmpty())
        {
            TplFile oldFile = tplFileMapper.selectTplFileByFId(tplFile.getfId());
            if (oldFile != null && StringUtils.isNotEmpty(oldFile.getFilePath()))
            {
                FileUtils.deleteFile(oldFile.getFilePath());
            }
            tplFile.setFilePath(uploadFile(file));
        }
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
        for (Long fId : fIds)
        {
            TplFile tplFile = tplFileMapper.selectTplFileByFId(fId);
            if (tplFile != null && StringUtils.isNotEmpty(tplFile.getFilePath()))
            {
                FileUtils.deleteFile(tplFile.getFilePath());
            }
        }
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
        TplFile tplFile = tplFileMapper.selectTplFileByFId(fId);
        if (tplFile != null && StringUtils.isNotEmpty(tplFile.getFilePath()))
        {
            FileUtils.deleteFile(tplFile.getFilePath());
        }
        return tplFileMapper.deleteTplFileByFId(fId);
    }

    /**
     * 上传文件到磁盘，返回磁盘绝对路径
     *
     * @param file 上传的文件
     * @return 磁盘绝对路径
     */
    private String uploadFile(MultipartFile file)
    {
        try
        {
            // 使用与项目管理一致的可配置上传根目录：profile/upload
            String baseDir = RuoYiConfig.getUploadPath()+"tpl";
            // 返回 /profile/upload/2026/09/02/xxx_seq.ext
            String pathFileName = FileUploadUtils.upload(baseDir, file);
            // 转换为磁盘绝对路径
            return RuoYiConfig.getProfile() + pathFileName.substring(Constants.RESOURCE_PREFIX.length());
        }
        catch (IOException e)
        {
            throw new RuntimeException("模板文件上传失败：" + e.getMessage(), e);
        }
    }
}
