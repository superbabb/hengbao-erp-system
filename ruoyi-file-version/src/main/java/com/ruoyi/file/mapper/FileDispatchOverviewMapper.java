package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.vo.DispatchLineVo;
import com.ruoyi.file.domain.vo.DispatchOverviewVo;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 「所有派发」查询 Mapper。
 *
 * @author ruoyi
 */
public interface FileDispatchOverviewMapper
{
    /**
     * 有派发记录的需求表清单，每行带派发数量与最新派发时间。
     *
     * @param fileName 需求名称关键词；空则不限
     * @return 需求表汇总行
     */
    List<DispatchOverviewVo> selectDispatchFileList(@Param("fileName") String fileName);

    /**
     * 一批需求表下的组级派发明细。
     *
     * @param fileIds 需求表 ID 集合
     * @return 派发明细；无记录返回空列表
     */
    List<DispatchLineVo> selectDispatchLines(@Param("fileIds") List<String> fileIds);

    /**
     * 一批需求表下的组合派发明细。
     * <p>有组合的表不写组级派发记录，工业化线由组合承载，需单独查一层。
     *
     * @param fileIds 需求表 ID 集合
     * @return 组合派发明细；无记录返回空列表
     */
    List<DispatchLineVo> selectDispatchComboLines(@Param("fileIds") List<String> fileIds);
}
