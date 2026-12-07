package com.hengbao.common;

import com.github.pagehelper.PageInfo;
import java.util.List;

/**
 * 封装分页结果，包括总数、当前页数据、业务状态码和提示消息。
 * @tparam T 列表行类型
 * @author pigzhu
 */
public record TableDataInfo<T>(long total, List<T> rows, int code, String msg) {
    /**
     * 把查询结果包装为分页响应，使用 PageHelper 提供的总数。
     * @tparam T 列表行类型
     * @param rows 查询结果列表
     * @return 包含数据行及总数的成功响应
     */
    public static <T> TableDataInfo<T> from(List<T> rows) {
        return new TableDataInfo<>(new PageInfo<>(rows).getTotal(), rows, 200, "查询成功");
    }
}
