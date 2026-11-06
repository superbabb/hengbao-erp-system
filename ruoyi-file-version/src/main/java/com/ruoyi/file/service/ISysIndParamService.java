package com.ruoyi.file.service;

import java.util.List;
import java.util.Map;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.file.domain.SysIndParam;
import com.ruoyi.file.domain.SysIndParamLog;
import org.springframework.web.multipart.MultipartFile;

/**
 * 工业化参数总表 Service
 *
 * @author ruoyi
 */
public interface ISysIndParamService
{
    List<SysIndParam> selectList(SysIndParam query);

    SysIndParam selectById(String paramId);

    List<SysIndParamLog> selectLogs(String paramId);

    /** 待补号行数 */
    int countBlank();

    /**
     * 导入预览：只解析不落库，返回表头映射结果、行数与异常统计。
     */
    Map<String, Object> previewImport(MultipartFile file);

    /**
     * 执行导入：以工业化编号幂等 upsert，宽松收严格标。
     */
    AjaxResult doImport(MultipartFile file);

    /** 页面编辑，逐字段记变更日志 */
    AjaxResult updateParam(SysIndParam param);

    /** 逻辑删 */
    AjaxResult deleteParam(String paramId);
}
