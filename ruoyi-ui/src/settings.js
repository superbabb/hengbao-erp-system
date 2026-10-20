module.exports = {
  /**
   * 网页标题
   */
  title: process.env.VUE_APP_TITLE,

  /**
   * 侧边栏主题 深色主题theme-dark，浅色主题theme-light
   *
   * 2026-09-28：改为浅色 —— 配合新的视觉规范（主色 #004DA3 / 背景 #F5F5F5，浅色系）。
   * 浅色栏的配色由 variables.scss 里的 $base-menu-light-* 一组变量控制，
   * 不在这里写死颜色。
   */
  sideTheme: 'theme-light',

  /**
   * 系统布局配置
   */
  showSettings: true,

  /**
   * 菜单导航模式 1、纯左侧 2、混合（左侧+顶部） 3、纯顶部
   */
  navType: 1,

  /**
   * 是否显示 tagsView
   */
  tagsView: false,

  /**
   * 显示页签图标
   */
  tagsIcon: false,

  /**
   * 是否固定头部
   */
  fixedHeader: true,

  /**
   * 是否显示logo
   */
  sidebarLogo: true,

  /**
   * 是否显示动态标题
   */
  dynamicTitle: false,

  /**
   * 是否显示底部版权
   */
  footerVisible: false,

  /**
   * 底部版权文本内容
   */
  footerContent: '',

  /**
   * 开启cas
   */
  casEnable: false,

  /**
   * 单点登录url
   */
  casLoginUrl: 'http://localhost:8443/cas/login?service=http://localhost:8080',

  /**
   * 单点登录url
   */
  casLogoutUrl: 'http://localhost:8443/cas/logout?service=http://localhost:8080',
}
