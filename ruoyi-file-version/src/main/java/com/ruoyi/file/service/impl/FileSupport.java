package com.ruoyi.file.service.impl;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.util.VersionParser;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 文件管理的共享工具：记录插入、返回结果组装、目录路径规范化、版本名解析。
 */
@Component
public class FileSupport {

    @Autowired
    private FileManageMapper fileManageMapper;

    /**
     * 新增文件管理记录（补齐创建/更新人与时间）
     *
     * @param fileManage 文件管理
     * @return 结果
     */
    public int insertFileManage(FileManage fileManage) {
        fileManage.setCreateBy(SecurityUtils.getUsername());
        fileManage.setCreateTime(DateUtils.getNowDate());

        fileManage.setUpdateBy(SecurityUtils.getUsername());
        fileManage.setUpdateTime(DateUtils.getNowDate());
        return fileManageMapper.insertFileManage(fileManage);
    }

    /**
     * 构建新文件的返回结果
     *
     * @param fileManage 文件管理
     * @param message    提示信息
     * @return 结果
     */
    public AjaxResult buildResult(FileManage fileManage, String message) {
        AjaxResult ajax = AjaxResult.success();
        ajax.put("filePath", fileManage.getFilePath());
        ajax.put("message", message);
        return ajax;
    }

    /**
     * 目录路径统一为以 / 开头、以 / 结尾；根目录为 "/"。
     *
     * @param path 目录路径
     * @return 规范化后的路径
     */
    public String normalizeDirPath(String path) {
        if (StringUtils.isEmpty(path)) {
            return "/";
        }
        String p = path.trim();
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        p = p.replaceAll("/+", "/");
        if (!p.endsWith("/")) {
            p = p + "/";
        }
        return p;
    }

    /**
     * 从原始文件名解析版本名，如 {@code V1.3}、{@code S1.2}。
     * <p>保留原字母与大小写；解析不到返回 {@code null}。规则见 {@link VersionParser}。
     *
     * @param originalName 原始文件名
     * @return 版本展示名
     */
    public String parseVersionFromFileName(String originalName) {
        return VersionParser.parse(originalName).getDisplay();
    }
}
