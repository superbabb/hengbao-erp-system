package com.ruoyi.file.domain;

import java.util.Date;

/**
 * 任务级需求条目：「无需求表建任务」时由派发人员手工填写的开发需求列表。
 * <p>
 * 与 {@link FileRequirementItem} 的区别只在锚点：那个挂需求表（{@code file_id}），
 * 这个挂任务（{@code task_id}）。生成任务书时两者择一使用，不做拼接。
 *
 * @see com.ruoyi.file.service.impl.SysDevTaskServiceImpl#generateTaskDoc
 */
public class SysDevTaskRequirement
{
    /** 主键 */
    private String requirementId;

    /** 所属任务 ID */
    private Long taskId;

    /** 任务内序号，从 1 起 */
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

    public Long getTaskId()
    {
        return taskId;
    }

    public void setTaskId(Long taskId)
    {
        this.taskId = taskId;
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
