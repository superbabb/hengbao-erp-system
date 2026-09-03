package com.ruoyi.system.domain;

import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 模板文件对象 tpl_file
 * 
 * @author ruoyi
 * @date 2026-08-27
 */
public class TplFile extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /**   */
    private Long fId;

    /**   */
    @Excel(name = " ")
    private String fName;

    /**   */
    @Excel(name = " ")
    private String uploadTime;

    /** 文件存储路径 */
    @Excel(name = "文件路径")
    private String filePath;

    /**   */
    @Excel(name = " ")
    private Long tagId;

    public void setfId(Long fId) 
    {
        this.fId = fId;
    }

    public Long getfId() 
    {
        return fId;
    }

    public void setfName(String fName) 
    {
        this.fName = fName;
    }

    public String getfName() 
    {
        return fName;
    }

    public void setUploadTime(String uploadTime) 
    {
        this.uploadTime = uploadTime;
    }

    public String getUploadTime() 
    {
        return uploadTime;
    }

    public void setFilePath(String filePath)
    {
        this.filePath = filePath;
    }

    public String getFilePath()
    {
        return filePath;
    }

    public void setTagId(Long tagId) 
    {
        this.tagId = tagId;
    }

    public Long getTagId() 
    {
        return tagId;
    }

    @Override
    public String toString() {
        return new ToStringBuilder(this,ToStringStyle.MULTI_LINE_STYLE)
            .append("fId", getfId())
            .append("fName", getfName())
            .append("uploadTime", getUploadTime())
            .append("filePath", getFilePath())
            .append("tagId", getTagId())
            .toString();
    }
}
