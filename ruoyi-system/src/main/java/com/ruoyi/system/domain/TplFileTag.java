package com.ruoyi.system.domain;

import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 模板文件标签对象 tpl_file_tag
 * 
 * @author ruoyi
 * @date 2026-08-27
 */
public class TplFileTag extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /**   */
    private Long tagId;

    /**   */
    @Excel(name = " ")
    private String tagName;

    /**   */
    @Excel(name = " ")
    private String tagCreateTime;

    public void setTagId(Long tagId) 
    {
        this.tagId = tagId;
    }

    public Long getTagId() 
    {
        return tagId;
    }

    public void setTagName(String tagName) 
    {
        this.tagName = tagName;
    }

    public String getTagName() 
    {
        return tagName;
    }

    public void setTagCreateTime(String tagCreateTime) 
    {
        this.tagCreateTime = tagCreateTime;
    }

    public String getTagCreateTime() 
    {
        return tagCreateTime;
    }

    @Override
    public String toString() {
        return new ToStringBuilder(this,ToStringStyle.MULTI_LINE_STYLE)
            .append("tagId", getTagId())
            .append("tagName", getTagName())
            .append("tagCreateTime", getTagCreateTime())
            .toString();
    }
}
