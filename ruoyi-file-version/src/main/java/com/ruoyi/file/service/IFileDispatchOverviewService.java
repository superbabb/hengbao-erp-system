package com.ruoyi.file.service;

import com.ruoyi.file.domain.vo.DispatchLineVo;
import com.ruoyi.file.domain.vo.DispatchOverviewVo;

import java.util.List;

/**
 * 「所有派发」查询服务。
 *
 * @author ruoyi
 */
public interface IFileDispatchOverviewService
{
    /**
     * 有派发记录的需求表清单。
     *
     * @param fileName 需求名称关键词；空则不限
     * @return 需求表汇总行
     */
    List<DispatchOverviewVo> listFiles(String fileName);

    /**
     * 某需求下的组级派发明细，带组名、支线名与完成状态。
     *
     * @param fileId 需求表 ID
     * @return 派发明细；无记录返回空列表
     */
    List<DispatchLineVo> linesOf(String fileId);
}
