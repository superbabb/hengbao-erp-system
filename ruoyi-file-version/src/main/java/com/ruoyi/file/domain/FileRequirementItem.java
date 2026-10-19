package com.ruoyi.file.domain;

import java.util.Date;

/**
 * 需求条目：审核派发到系统组时填写的「开发需求列表」的每一行。
 * <p>
 * 按需求表存储，同一张表可有多条，{@code seqNo} 为表内序号（从 1 起）。
 */
public class FileRequirementItem
{
    /** 主键 */
    private String requirementId;

    /** 所属需求表 ID */
    private String fileId;

    /** 表内序号 */
    private Integer seqNo;

    /** 需求描述 */
    private String content;

    private String createBy;

    private Date createTime;

    public String getRequirementId()
    {
        return requirementId;
    }

    public void setRequirementId(String requirementId)
    {
        this.requirementId = requirementId;
    }

    public String getFileId()
    {
        return fileId;
    }

    public void setFileId(String fileId)
    {
        this.fileId = fileId;
    }

    public Integer getSeqNo()
    {
        return seqNo;
    }

    public void setSeqNo(Integer seqNo)
    {
        this.seqNo = seqNo;
    }

    public String getContent()
    {
        return content;
    }

    public void setContent(String content)
    {
        this.content = content;
    }

    public String getCreateBy()
    {
        return createBy;
    }

    public void setCreateBy(String createBy)
    {
        this.createBy = createBy;
    }

    public Date getCreateTime()
    {
        return createTime;
    }

    public void setCreateTime(Date createTime)
    {
        this.createTime = createTime;
    }
}
