package com.ruoyi.file.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 软件开发任务模板文件名配置。
 * <p>
 * 固定从「运行目录下 template 文件夹」读取，文件名由配置指定。
 * 配置键：{@code template.Instruction} / {@code template.Requirements}
 */
@Component
@ConfigurationProperties(prefix = "template")
public class SoftwareTaskTemplateProperties
{
    /** 任务指示书模板文件名 */
    private String instruction;

    /** 需求列表模板文件名 */
    private String requirements;

    public String getInstruction()
    {
        return instruction;
    }

    public void setInstruction(String instruction)
    {
        this.instruction = instruction;
    }

    public String getRequirements()
    {
        return requirements;
    }

    public void setRequirements(String requirements)
    {
        this.requirements = requirements;
    }
}
