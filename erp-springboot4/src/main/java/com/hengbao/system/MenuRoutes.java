package com.hengbao.system;

import java.util.*;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 将账号可见的系统菜单转换为前端路由树。
 * @author pigzhu
 */
@Service
public class MenuRoutes {
    private final AccountMapper accounts;

    /**
     * 初始化菜单数据查询依赖。
     * @param accounts 账号和菜单查询 Mapper
     */
    public MenuRoutes(AccountMapper accounts) {
        this.accounts = accounts;
    }

    /**
     * 查询账号可见菜单，并从根菜单递归组装路由。
     * @param account 用于确定菜单范围的账号
     * @return 前端路由树的根节点列表
     */
    public List<Map<String, Object>> forAccount(Account account) {
        var menus = accounts.menuRoutes(account.getUserId(), account.isAdmin() ? 1 : 0);
        var byParent = menus.stream().filter(menu -> menu.getParentId() != null)
                .collect(Collectors.groupingBy(MenuRoute::getParentId));
        return children(byParent, 0L);
    }

    /**
     * 将指定父菜单下的直接子菜单递归转换为路由。
     * @param byParent 按父菜单 ID 分组的菜单
     * @param parentId 父菜单 ID
     * @return 该父菜单下的子路由列表
     */
    private List<Map<String, Object>> children(Map<Long, List<MenuRoute>> byParent, long parentId) {
        return byParent.getOrDefault(parentId, List.of()).stream()
                .map(menu -> build(menu, byParent)).toList();
    }

    /**
     * 按菜单层级、目录和外链类型构建路由及子路由。
     * @param menu 待转换的菜单
     * @param byParent 按父菜单 ID 分组的菜单
     * @return 包含展示元数据及子路由的路由对象
     */
    private Map<String, Object> build(MenuRoute menu, Map<Long, List<MenuRoute>> byParent) {
        boolean root = Long.valueOf(0).equals(menu.getParentId());
        boolean directory = "M".equals(menu.getMenuType());
        boolean internal = "1".equals(menu.getIsFrame());
        String path = menu.getPath();
        boolean link = path != null && (path.startsWith("http://") || path.startsWith("https://"));
        boolean frame = root && "C".equals(menu.getMenuType()) && internal;
        String routerPath = path;
        if (frame) {
            routerPath = "/";
        } else if (root && directory && internal) {
            routerPath = "/" + path;
        } else if (!root && internal && link) {
            routerPath = linkPath(path);
        }

        String component = "Layout";
        if (StringUtils.hasText(menu.getComponent()) && !frame) {
            component = menu.getComponent();
        } else if (!root && internal && link) {
            component = "InnerLink";
        } else if (!root && directory) {
            component = "ParentView";
        }

        var route = route(menu, routerPath, component, frame ? "" : routeName(menu, path), meta(menu, link));
        var children = directory ? children(byParent, menu.getMenuId()) : List.<Map<String, Object>>of();
        if (!children.isEmpty()) {
            route.put("alwaysShow", true);
            route.put("redirect", "noRedirect");
            route.put("children", children);
        } else if (frame) {
            route.put("meta", null);
            var child = route(menu, path, menu.getComponent(), routeName(menu, path), meta(menu, link));
            child.put("hidden", false);
            route.put("children", List.of(child));
        } else if (root && internal && link) {
            route.put("path", "/");
            route.put("meta", meta(menu, false));
            var child = route(menu, linkPath(path), "InnerLink", routeName(menu, linkPath(path)), meta(menu, true));
            child.put("hidden", false);
            child.put("query", null);
            route.put("children", List.of(child));
        }
        return route;
    }

    /**
     * 创建具有前端约定字段的基础路由对象。
     * @param menu 来源菜单
     * @param path 路由路径
     * @param component 页面组件标识
     * @param name 路由名称
     * @param metadata 路由展示元数据
     * @return 可补充子路由和跳转配置的映射
     */
    private Map<String, Object> route(MenuRoute menu, String path, String component, String name,
                                      Map<String, Object> metadata) {
        Map<String, Object> route = new LinkedHashMap<>();
        route.put("name", name);
        route.put("path", path);
        route.put("hidden", "1".equals(menu.getVisible()));
        route.put("redirect", null);
        route.put("component", component);
        route.put("query", menu.getQuery());
        route.put("alwaysShow", false);
        route.put("meta", metadata);
        route.put("children", null);
        return route;
    }

    /**
     * 从菜单配置提取标题、图标、缓存标记和外链地址。
     * @param menu 来源菜单
     * @param link 是否设置外链地址
     * @return 前端路由元数据
     */
    private Map<String, Object> meta(MenuRoute menu, boolean link) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("title", menu.getMenuName());
        meta.put("icon", menu.getIcon());
        meta.put("noCache", "1".equals(menu.getIsCache()));
        meta.put("link", link ? menu.getPath() : null);
        return meta;
    }

    /**
     * 选用配置路由名或路径作为路由名，并将首字符大写。
     * @param menu 来源菜单
     * @param path 未配置名称时使用的路径
     * @return 前端路由名称
     */
    private String routeName(MenuRoute menu, String path) {
        return StringUtils.capitalize(StringUtils.hasText(menu.getRouteName()) ? menu.getRouteName() : path);
    }

    /**
     * 将外链地址转换为内嵌链接使用的前端路径。
     * @param path 外链地址
     * @return 去除协议和 www. 并转换分隔符后的路径
     */
    private String linkPath(String path) {
        return path.replace("https://", "").replace("http://", "").replace("www.", "")
                .replace('.', '/').replace(':', '/');
    }
}
