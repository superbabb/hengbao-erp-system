package com.hengbao.system;

import lombok.Data;

/**
 * 承载系统菜单的层级、路由配置和显示属性。
 * @author pigzhu
 */
@Data
public class MenuRoute {
    private Long menuId;
    private Long parentId;
    private String menuName;
    private String path;
    private String component;
    private String query;
    private String routeName;
    private String visible;
    private String isFrame;
    private String isCache;
    private String menuType;
    private String icon;
}
