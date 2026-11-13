package com.ruoyi.common.utils;

import java.util.Collection;

import com.github.pagehelper.PageHelper;
import com.ruoyi.common.core.page.PageDomain;
import com.ruoyi.common.core.page.TableSupport;
import com.ruoyi.common.exception.UtilException;
import com.ruoyi.common.utils.sql.SqlUtil;

/**
 * 分页工具类
 * 
 * @author ruoyi
 */
public class PageUtils extends PageHelper
{
    /**
     * 设置请求分页数据，不限制排序列。
     */
    public static void startPage()
    {
        startPage(null);
    }

    /**
     * 设置请求分页数据，并用调用方给的排序列白名单收敛。
     * <p>
     * 白名单为空时不做列名收敛，只做格式校验；
     * 列名不在白名单、或格式不合规，都退化为不排序，
     * 让 mapper 自带的 order by 生效，而不是把整条列表查询打成 500。
     *
     * @param allowedColumns 允许排序的列名（下划线写法），null 或空表示不限制
     */
    public static void startPage(Collection<String> allowedColumns)
    {
        PageDomain pageDomain = TableSupport.buildPageRequest();
        Integer pageNum = pageDomain.getPageNum();
        Integer pageSize = pageDomain.getPageSize();
        String orderBy = "";
        if (isColumnAllowed(pageDomain.getOrderByColumn(), allowedColumns))
        {
            try
            {
                orderBy = SqlUtil.escapeOrderBySql(pageDomain.getOrderBy());
            }
            catch (UtilException ignored)
            {
                // 格式不合规，回落到 mapper 自带的 order by
            }
        }
        Boolean reasonable = pageDomain.getReasonable();
        PageHelper.startPage(pageNum, pageSize, orderBy).setReasonable(reasonable);
    }

    /** 白名单为空视为不限制；否则列名必须登记在册 */
    private static boolean isColumnAllowed(String column, Collection<String> allowedColumns)
    {
        if (allowedColumns == null || allowedColumns.isEmpty())
        {
            return true;
        }
        return column != null && allowedColumns.contains(column);
    }

    /**
     * 清理分页的线程变量
     */
    public static void clearPage()
    {
        PageHelper.clearPage();
    }
}
