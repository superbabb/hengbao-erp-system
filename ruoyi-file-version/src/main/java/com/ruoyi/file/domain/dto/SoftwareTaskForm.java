package com.ruoyi.file.domain.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * 审核派发到系统组时填写的软件开发任务表单。
 * <p>
 * 必填：任务类型、程序名称、开发需求列表；其余可空。
 */
public class SoftwareTaskForm
{
    /** 任务类型：new 新单 / upgrade 升级 */
    private String taskType;

    /** 程序名称 */
    private String programName;

    /** 开发需求列表（每条一行，条数不限） */
    private List<String> requirementList = new ArrayList<>();

    /** 软件开发需求描述（可多行） */
    private String requirementDesc;

    /** 任务申请人 */
    private String applicant;

    /** 任务开发人员 */
    private String developer;

    /** 任务测试人员 */
    private String tester;

    /** 项目编号 */
    private String projectNo;

    /** 备注说明（可多行） */
    private String remark;

    public String getTaskType()
    {
        return taskType;
    }

    public void setTaskType(String taskType)
    {
        this.taskType = taskType;
    }

    public String getProgramName()
    {
        return programName;
    }

    public void setProgramName(String programName)
    {
        this.programName = programName;
    }

    public List<String> getRequirementList()
    {
        return requirementList;
    }

    public void setRequirementList(List<String> requirementList)
    {
        this.requirementList = requirementList == null ? new ArrayList<>() : requirementList;
    }

    public String getRequirementDesc()
    {
        return requirementDesc;
    }

    public void setRequirementDesc(String requirementDesc)
    {
        this.requirementDesc = requirementDesc;
    }

    public String getApplicant()
    {
        return applicant;
    }

    public void setApplicant(String applicant)
    {
        this.applicant = applicant;
    }

    public String getDeveloper()
    {
        return developer;
    }

    public void setDeveloper(String developer)
    {
        this.developer = developer;
    }

    public String getTester()
    {
        return tester;
    }

    public void setTester(String tester)
    {
        this.tester = tester;
    }

    public String getProjectNo()
    {
        return projectNo;
    }

    public void setProjectNo(String projectNo)
    {
        this.projectNo = projectNo;
    }

    public String getRemark()
    {
        return remark;
    }

    public void setRemark(String remark)
    {
        this.remark = remark;
    }
}
