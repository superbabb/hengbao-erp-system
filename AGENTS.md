# 项目协作约定（Antigravity ↔ Codex）

本项目为 Spring Boot + Vue 3 需求表与生产规范管理系统（后端位于 `ruoyi-*`，新前端位于 `erp-vue3/`，旧 Vue 2 前端 `ruoyi-ui/` 仅作只读对照）。

旧版 Vue 2 前端在新前端验收通过前仍需可用，保留在 `release/vue2-stable` 分支。

## 1. 环境与命令

本电脑命令行环境使用 pwsh 指令，不允许使用 powershell。

数据库为 SQL Server。本地连接必须用 `sqlcmd -E`，本地库为 `DB_Compliance`。

服务器数据库连接信息必须通过环境变量引用，禁止直接写出地址或端口：

- 主机：`$DB_HOST`
- 端口：`$DB_PORT`
- 库名：`$DB_NAME`
- 测试库: `$DB_NAME_TEST`
- 密码:  `$DB_Pass`
- 用户名: `$DB_UserName`

任何数据库连接命令都必须使用上述变量，不得猜测或硬编码具体值。

localhost 系统：
密码统一为 123456a.

196.98.99.239:9051：
密码统一为 123456a.
admin 密码为 "1q4w72e68r@hbgf"

序号 账号 身份
1	admin	管理员
16	sys_dev	开发_系统组
17	ini_dev	开发-工业化组
18	assign_sys	派发-系统组
19	assign_ini	派发-工业化组
20	data	数据组
22	aud	审核
23	buss	商务用户
24	tech	技术用户

196.98.99.239：

正式服务器，不可以修改任何数据，只做读查询。

密码统一为 123456a.
admin 密码为 "1q4w72e68r@hbgf"

序号 账号 身份
1,admin,管理员
7,ghost,host
57,tes_buss,测试商务用户
58,tes_tec,测试技术用户
59,tes_aud,测试审核
60,tes_sys_dev,系统开发
61,tes_ini_dev,测试工业化开发
62,tes_data,测试数据组
64,tes_sys_assign,测试系统组派发
66,tes_ini_assign,测试工业化组派发
70,hbgf,host

本机使用 edge 浏览器开放远程调试功能在 9222 端口。使用 mcp 工具进行浏览器访问。

真机测试在用户本轮对话中没有要求的前提下，不要自主使用浏览器进行测试。有测试需要时告知用户测试步骤，或说明需要什么反馈信息。

## 2. 协作分工

- **Antigravity（页面与样式）**：负责 `erp-vue3/` 的页面结构、布局、组件呈现、样式与视觉动效，通过交接板提供页面需要的数据和回调。后端或数据接入问题交给 Codex。
- **Codex（迁移与联调）**：负责把 Vue 2 业务行为迁入 `erp-vue3/`，包括 API、数据映射、业务状态、权限、事件接线和联调验证。可调整 Vue 3 页面中承载业务接线的部分。负责后端 `ruoyi-*` 的接口核对、排错、逻辑审查与必要修改。
- **只读参考**：`ruoyi-ui/` 仅用于核对旧版业务逻辑与接口契约，不再改动。

## 3. 协作与交接方式

- 双端各自在项目目录独立运行，**不通过 CLI 互相嵌套启动**，避免审批拦截与上下文割裂。
- 同一 Vue 文件需要双方编辑时，在交接板约定先后顺序。能独立的 API 与业务逻辑优先放在页面之外。
- 统一通过项目根目录的 `.ai-handoff.md`（已加入 `.gitignore`，不提交 Git）同步上下文与交接事项：
  - 新建对话或开始联调时，优先读取 `.ai-handoff.md` 顶部最新条目。
  - 完成一轮改动、发现接口/逻辑问题或需对方配合时，按「最新一条在最上面」的格式追加写入 `.ai-handoff.md`。

## 4. 新前端视觉与交互基调（`erp-vue3/`）

- 遵循 `ui-taste` 审美规范：**Aura Light（暮光紫）浅色主题** + macOS 悬浮卡片 + 2K 紫色 Abstract Tech 左侧导航（支持右侧按钮完全隐藏、侧边栏统一使用默认箭头手势 `cursor: default`）。
- 目标终端为 PC 端 24 寸 1080P+；先完善浅色主题，深色主题 Token 已预留待后期补齐。
- 登录页及全站页面统一沿用 Aura Light 暮光紫配色体系，不混用其他色系。

## 5. 接口文档使用规则

- [ERP 前后端接口清单（Vue 2）](./ERP前后端接口清单vue2.md) 是旧版迁移基线，记录 `ruoyi-file-version` 的全量接口映射。迁移旧业务或查找尚未接入 Vue 3 的接口时，先看此清单，再对照 `ruoyi-ui/` 和后端源码。
- [ERP 前后端接口清单（Vue 3）](./ERP前后端接口清单vue3.md) 是当前对接入口，记录已接入的页面、请求与响应契约、权限和联调结果。Vue 3 新接入页面、接口契约变化或联调结论有更新时，在这里同步。
- 接口文档统一放在仓库根目录，维护上述两份清单。源码与部署实测有差异时，在 Vue 3 清单中标明测试环境和差异，并按当前源码核对接口定义。

## 6. 提示与注释

不要在前端用户做出操作时返回太长的提示，基本上只要提示能覆盖他们需要的信息即可，不要告诉他们还剩多少工序，或者需求表的状态等，他们不关心这个。所有提示都不要超过 1 行。

注释使用简短注释，保留业务事实：

1. 不要写入任何自我辩解
2. 功能的取舍推论过程不要写入注释
3. 当不确认是否应该写入注释时，默认不写入注释

可以接受的注释：

```vue
 /**
     * 本组「待派发」列表 —— 「一次派发多个需求表」待选清单的数据源。
     */
    loadPendingList() {
		//业务代码
    },

```

```java
     /**
     * 替换归档件后把该需求全部派发记录的版本指向换成新版本。
     * 关闭信息的业务列为 close_flag / close_by / close_time / close_remark ，
     * 
     * @param fileId        需求表 ID
     * @param oldVersionIds 旧版本 ID
     * @param newVersionId  新版本 ID
     * @return 更新行数
     */
    int rebindAssignVersion(@Param("fileId") String fileId,
                            @Param("newVersionId") String newVersionId,
                            @Param("oldVersionIds") java.util.List<String> oldVersionIds);

```

不可以接受的注释：

```vue
 /**
     * 阶段 4.5（2026-10-15）：本组「待派发」列表 —— 「一起派」清单的数据源。
     * <p>
     * 与项目**无关**：首次归并时项目还不存在，清单不能依赖 projectId。
     * 进页时取一次即可（不随选项目变化）。非系统线不需要。
     */
    loadPendingList() {
		//业务代码
    },

```

```java
       /**
     * 替换归档件后把该需求全部派发记录的版本指向换成新版本。
     * <p>
     * 必须连已关闭的一起改：派发判重按「需求 + 组 + 版本」查，
     * 且该查询有意让已关闭记录参与判重（关闭 = 这条线的终点）。
     * 若只改未关闭的，关闭保护会因为当前版本变了而失效，
     * 已终止的组可被重复派发。
     * 关闭的历史真相由 close_flag / close_by / close_time / close_remark 承载，
     * 不依赖 version_id。
     *
     * @param fileId        需求表 ID
     * @param oldVersionIds 旧版本 ID（该需求在 sys_file_version 里除新版本外的全部）；空则不限制
     * @param newVersionId  新版本 ID
     * @return 更新行数
     */
    int rebindAssignVersion(@Param("fileId") String fileId,
                            @Param("newVersionId") String newVersionId,
                            @Param("oldVersionIds") java.util.List<String> oldVersionIds);

```

## 7. 验证约定

在用户不做要求的前提下，不要进行编译测试，告知用户验证的方法并由用户自行验证。

如果由用户进行验证，则当且仅当用户反馈错误的情况时才认为验证失败。如果用户没有回复验证结果则可以认为验证成功，或者暂时无需验证。

## 8. 分支与提交

- **`dev` 是唯一开发线**：日常提交、联调、修 bug 全部提交到 `dev`，不在 `master` 上提交。
- **`master` 是发布线**：只接受从 `dev` 发起的 Pull Request，审核后合并；禁止直接推送。
- **`release/vue2-stable` 是旧版保留线**：Vue 2 前端在 Vue 3 验收通过前仍需可用，修复只在此分支做，不合入 `dev`。
- 一个 PR 对应一轮可验收的改动。PR 审核期间不要继续往 `dev` 推新提交，否则新提交会并入同一个 PR；需要并行时从 `dev` 另开临时分支。
- PR 合并后把 `dev` 快进到 `master`，避免提交图分叉：

  ```sh
  git switch dev
  git merge --ff-only origin/master
  git push origin dev
  ```

- 提交按性质拆分，一次提交只做一件事（后端逻辑、前端页面、文档、规则分开），提交信息用中文短句写清做了什么。
- 本机环境配置不进仓库：`ruoyi-admin/src/main/resources/application-druid.yml`、`ruoyi-ui/vue.config.js` 里的地址与凭据只改本地，不提交。
