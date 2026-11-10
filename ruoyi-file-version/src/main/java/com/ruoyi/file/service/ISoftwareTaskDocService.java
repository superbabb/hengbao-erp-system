package com.ruoyi.file.service;

import com.ruoyi.file.domain.FileRequirementItem;

import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * 软件开发任务指示书 / 需求列表生成服务。
 */
public interface ISoftwareTaskDocService
{
    /**
     * 生成某个任务的两份 Word 文档。
     * <p>
     * 模板固定从「运行目录下 template 文件夹」读取，文件名由配置
     * {@code template.Instruction} / {@code template.Requirements} 指定。
     * 模板缺失时记 warn 并跳过，不抛异常（不阻断派发）。
     *
     * @param taskNo           任务编号
     * @param isUpgrade        true=升级，false=新单
     * @param projectName      项目名称（作为指示书的「程序名称」）
     * @param releaseTime      任务下达时间（取任务创建时间）
     * @param expectFinishTime 期望完成时间，可为 null
     * @param items            项目下聚合的需求条目（序号由本方法重新编排）
     * @param targetDir        输出目录（不存在则创建）
     * @return {@code {instruction: 文件路径, requirements: 文件路径}}；失败项为 null
     */
    Map<String, String> generateForTask(String taskNo, boolean isUpgrade, String projectName,
                                        Date releaseTime, Date expectFinishTime,
                                        List<FileRequirementItem> items, String targetDir);
}
