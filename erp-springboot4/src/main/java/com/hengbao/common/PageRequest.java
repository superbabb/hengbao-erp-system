package com.hengbao.common;

import com.github.pagehelper.PageHelper;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 封装请求中的分页和排序条件，支持 PageHelper 查询分页和内存分页。
 * @author pigzhu
 */
public record PageRequest(int number, int size, String orderBy, String direction, boolean reasonable) {
    /**
     * 读取页码、每页条数、排序和页码合理化选项。
     * @param request 携带分页参数的 HTTP 请求
     * @return 分页请求，默认第 1 页、每页 10 条、升序并启用页码合理化
     */
    public static PageRequest from(HttpServletRequest request) {
        String dir = request.getParameter("isAsc");
        String reasonable = request.getParameter("reasonable");
        return new PageRequest(intValue(request.getParameter("pageNum"), 1),
                intValue(request.getParameter("pageSize"), 10), request.getParameter("orderByColumn"),
                "desc".equalsIgnoreCase(dir) || "descending".equals(dir) ? "desc" : "asc",
                !("false".equalsIgnoreCase(reasonable) || "0".equals(reasonable)));
    }

    /**
     * 将参数解析为整数，缺省或格式错误时使用默认值。
     * @param value 待解析的参数值
     * @param fallback 默认值
     * @return 解析结果或默认值
     */
    private static int intValue(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    /**
     * 执行数据库分页查询，排序仅使用允许的列，结束后清理分页上下文。
     * @tparam T 列表行类型
     * @param allowedColumns 允许排序的数据库列
     * @param select 获取查询行的回调
     * @return 分页结果及查询总数
     */
    public <T> TableDataInfo<T> query(Set<String> allowedColumns, Supplier<List<T>> select) {
        String order = orderBy != null && allowedColumns.contains(orderBy) ? orderBy + " " + direction : "";
        try {
            PageHelper.startPage(number, size, order).setReasonable(reasonable);
            return TableDataInfo.from(select.get());
        } finally {
            PageHelper.clearPage();
        }
    }

    /**
     * 从已排序的完整列表截取指定页。
     * @tparam T 列表行类型
     * @param all 待分页的完整列表
     * @return 当前页数据及原列表总数
     */
    public <T> TableDataInfo<T> slice(List<T> all) {
        int pageSize = size > 0 ? size : 10;
        long start = (Math.max(number, 1) - 1L) * pageSize;
        List<T> rows = start >= all.size() ? List.of()
                : all.subList((int) start, (int) Math.min(start + pageSize, all.size()));
        return new TableDataInfo<>(all.size(), rows, 200, "查询成功");
    }
}
