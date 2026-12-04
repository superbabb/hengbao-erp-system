<p align="center">
    <b>生产规范星图</b><br/>
    <sub>HENGBAO SPEC ATLAS</sub><br/>
    需求表与生产规范管理系统
</p>

<h4 align="center">Spring Boot + Vue 3 前后端分离 · SQL Server</h4>

<p align="center">
    <img alt="backend" src="https://img.shields.io/badge/Spring%20Boot-2.5.15-brightgreen.svg">
    <img alt="frontend" src="https://img.shields.io/badge/Vue-3.5%20%2B%20Vite%208-42b883.svg">
    <img alt="db" src="https://img.shields.io/badge/SQL%20Server-2016%2B-cc2927.svg">
    <img alt="jdk" src="https://img.shields.io/badge/JDK-1.8-orange.svg">
</p>

## 项目简介

基于若依 3.9.1 分离版改造的生产规范管理系统，把「需求提交 → 审核 → 归档 → 派发 → 工序流转 → 交付」整条链路搬到线上，替代原先靠邮件和共享盘传递需求表的做法。

后端在若依基础上做了 SQL Server 适配，业务逻辑集中在独立模块 `ruoyi-file-version`。前端从若依自带的 Vue 2 版本（`ruoyi-ui/`）重做为 Vue 3 版本（`erp-vue3/`），视觉体系为 Aura Light 暮光紫双主题。

## 业务功能

### 需求管理

1.  需求提交：上传需求表，自动校验同系列命名，填写备注与业务标签。
2.  我的提交：查看本人提交的需求及其审核进度，支持在待审核态修改附件。
3.  审批中心：审核通过 / 驳回；通过时选择归档路径、项目名称，可并入已有需求系列。
4.  需求库：目录树浏览、按名称搜索、版本列表与下载、标签维护、移动、作废与恢复。
5.  归档件替换：需求表有新版时替换归档件，并把该需求全部派发记录的版本指向切到新版本。
6.  需求追溯：时间线合并审核记录与操作流水，按可见范围区分公共与内部记录。

### 派发与工序

7.  派到组：审核通过后把需求派给系统组 / 工业化组，可附需求条目清单。
8.  工序派发：按产线取工序定义，逐工序指定承接人与期望完成时间，自动生成任务编号。
9.  我的任务：按身份展示待做、待校对、已完成；数据组单独一条线。
10. 工序提交与校对：提交时按工序规则决定是否必传附件；校对通过或退回。
11. 返工与换人：按派发、按任务、按工序三种粒度发起返工；支持终止本线。
12. 派发总览：一条需求下所有派发线与工序状态的汇总视图。

### 支撑功能

13. 文件业务日志：需求与版本的操作流水，含统计与导出。
14. 项目档案：按项目归集需求与派发进度。
15. 个人站内通知：待办、退回、新任务提醒。
16. 系统管理：沿用若依的用户、角色、菜单、部门、岗位、字典、参数、定时任务与监控。

## 技术栈

| 层次 | 选型 |
| --- | --- |
| 后端框架 | Spring Boot 2.5.15、Spring Security 5.7、JWT 0.9.1 |
| 持久层 | MyBatis、PageHelper 1.4.7、Druid 1.2.27 |
| 数据库 | SQL Server（驱动 `mssql-jdbc`） |
| 缓存与锁 | Redis 单机 + Redisson 3.16.4 |
| 文件存储 | MinIO 8.4.3 |
| 快速接口 | magic-api 2.0.1 |
| 接口文档 | Springfox 3.0.0（当前仅覆盖加了 `@ApiOperation` 的接口） |
| 新前端 | Vue 3.5、TypeScript、Vite 8、Naive UI 2.45、Tailwind CSS 4、Pinia、Vue Router、motion-v |
| 旧前端 | Vue 2、Element UI（`ruoyi-ui/`，仅作业务对照，不再改动） |

### 两个前端的关系

| 项目 | 技术栈 | 状态 |
| --- | --- | --- |
| `ruoyi-ui/` | Vue 2 + Element UI | 旧版，只读参考。它承载完整的 101 个接口的业务页面 |
| `erp-vue3/` | Vue 3 + TypeScript + Naive UI | 新版，逐步迁移中。已完成登录、首页、需求库、我的任务、工序派发五个页面 |

## 目录结构

```
hengbao-erp-system
├── ruoyi-admin                 # 启动入口，配置文件与 Controller（系统管理）
├── ruoyi-framework             # 安全、Token、拦截器等框架能力
├── ruoyi-system                # 若依系统模块（用户/角色/菜单/字典）
├── ruoyi-quartz                # 定时任务
├── ruoyi-generator             # 代码生成
├── ruoyi-common                # 公共工具与基类
├── ruoyi-file-version          # 业务核心：需求表、版本、审核、派发、工序、日志、通知
├── ruoyi-ui                    # Vue 2 旧前端（只读参考）
├── erp-vue3                    # Vue 3 新前端
├── ERP前后端接口清单vue2.md      # 全量 101 条接口映射（迁移基线）
├── ERP前后端接口清单vue3.md      # 已迁移页面 + 真实联调结果
├── Vue3后端对接指南.md           # 请求约定与逐页对接说明
├── AGENTS.md                   # 协作分工与文档规则
└── .ai-handoff.md              # 双端交接板（本地文件，不入库）
```

## 快速启动

### 1. 准备环境

| 依赖 | 要求 |
| --- | --- |
| JDK | 1.8 |
| Maven | 3.6+ |
| Node.js | 20.19+ 或 22.12+（Vite 8 要求） |
| SQL Server | 2016 及以上，库名建议 `DB_Compliance` |
| Redis | 6379，默认使用 db 14 |

### 2. 配置数据库

数据源在 `ruoyi-admin/src/main/resources/application-druid.yml`。**不要把地址和密码写死在配置或脚本里**，统一走环境变量：

| 变量 | 含义 |
| --- | --- |
| `DB_HOST` | 数据库主机 |
| `DB_PORT` | 端口 |
| `DB_NAME` | 库名 |
| `DB_UserName` | 用户名 |
| `DB_Pass` | 密码 |

本地用 Windows 集成认证时，可用 `sqlcmd -E` 直连，不配密码。

### 3. 启动后端

```bash
mvn clean package -DskipTests
java -jar ruoyi-admin/target/ruoyi-admin.jar
```

默认端口 `8080`，上下文路径 `/`。token 有效期 720 分钟，单文件上传上限 512 MB，单请求上限 4 GB。

### 4. 启动前端

```bash
cd erp-vue3
npm install
npm run dev
```

开发端口 `5174`，`/dev-api` 代理到 `VITE_API_TARGET`。需要指向本机后端时，新建 `erp-vue3/.env.development.local`：

```
VITE_APP_BASE_API=/dev-api
VITE_API_TARGET=http://127.0.0.1:8080
```

### 5. 登录

`POST /login` 提交 `{ username, password }`，当前未启用验证码。token 在响应顶层，前端存 `localStorage` 的 `erp-aura-token`。

密码策略：6–20 位，必须包含字母、数字和特殊字符。

## 接口文档

| 文档 | 用途 |
| --- | --- |
| [ERP 前后端接口清单（Vue 2）](./ERP前后端接口清单vue2.md) | 后端全量 101 条映射，迁移基线。查"后端到底有没有这个接口"看这里 |
| [ERP 前后端接口清单（Vue 3）](./ERP前后端接口清单vue3.md) | 已迁移页面的请求/响应契约、权限、真实联调结果与待迁移清单 |
| [Vue3 后端对接指南](./Vue3后端对接指南.md) | 请求层封装、分页与错误约定、逐页对接顺序 |

补充说明：后端虽集成了 Springfox，但 `SwaggerConfig` 只扫描带 `@ApiOperation` 的方法，目前只有示例接口，业务接口尚未加注解，在线文档暂时不可用作接口依据。

## 迁移进度（2026-12-04）

后端 101 条接口全部已有实现，缺口都在前端。

| 状态 | 数量 | 说明 |
| --- | --- | --- |
| 已接入 | 97 | 原 55 条及本轮新增 42 条，本轮完成本地验证 |
| 保留现行流程 | 4 | 文件与版本作废送审、维持当前版本流程、批量删除继续使用现用接口 |

入口与逐条清单见 Vue 3 清单的「本轮迁移结果」章节。

## 已知问题

| 问题 | 状态 |
| --- | --- |
| `/system/file/list` 缺 `parentId` 时返回全表（3597 行 / 4.3 MB） | 待加兜底，前端始终传值，正常路径 104 ms |
| 测试环境部署的 JAR 与仓库源码版本不一致（`timeline` 多返回 `data.versions`） | 待部署侧提供构建提交号或产物 SHA-256 |
| 日期格式两种混用：`createTime` 为 `yyyy-MM-dd HH:mm:ss`，`orderTime` 等为 ISO 带时区 | 仓库已统一，待部署后复测 |
| 若依顶级菜单 `path` 多为 `/`（布局壳） | 前端用 `component` 前缀过滤 + 子路由区分，不阻塞 |

## 协作约定

- **页面与样式**：`erp-vue3/` 的结构、布局、组件与视觉动效。
- **迁移与联调**：Vue 2 业务行为迁入 Vue 3（API、数据映射、权限、事件接线），以及后端 `ruoyi-*` 的接口核对与排错。
- **验收与文档**：联调实测、接口文档同步、缺口统计。
- 三方通过根目录 `.ai-handoff.md` 同步，最新一条写在最上面；`erp-vue3/` 与 `ruoyi-ui/` 的改动边界见 `AGENTS.md`。

## 说明

本项目基于 [RuoYi-Vue](https://gitee.com/y_project/RuoYi-Vue) 改造，遵循其 MIT 协议。若依原始功能说明与版本对比请参见原项目文档。
