# ERP 前后端接口清单（Vue 3）

版本：v1.7（2026-12-05）
联调环境：`http://196.97.97.217:8080`，账号 `admin`
历史联调状态：2026-12-04 五个页面的只读接口实测通过（HTTP 200 / code 200）。JDK 25 新后端本轮接口已实现，待构建和联调。

正文记录已接入真实后端的 Vue 3 页面、接口契约和联调结果。未迁移业务的全量映射见 [ERP 前后端接口清单（Vue 2）](./ERP前后端接口清单vue2.md)。

## 覆盖范围

| 页面 | 路由 | 页面文件 | 接口层 | 状态 |
| --- | --- | --- | --- | --- |
| 登录 | `/login` | `views/login/LoginView.vue` | `api/auth.ts` | 已迁移，已联调 |
| 首页总览 | `/dashboard` | `views/dashboard/index.vue` | `api/home.ts` | 已迁移，已联调 |
| 需求库 | `/manage` | `views/requirements/ManageView.vue` | `api/requirements.ts` | 已迁移，已联调 |
| 我的任务 | `/mytask` | `views/requirements/MyTaskView.vue` | `api/mytask.ts` | 已迁移，已联调 |
| 工序派发 | `/dispatch`、`/aux/processdispatch` | `views/requirements/ProcessDispatchView.vue` | `api/processDispatch.ts` | 已迁移，已联调 |

本轮新增的页面及接口见「本轮迁移结果」。用户管理、角色管理属于若依系统管理模块。

---

## 0. 通用约定

### 0.1 服务地址

| 环境 | 前端 baseURL | 实际目标 |
| --- | --- | --- |
| 开发 | `/dev-api` | Vite 代理转发到 `VITE_API_TARGET`，当前 `http://196.97.97.217:8080` |
| 生产 | 部署侧反向代理 | — |

开发端口为 `5174`。本机联调可通过 `erp-vue3/.env.development.local` 覆盖 `VITE_API_TARGET=http://127.0.0.1:8080`。Vite 转发时去掉 API 前缀，生产环境由反向代理转发，并配置 Vue Router history 模式的页面回退。

### 页面路由

侧栏业务页使用 `/manage`、`/mysubmit`、`/mytask`、`/dispatch`、`/dispatch-overview`、`/audit`、`/log`。对应旧 `/requirements/*` 地址会跳转并保留查询参数和锚点。任务详情、替换归档件和工序派发的 `/aux/*` 深链继续可用。权限不足进入 `/403`，未知地址进入 `/404`。

使用 Nginx 部署静态页面时，页面路由配置 `try_files $uri $uri/ /index.html;`，API 路径继续交给现有代理。

### 0.2 认证

```
Authorization: Bearer {token}
```

token 存 `localStorage` 的 `erp-aura-token`。白名单：`/login`、`/login/guest`、`/captchaImage`。

登录接口要显式声明 `isToken: false`，否则会带上旧的失效 token。

页面和按钮按 `/getInfo` 的 `permissions` 判断，`*:*:*` 为全部权限。后端继续校验接口权限和数据范围。

**实测**：用不带 `Bearer ` 前缀的 token 访问，返回 HTTP 200 + `{"code":401,"msg":"请求访问：/xxx，认证失败，无法访问系统资源"}`。

### 0.3 统一响应

```json
{ "code": 200, "msg": "操作成功", "data": {} }
```

分页接口的 `total` / `rows` 在**顶层**（`/system/file/list` 实测顶层是 `total`、`rows`、`code`、`msg` 四个键）。

例外：`/system/file/devtask/admin/all` 的分页在 `data` 里，且 **`data.total` 是字符串**。

Spring Map 参数采用 `params[hideInvalid]=1` 形式，批量路径 ID 用逗号分隔。当前 `/system/file/list` 返回目录结果集，服务层不执行分页。

### 0.4 状态码

| code | 含义 | 前端处理 |
| --- | --- | --- |
| 200 | 成功 | — |
| 401 | 未登录或 token 失效 | 清会话，跳登录页 |
| 403 | 无权限 | 提示 |
| 500 | 业务错误 | 展示 `msg` |
| 601 | 业务警告 | Vue 3 请求层按失败返回 `msg` |

401 是 HTTP 200 + body 里 `code:401`，不能只看 HTTP 状态。

### 0.5 数据类型

后端 Jackson 把 `long` / `Long` 序列化成**字符串**。实测：

- `fileId` / `taskId` / `assignId`：`"2126141326243393536"`
- `fileSize`：`"0"`
- `data.total`（admin/all）：`"7814"`

ID 原样透传，只有分页组件的 `total` 需要转数字。

新构建的业务时间按北京时间传输和显示，格式为 `yyyy-MM-dd HH:mm:ss`，例如 `2026-11-27 10:29:28`。纯日期筛选使用 `yyyy-MM-dd`。SQL Server 保留原生日期时间列，文本查询使用 `CONVERT(char(19), 时间列, 120)`。

旧部署样例含以下两种格式，Vue 3 读取时统一显示到秒：

| 字段 | 格式 |
| --- | --- |
| `createTime` / `updateTime` | `2026-11-27 10:29:28`（空格分隔） |
| `orderTime` / `expectFinishTime` / `operTime` / `assignTime` | `2026-10-27T09:01:03.443+08:00`（ISO 带时区） |

### 0.6 上传与下载

上传用 `multipart/form-data`，不要手动设 `Content-Type`（要留 boundary）。单文件字段 `file`，批量 `files`。

下载用 `responseType: 'blob'`，识别 `Content-Type` 含 `application/json` 的错误体后再保存。需要原始文件名时读取 `Content-Disposition`。批量上传需检查每个文件的处理结果。

---

## 1. 登录

### 1.1 打开登录页 —— 不发请求

当前无验证码。后端 `loginService.login(username, password)` 不校验 `code`/`uuid`，前端也未调 `/captchaImage`（该接口本身可访问，实测 200）。

### 1.2 点击「登录」

| 项 | 值 |
| --- | --- |
| 方法 | `POST` |
| 路径 | `/login` |
| Content-Type | `application/json;charset=utf-8` |
| 鉴权 | 否 |
| 前端 | `api/auth.ts` → `loginApi()` |
| 实测耗时 | 332 ms |

**请求参数**

| 参数 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `username` | string | 是 | 账号，提交前 `trim()` |
| `password` | string | 是 | 密码 |
| `code` | string | 否 | 验证码，后端保留不校验，不传 |
| `uuid` | string | 否 | 验证码标识，同上，不传 |
| `roleKey` | string | 否 | 旧身份入口使用，当前登录实现不读取 |

**请求示例**

```http
POST /dev-api/login
Content-Type: application/json;charset=utf-8

{ "username": "admin", "password": "<测试密码>" }
```

**响应示例（实测）**

```json
{
  "msg": "操作成功",
  "code": 200,
  "token": "<token>"
}
```

`token` 在顶层，**不是** `data.token`。响应里没有 `data` 键。

**失败情况（实测）**

| code | msg | 条件 |
| --- | --- | --- |
| 500 | 用户不存在/密码错误 | 账号不存在或密码错 |
| 500 | 密码输入错误5次，帐户锁定10分钟 | 连续错误超限 |
| 500 | 很遗憾，访问IP已被列入系统黑名单 | IP 被拉黑 |

密码错返回 **500 而不是 401**。401 只代表"已登录但凭证失效"。

### 1.3 登录成功后 —— 并行两个请求

#### GET /getInfo

| 项 | 值 |
| --- | --- |
| 方法 | `GET` |
| 路径 | `/getInfo` |
| 参数 | 无 |
| 鉴权 | 是 |
| 实测耗时 | 10 ms |

**响应示例（实测，user 已截断）**

```json
{
  "msg": "操作成功",
  "code": 200,
  "permissions": ["*:*:*"],
  "roles": ["admin"],
  "isDefaultModifyPwd": false,
  "isPasswordExpired": false,
  "user": {
    "userId": "1",
    "userName": "admin",
    "nickName": "管理员",
    "createBy": "admin",
    "createTime": "2026-08-27 09:37:40",
    "dept": { "deptId": "103", "deptName": "研发部门" }
  }
}
```

`user` / `roles` / `permissions` 都在**顶层**，没有 `data` 键。`user` 不含密码字段。

#### GET /getRouters

| 项 | 值 |
| --- | --- |
| 方法 | `GET` |
| 路径 | `/getRouters` |
| 参数 | 无 |
| 鉴权 | 是 |
| 实测耗时 | 25 ms，返回 15 个顶级菜单 |

**响应示例（实测，截断）**

```json
{
  "code": 200,
  "msg": "操作成功",
  "data": [
    { "path": "/system", "component": "Layout", "meta": { "title": "系统管理" },
      "children": [{ "path": "user", "component": "system/user/index", "meta": { "title": "用户管理" } }] },
    { "path": "/", "component": "Layout",
      "children": [{ "path": "manage", "component": "fileversion/manage/index", "meta": { "title": "需求表管理" } }] },
    { "path": "/", "component": "Layout",
      "children": [{ "path": "mytask", "component": "fileversion/mytask/index", "meta": { "title": "我的任务" } }] }
  ]
}
```

**需要注意的两点：**

1. `component` 是完整路径（`fileversion/manage/index`），不是目录名。前端按 `stores/auth.ts` 的 `ALLOWED_COMPONENT_PREFIXES` 过滤，只留 `fileversion/`、`system/user/`、`system/role/`、`system/project/` 四类。
2. 顶级菜单的 `path` **大量重复为 `/`**（实测 15 个里 9 个是 `/`）。如果前端直接拿 `path` 当路由键会冲突，必须用 `children[].path` 或 `name` 区分。

### 1.4 退出

| 方法 | 路径 | 参数 | 鉴权 |
| --- | --- | --- | --- |
| `POST` | `/logout` | 无 | 是 |

响应 `{ "code": 200, "msg": "退出成功" }`。

### 1.5 时序

```
打开登录页      无请求
点「登录」      POST /login              → { code, msg, token }
  ├ 成功        GET /getInfo   （并行）   → { user, roles, permissions }
  │             GET /getRouters（并行）   → { data: 15 个顶级菜单 }
  └ 失败        展示 msg，按钮恢复，留在登录页
```

---

## 2. 首页总览

| 界面动作 | 方法 | 路径 | 参数 | 实测 |
| --- | --- | --- | --- | --- |
| 进入首页 / 切换身份视角 | `GET` | `/system/file/home/summary` | 无 | 200 / 171 ms |

**响应示例（实测，admin 账号）**

```json
{
  "code": 200,
  "msg": "操作成功",
  "data": {
    "role": "auditor",
    "identities": ["devSystem", "devIndustrial", "data", "dispatchSystem", "dispatchIndustrial"],
    "counts": {
      "devSystem":          { "todo": 0, "toVerify": 0 },
      "devIndustrial":      { "todo": 0, "toVerify": 0 },
      "data":               { "toReceive": 2, "received": 127 },
      "dispatchSystem":     { "toAssign": 4, "toClose": 8, "toVerify": 8 },
      "dispatchIndustrial": { "toAssign": 3, "toClose": 0, "toVerify": 0 }
    },
    "auditor": { "pending": 0, "toAssign": 2, "toInvalid": 0 }
  }
}
```

**字段说明**

| 字段 | 说明 |
| --- | --- |
| `role` | `submitter` / `auditor` / `developer` / `none`，决定首页展示哪套卡片 |
| `identities` | 当前用户的身份线，固定五选：`devSystem`、`devIndustrial`、`data`、`dispatchSystem`、`dispatchIndustrial` |
| `counts` | 按身份线分组的计数，键名各不相同（见下表） |
| `submitter` | 仅 `role=submitter` 时返回：`auditing`、`rejected`、`archived`、`done` |
| `auditor` | 仅 `role=auditor` 时返回：`pending`、`toAssign`、`toInvalid` |

**`counts` 各身份线的键（实测，容易写错）**

| 身份线 | 键 |
| --- | --- |
| `devSystem` / `devIndustrial` | `todo`、`toVerify` |
| `data` | `toReceive`、`received` |
| `dispatchSystem` / `dispatchIndustrial` | `toAssign`、`toClose`、`toVerify` |

注意是 `toVerify` 不是 `verify`，`toReceive` 不是 `pending`。未命中的角色块**不会返回**（admin 是 `auditor`，响应里就没有 `submitter`）。

该接口无权限注解，登录即可访问。

---

## 3. 需求库

页面文件 `views/requirements/ManageView.vue`，接口层 `api/requirements.ts`。

### 3.1 查询

| 界面动作 | 方法 | 路径 | 参数 | 实测 |
| --- | --- | --- | --- | --- |
| 列表加载 / 切目录 / 搜索 | `GET` | `/system/file/list` | 查询：`fileName`、`parentId`、`params[parentPath]`、`params[hideInvalid]` | 200 / **104 ms**，8 行 6.8 KB |
| 加载左侧目录树 | `GET` | `/system/file/dirTree` | 无 | 200 / 117 ms，886 个节点 |
| 展开一条需求看版本 | `GET` | `/system/file/version/list/{fileId}` | 路径 `fileId` | 200 / 47 ms |
| 查看追溯 / 时间线 | `GET` | `/system/file/req/timeline/{fileId}` | 查询 `scope=public` | 200 / 246 ms |
| 作废弹窗取审核人 | `GET` | `/system/file/audit/users` | 无 | 200 / 50 ms，2 条 |
| 业务标签下拉 | `GET` | `/system/dict/data/type/sys_business_type` | 无（若依字典接口） | 200 / 9 ms，18 条 |

#### `/system/file/list` 参数

| 参数 | 位置 | 类型 | 说明 |
| --- | --- | --- | --- |
| `fileName` | 查询 | string | 名称模糊搜索，搜索态会递归命中子孙目录 |
| `parentId` | 查询 | string | 目录 ID，Vue 3 根目录显式传 `root`。新构建在目录 ID 与路径均省略时默认根目录 |
| `params[parentPath]` | 查询 | string | 目录路径，根为 `/`，目录值形如 `/111/` |
| `params[hideInvalid]` | 查询 | string | `1` 隐藏已作废 |

**这个接口不分页。** 服务层 `selectFileManageList(FileManage)` 明确 `PageHelper.clearPage()`，按「当前目录直属子项」返回，`total` 就是 `rows.length`。前端也只按目录取一屏，不做翻页。

旧构建在目录 ID 与路径均省略时实测返回 3597 条、4.3 MB，耗时约 2.2 s（见 6.1）。当前源码已为此场景补上根目录默认值，待部署复测。

#### `/system/file/list` 响应（实测）

顶层四键：`total`、`rows`、`code`、`msg`。每行 **37 个字段**，主要字段：

```json
{
  "fileId": "2126141326243393536",
  "fileName": "111",
  "parentId": "root",
  "projectName": "隔离测试",
  "isFolder": "1",
  "fileSize": "0",
  "currentPath": "/111/",
  "filePath": "/111/",
  "deleteFlag": "0",
  "auditStatus": null,
  "reqCode": null,
  "tags": ["001"],
  "hasPendingAudit": "0",
  "hasPendingVersion": "0",
  "matchedFlag": "0",
  "latestVersionAuditStatus": null,
  "createByNickName": "管理员",
  "currentVersionNumber": null,
  "currentVersionOriginalName": null,
  "currentVersionCreateTime": null
}
```

**字段注意点**

| 字段 | 说明 |
| --- | --- |
| `isFolder` | `"1"` 是目录，`"0"` 或 `null` 是文件 |
| `tags` | 列表里是**数组** `["001"]`，不是字符串（上传接口里才是逗号串） |
| `fileSize` | 字符串，可能是 `"0"` |
| `parentId` | 根目录为 `"root"`，不是空 |
| `auditStatus` | `10` 待审核、`20` 已驳回、`30` 审核通过、`40` 已归档、`50` 开发中、`60` 已完成；目录为 `null` |
| `hasPendingAudit` / `hasPendingVersion` | `"1"` / `"0"`，用于列表上的待办角标 |

#### `/system/file/req/timeline/{fileId}` 响应（实测）

```json
{
  "code": 200,
  "msg": "操作成功",
  "data": {
    "checks": [],
    "logs": [
      {
        "fileId": "2126141326243393536",
        "fileName": "111",
        "projectName": "隔离测试",
        "operType": "upload",
        "operUserName": "admin",
        "operTime": "2026-11-27T10:29:28.630+08:00"
      }
    ],
    "versions": []
  }
}
```

- `scope=public` 时 `logs` 只留 `upload` 和 `archive`；非 public 会再加 `rework`、`finish`、`edit_req`、`verify_reject`
- 非 public 另有 `data.assigns`（只含 `assignLevel='group'` 的派发记录）
- 审核日志会从 `logs` 里剔除，只在 `checks` 里出现一次，避免同一动作显示两遍
- 没有真实 `upload` 日志时，后端会用 `sys_file` 的落库信息合成一条，所以最上面那条上传记录可能是合成的

### 3.2 写入

| 界面动作 | 方法 | 路径 | 参数 |
| --- | --- | --- | --- |
| 新建目录 | `POST` | `/system/file/folder` | JSON：`FileManage` 字段 + `params.parentPath` |
| 上传文件（根目录） | `POST` | `/system/file/upload/batch` | 表单：`files`（多个）、`projectName`、`remark`、`tags`、`parentPath` |
| 上传文件（指定目录） | `POST` | `/system/file/upload/batchInDirectory` | 同上，另加 `parentId` |
| 上传新版本 | `POST` | `/system/file/upload/version` | 表单：`file`、`fileId`、`versionDesc`、`tags`（逗号串） |
| 保存文件标签 | `PUT` | `/system/file/tag/{fileId}` | JSON：`{ tags: string[] }` |
| 保存版本标签 | `PUT` | `/system/file/tag/version/{versionId}` | 同上 |
| 移动到其他路径 | `PUT` | `/system/file/move/{fileId}` | 查询：`targetPath` |
| 作废送审 | `POST` | `/system/file/audit` | JSON：`FileAudit`（路径就是类前缀，无子路径） |
| 恢复已作废文件 | `PUT` | `/system/file/restore/{fileIds}` | 路径：多个 ID 逗号拼接 |
| 恢复已作废版本 | `PUT` | `/system/file/version/restore/{versionIds}` | 同上 |
| 删除文件 | `DELETE` | `/system/file/{fileIds}` | 路径：逗号拼接；归档件会被拦截 |
| 删除目录 | `DELETE` | `/system/file/folder/{folderId}` | 路径 `folderId` |
| 批量删除 | `POST` | `/system/file/batchRemove` | JSON：`string[]` 形式的 fileId 数组 |
| 删除版本 | `DELETE` | `/system/file/version/{versionIds}` | 路径：逗号拼接；删完版本为空则文件一并消失 |

> 写入类接口本次未做破坏性测试（会改共享测试库数据），只核对了路径与参数位置。需要逐个验证时告诉我，我按"新建目录 → 上传 → 打标签 → 作废 → 删除"的顺序造一份可回收的测试数据。

**上传的返回**是逐文件结果数组，`data[n]` 对应第 n 个文件的 `{ code, msg, skipped }`，要逐个判断，不能只看外层 `code`。

### 3.3 下载

| 界面动作 | 方法 | 路径 | 参数 | 说明 |
| --- | --- | --- | --- | --- |
| 下载文件 | `GET` | `/system/file/download/{fileId}` | 路径 `fileId` | 目录会打成 ZIP |
| 批量下载 | `POST` | `/system/file/download/batch` | JSON：`{ fileIds: string[] }` | 返回 ZIP |
| 下载指定版本 | `GET` | `/system/file/download/version/{versionId}` | 路径 `versionId` | blob |

文件名从响应头 `Content-Disposition` 解析，优先 `filename*=UTF-8''`，回退 `filename=`。

---

## 4. 我的任务

页面文件 `views/requirements/MyTaskView.vue`，接口层 `api/mytask.ts`。

### 4.1 列表

| 界面动作 | 方法 | 路径 | 参数 | 实测 |
| --- | --- | --- | --- | --- |
| 开发 / 校对 tab | `GET` | `/system/file/devtask/myTasks` | 查询 `tab`：`0` 待做、`1` 待校对、`2` 已完成 | 200 / 27 ms |
| 数据组任务 tab | `GET` | `/system/file/req/myTasks` | 查询 `status`：`0` 待做、`2` 已完成 | 200 / 105 ms |
| 派发员待办 | `GET` | `/system/file/req/dispatcher/tasks` | 无 | 200 / 581 ms |
| 待派发清单 | `GET` | `/system/file/devtask/pendingDispatch` | 查询 `groupCode` | 200，4 条 |
| 上级校对清单 | `GET` | `/system/file/devtask/pendingUpperVerify` | 无 | 200 / 133 ms，8 条 |
| 待关单任务 | `GET` | `/system/file/devtask/list` | 查询 `statusIn=20,30`、`pageNum`、`pageSize` | 200 / 159 ms，total=34 |
| 全部任务（管理员） | `GET` | `/system/file/devtask/admin/all` | 见下 | 200 / 221 ms |

#### `GET /system/file/req/dispatcher/tasks`（实测结构）

```json
{
  "code": 200,
  "msg": "操作成功",
  "data": {
    "pendingAssign": [ 35 条 ],
    "pendingSubAssign": [],
    "reassignable": [ 28 条 ],
    "reworkableSystem": [ 36 条 ],
    "reworkableIndustrial": [ 53 条 ],
    "reworkable": [ 89 条 ],
    "myGroups": [
      { "groupLabel": "系统组", "groupCode": "system" },
      { "groupLabel": "工业化组", "groupCode": "industrial" }
    ]
  }
}
```

`myGroups[].groupCode` 就是 `pendingDispatch` 的入参来源（`system` / `industrial`）。响应里还有个前端类型未定义的 `reworkable`，无害。

#### `GET /system/file/devtask/pendingDispatch`（实测）

`data` 是**数组**，不是对象。每行字段：

```
assignId, processId, processName, fileId, versionId, assignByName, assignTime,
assignedGroups, taskId, taskNo, taskFileCount, devUser... 
```

按组查：多组时前端并发多次请求再合并，每组结果补 `groupCode`。

#### `GET /system/file/devtask/admin/all`（实测）

```json
{
  "code": 200,
  "msg": "操作成功",
  "data": {
    "tasks": [ 3 条 ],
    "total": "7814",
    "pageNum": 1,
    "pageSize": 3,
    "hasMore": true,
    "dataProcesses": [ 129 条 ]
  }
}
```

查询参数：`pageNum`、`pageSize`、`keyword`、`groupCodes`（逗号串）、`categories`、`developUserId`、`finishBegin`、`finishEnd`、`sortBy`。

注意分页在 `data` 里，且 `total` 是**字符串**，`hasMore` 由后端算好，不要自己拿 total 推算。

### 4.2 详情

| 界面动作 | 方法 | 路径 | 参数 |
| --- | --- | --- | --- |
| 任务详情 | `GET` | `/system/file/devtask/taskFiles/{taskId}` | 路径 `taskId` |
| 任务变更日志 | `GET` | `/system/file/devtask/changeLogs/{taskId}` | 路径 `taskId` |
| 需求报告 | `GET` | `/system/file/req/report/{fileId}` | 查询 `taskId` |
| 可返工工序 | `GET` | `/system/file/req/process/list/{fileId}` | 路径 `fileId` |
| 开发人员下拉 | `GET` | `/system/file/req/devUsers/{groupCode}` | 路径 `groupCode` |
| 搜索临时文件 | `GET` | `/system/file/devtask/searchFiles` | 查询 `keyword` |

`pendingUpperVerify` 返回的是完整 `SysDevTask`（40+ 字段），另附派生字段：`processes`（工序数组）、`lineAllDone`、`fileCount`、`latestDevNickName`、`latestDevUserName`。

### 4.3 工序动作

| 界面动作 | 方法 | 路径 | 参数 |
| --- | --- | --- | --- |
| 提交工序 | `POST` | `/system/file/req/process/complete` | 表单：`processId`、`remark`、`file`（按工序规则决定是否必传；数据线不传 remark/file） |
| 校对通过 / 退回 | `POST` | `/system/file/req/process/verify` | JSON：`{ processId, pass: boolean, remark }` |
| 换人 | `POST` | `/system/file/devtask/reassignProcess` | JSON：`{ processId, devUserId, remark }` |
| 终止本线 | `POST` | `/system/file/req/assign/terminate` | JSON：`{ assignId, lineType, remark }` |
| 提交返工（按任务+工序） | `POST` | `/system/file/req/assign/reworkProcess` | JSON：`{ taskId, processCode, newDevUserId, remark }` |
| 提交返工（按任务） | `POST` | `/system/file/req/assign/reworkTask` | JSON：`{ taskId, fromProcessCode, newDevUserId, remark }` |
| 提交返工（按派发） | `POST` | `/system/file/req/assign/rework` | JSON：`{ assignId, fromProcessId, newDevUserId, remark }` |

三个返工接口的**调用优先级**：有 `processLevel` 且有 `taskId` → `reworkProcess`；只有 `taskId` → `reworkTask`；只有 `assignId` → `rework`。

`verify` 的 `pass` 是**布尔值**，不是 `"true"` 或 `1`。`/req/myTasks` 的行里 `needAttach` 是 `"1"` / `"0"` 字符串，决定工序是否必须传附件。

### 4.4 附件下载

| 界面动作 | 方法 | 路径 | 参数 |
| --- | --- | --- | --- |
| 下载需求表 | `GET` | `/system/file/download/{fileId}` | 路径 `fileId` |
| 下载工序附件 | `GET` | `/system/file/req/report/attach/{processId}` | 路径 `processId` |
| 报告附件打包 | `GET` | `/system/file/req/task/attachZip/{taskId}` | 路径 `taskId` |
| 报告附件打包（无任务） | `GET` | `/system/file/req/report/download/{fileId}` | 路径 `fileId` |

打包有 `taskId` 走 `attachZip`，没有则走 `report/download`。

---

## 5. 工序派发

页面文件 `views/requirements/ProcessDispatchView.vue`，接口层 `api/processDispatch.ts`。
路径前缀 `/system/file`，表中已省略。

### 5.1 派发前取数据

| 界面动作 | 方法 | 路径 | 参数 | 实测 |
| --- | --- | --- | --- | --- |
| 选完产线后加载工序定义 | `GET` | `/system/file/devtask/processDefs` | 查询 `lineType`、`fileId`、`taskId` | 200 |
| 生成任务编号 | `GET` | `/system/file/devtask/nextNo` | 查询 `category`、`lineType` | 200，返回 `DS261204-01` |
| 取需求条目 | `GET` | `/system/file/devtask/reqItems` | 查询 `fileId`、`lineType` | 200 |
| 搜项目 | `GET` | `/system/file/project/search` | 查询 `keyword` | 200，70 条 |
| 取可追加的其他需求 | `GET` | `/system/file/devtask/pendingDispatch` | 查询 `groupCode` | 200 |
| 取某项目已归档需求 | `GET` | `/system/file/devtask/searchArchivedByProject` | 查询 `projectId`、`excludeFileId` | 200 |
| 开发人员下拉 | `GET` | `/system/file/req/devUsers/{groupCode}` | 路径 `groupCode` | 200 |
| 需求操作记录 | `GET` | `/system/file/operlog/list` | 查询 `fileId`、`pageNum`、`pageSize` | 200，顶层 `rows` |

**几个返回位置不统一的地方（实测）**

| 接口 | 数据在哪 |
| --- | --- |
| `nextNo` | 顶层 `taskNo`，不是 `data` |
| `reqItems` | `data` 是条目数组，顶层另有 `source`（`task` / `file` / `project` / `none`） |
| `operlog/list` | 顶层 `rows` 和 `total` |
| `processDefs` / `pendingDispatch` / `project/search` | `data` 数组 |

`processDefs` 的每行：`processCode`、`processName`、`needAttach`、`dispatched`、`finished`、`dispatchable`、`previousRoundClosed`、`processId`、`seqNo`。

> 实测发现 `processName` 可能是**空字符串**（如 `sys_dev`），前端需要靠 `processCode` 兜底显示。

### 5.2 提交派发

| 界面动作 | 方法 | 路径 | 参数 |
| --- | --- | --- | --- |
| 确认派发 | `POST` | `/system/file/devtask/dispatch` | JSON：见下 |
| 结束本线 | `POST` | `/system/file/req/assign/terminate` | JSON：`{ assignId, lineType, remark }` |
| 下载需求表 | `GET` | `/system/file/download/{fileId}` | 路径 `fileId` |

`dispatch` 的 JSON：

```json
{
  "fileId": "2125475529577639936",
  "assignId": "2128385939330232320",
  "lineType": "system",
  "projectType": "D",
  "category": "FINANCE",
  "orderNo": null,
  "projectName": "上海银行借记卡",
  "remark": "",
  "taskId": null,
  "fileIds": [],
  "items": [{ "processCode": "sys_dev", "devUserId": "1", "expectFinishTime": "2026-12-10 18:00:00" }],
  "requirements": []
}
```

- `items` 是工序列表，每个工序一个人；`expectFinishTime` 用 `yyyy-MM-dd HH:mm:ss` 格式
- `fileIds` 多需求一次派发时使用（系统线）
- `requirements` 省略表示保留原内容，传空数组表示清空
- `taskId` 用于给已存在的无需求表任务补派

> 派发是写操作，本次未提交。参数结构已与前端代码和 [Vue 2 接口基线](./ERP前后端接口清单vue2.md)交叉核对。

---

## 6. 联调结论

### 6.1 实测耗时

| 接口 | 耗时 | 评价 |
| --- | --- | --- |
| `POST /login` | 332 ms | 正常 |
| `GET /getInfo` | 10 ms | 正常 |
| `GET /getRouters` | 25 ms | 正常 |
| `GET /home/summary` | 171 ms | 正常 |
| `GET /system/file/list`（`parentId=root`） | **104 ms** / 8 行 6.8 KB | 正常 |
| `GET /system/file/list`（搜索 `银行`） | 524 ms / 4 行 3.4 KB | 递归搜索，可接受 |
| `GET /system/file/list`（**不传 `parentId`**） | **2159 ms** / 3597 行 4.3 MB | 全表返回，异常路径 |
| `GET /dirTree` | 117 ms（886 节点） | 正常 |
| `GET /req/dispatcher/tasks` | 581 ms | 可接受 |
| `GET /devtask/admin/all` | 221 ms | 正常 |
| `GET /devtask/processDefs` | 200 ms 内 | 正常 |
| `GET /devtask/nextNo` | 200 ms 内 | 正常 |
| `GET /project/search` | 200 ms 内 | 正常 |

**更正（2026-12-04 09:15）**：08:35 那轮把 `/system/file/list` 记为「2.2–3.3 s 偏慢」，是测法有误——请求没带 `parentId`，后端因此返回全表。按前端真实调用（`parentId=root`）复测是 **104 ms / 6.8 KB**，需求库首屏没有性能问题。

旧构建在目录 ID 与路径均缺失时返回 3597 条 / 4.3 MB。当前源码的 `resolveParentId` 为此场景默认选择 `root`，显式目录路径无法解析时仍返回空列表。

### 6.2 发现的问题

| # | 问题 | 影响 |
| --- | --- | --- |
| 1 | 旧构建缺少两个目录参数时 `/system/file/list` 返回 3597 条 / 4.3 MB / 2.2 s | 当前源码已补根目录默认值，待部署复测 |
| 2 | 部署的 `timeline` 返回 `data.versions`，仓库实现没有这个字段 | 历史提交 `f7c7256f` 曾包含该字段，无法凭响应定位当前部署的提交。Vue 3 的版本抽屉使用独立版本列表接口 |
| 3 | `getRouters` 15 个顶级菜单里 9 个 `path` 都是 `/` | 若依顶级菜单的布局壳使用 `/`，菜单实际路径在子路由。Vue 3 保留静态路由与权限校验 |
| 4 | 本次实测日期格式两种混用（`createTime` 空格分隔，`orderTime` ISO 带时区） | 新构建统一用北京时间 `yyyy-MM-dd HH:mm:ss`。Vue 3 兼容读取旧部署的 ISO 响应 |

请部署侧提供运行中 JAR 的构建提交号，或提供产物 SHA-256 并与构建记录比对。已记录的真机结果属于当次部署，重新部署后优先复测变更过的接口。

**第二次复测（2026-12-04 09:15）**：部署仍是旧构建，三项特征未变——`timeline` 仍返回 `data.versions`、`orderTime` 仍是 ISO 带时区、`assignTime` / `operTime` 同上。时间格式统一与 `versions` 移除的改动尚未上线，需要重新部署后再验。

### 6.3 本次未验证

- 所有写操作（上传、打标签、移动、作废、删除、工序提交、返工、**提交派发 `/devtask/dispatch`**）——会改共享测试库数据，未执行
- 文件下载（blob 与 `Content-Disposition` 解析）
- 权限受限账号下的表现（全程用 admin，`*:*:*`）
- 并发与多组 `pendingDispatch` 合并

---

## 附：本轮迁移结果

原 46 条待迁移接口中有 42 条完成接线，另 4 条沿用现行流程。后端更新后，旧派发记录接口已下线，Vue 3 复用现有派发明细接口。下表保留原迁移入口和本轮契约调整。

| 入口 | 路由或位置 | 接入内容 |
| --- | --- | --- |
| 我的提交 | `/mysubmit` | 提交、修改、系列预检和提交列表 |
| 审批中心 | `/audit` | 需求审核归档、派到组、文件作废审核 |
| 所有派发 | `/dispatch-overview` | 派发详情、组级关闭、人员换派和数据组收取台账 |
| 任务详情 | `/aux/taskdetail?taskId=…` | 当前及历史工序、文件和附件、任务编辑、工业化撤销重派 |
| 文件业务日志 | `/log` | 人员筛选、详情、统计、导出、删除和清空 |
| 替换归档件 | `/aux/replacereq` | 候选查找、归档信息和替换上传 |
| 项目管理 | `/project` | 项目列表、关联需求和进度 |
| 站内通知 | 顶栏铃铛 | 未读列表、单条已读及全部已读 |

接口实现集中在 `erp-vue3/src/api/workflow.ts`，文件导出与下载沿用现有 Blob 处理。

### A. 提交需求 / 我的提交（4 条）· vue2 `fileversion/mysubmit/`

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/system/file/req/seriesCheck` | 按文件名检查是否已有同系列需求 |
| POST | `/system/file/req/submitNew` | 新建需求，`FormData`：`file`、`fileName`、`remark` |
| POST | `/system/file/req/submitChange` | 修改需求，`FormData`：`fileId`、`remark`，换附件时加 `file` |
| GET | `/system/file/req/mySubmit/list` | 我的提交列表，分页 |

### B. 审批中心（5 条）· vue2 `fileversion/auditcenter/`

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/system/file/req/auditCenter/list` | 列表，`auditTab` 取 `pending` / `checked` / `toAssign` / `assigned`。`assigned` 返回当前审核人最近一次组级派发的 `assignTime` |
| POST | `/system/file/check` | 审核，`checkResult` 用 `"1"` 通过、`"2"` 驳回 |
| POST | `/system/file/req/archive` | 归档：`targetPath`、`projectName`、`tags`，并入已有需求传 `mergeIntoFileId` |
| GET | `/system/file/req/mergeTargets/{parentId}` | 取可并入的目标需求 |
| GET | `/system/file/req/matchByName/{fileId}` | 按文件名前缀匹配归档路径 |

### C. 文件审核（4 条）· vue2 `fileversion/audit/`

作废审核走这套，与需求审批中心是两条流程。

| 方法 | 路径 |
| --- | --- |
| GET | `/system/file/audit/list` |
| GET | `/system/file/audit/{auditId}` |
| GET | `/system/file/audit/file/{fileId}` |
| PUT | `/system/file/audit/audit/{auditId}` |

### D. 派到组与组内分派 · vue2 `fileversion/dispatch/`

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/system/file/req/assignGroup` | 审核通过后派到组：`fileId`、`groupCodes`、`requirementList` |
| POST | `/system/file/req/assign/reassign` | 组内换人 |
| POST | `/system/file/req/assign/close` | 关闭某条线 |
| GET | `/system/file/req/assign/list/{fileId}` | 已下线。「所有派发」改用 `/system/file/dispatch-overview/lines`，审批中心从列表读取派发时间 |
| GET | `/system/file/req/data/list` | 数据组任务列表 |
| GET | `/system/file/req/softwareTask/download/{taskId}/{kind}` | 软件任务附件下载 |
| GET | `/system/file/req/task/allAttachZip/{taskId}` | 任务全部附件打包（与已接入的单工序 `attachZip` 不是同一个） |

### E. 派发总览（2 条）· vue2 `fileversion/dispatchoverview/`

| 方法 | 路径 |
| --- | --- |
| GET | `/system/file/dispatch-overview/list` |
| GET | `/system/file/dispatch-overview/lines` |

明细按 `fileId` 查询，默认返回组级和组合行。`includeStaff=true` 且账号具有 `system:file:list` 和 `system:file:assign:staff` 时，额外返回可供换人判断的人员级记录，含 `assignLevel`、`devUserId` 和 `devUserNickName`。组合行不参与组级关闭或人员换派。

### F. 任务详情补充（5 条）· vue2 `fileversion/taskdetail/`

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/system/file/devtask/processHistory/{taskId}` | 工序历史 |
| GET | `/system/file/devtask/attach/{taskId}` | 任务附件下载 |
| GET | `/system/file/devtask/searchAttachable/{taskId}` | 搜索可追加附件 |
| POST | `/system/file/devtask/updateInfo` | 修改任务（项目、分类、期望完成时间等） |
| POST | `/system/file/devtask/deleteAndRedispatch` | 删除并重派 |

### G. 文件业务日志（5 条）· vue2 `fileversion/log/`

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/system/file/operlog/{operId}` | 单条详情 |
| GET | `/system/file/operlog/stats` | 统计 |
| DELETE | `/system/file/operlog/{operIds}` | 删除 |
| DELETE | `/system/file/operlog/clean` | 清空 |
| POST | `/system/file/operlog/export` | 导出 |

`GET /system/file/operlog/list` 已被派发页使用，文件业务日志页复用该接口。

### H. 替换归档件（3 条）

Vue 3 页面同时要求 `system:file:list` 和 `system:file:check:audit`。

| 方法 | 路径 |
| --- | --- |
| GET | `/system/file/replaceCandidates` |
| POST | `/system/file/{fileId}/replace` |
| GET | `/system/file/archiveInfo` |

### I. 版本管理（保留现行流程，2 条）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| PUT | `/system/file/version/set/{versionId}/{fileId}` | 保留现行版本流程，未开放手工切换 |
| PUT | `/system/file/version/invalid/{versionIds}` | 保留版本作废送审 |

### J. 项目查询（3 条）

`project/search` 已被派发页使用，剩这三个。

| 方法 | 路径 |
| --- | --- |
| GET | `/system/file/project/list` |
| GET | `/system/file/project/files` |
| GET | `/system/file/project/status` |

### K. 站内通知（3 条）

未读接口返回 `data: { total, items }`。顶栏角标取总数，列表取 `items`（最多 50 条）。旧版任务、审批和提交链接映射到对应的 Vue 3 路由。

| 方法 | 路径 |
| --- | --- |
| GET | `/system/notice/unread` |
| PUT | `/system/notice/read` |
| PUT | `/system/notice/readAll` |

### L. 文件管理零散（3 条）

| 方法 | 路径 | 状态 |
| --- | --- | --- |
| PUT | `/system/file/invalid/{fileIds}` | 保留文件作废送审 |
| DELETE | `/system/file/batch/{fileIds}` | 保留现用 `POST /batchRemove` |
| GET | `/system/file/users` | 日志页操作人筛选，作废送审仍使用 `/audit/users` |

### 联调抽查

- 用一张测试需求核对提交、审核归档和派到组，包含驳回后修改与同系列归并。
- 用有权限的账号打开派发总览、任务详情及通知，检查入口和真实数据。
- 数据组收取台账读 `/req/data/list`，个人工序仍读 `/req/myTasks`，分别保留。文件操作人员来自 `/users`，作废审核人员来自 `/audit/users`。

---

旧 `listReqCheck` 对应的 `/system/file/check/list/{fileId}` 当前没有映射。审核记录从需求时间线的 `data.checks` 读取。文件审核 `/system/file/audit/*` 与需求审批是两套流程。

- 新建与修改需求使用 `FormData`。新建传 `file`、`fileName` 和可选 `remark`，修改传 `fileId`、`remark`，更换附件时附加 `file`。
- 审批列表的 `auditTab` 取 `pending`、`checked`、`toAssign`、`assigned`。审核的 `checkResult` 用 `"1"` 表示通过、`"2"` 表示驳回。新归档传 `targetPath`、`projectName` 和 `tags`，并入已有需求传 `mergeIntoFileId`。

---

## JDK 25 新后端接口迁移状态（2026-12-05）

以下接口已在 `erp-springboot4` 落到源码，待联调。表中业务路径默认前缀为 `/system/file`，系统管理和通知使用各自的绝对路径。

| 功能 | 接口及契约 |
| --- | --- |
| 用户与角色 | `/system/user`、`/system/role` 及其分页、资料、状态和授权入口。分页输出 `rows/total`。 |
| 站内通知 | `GET /system/notice/unread` 返回 `data.total/items`，`PUT /system/notice/read` 接收 `ids`，`PUT /system/notice/readAll` 全部已读。 |
| 提交与归档 | `/req/seriesCheck`、`/req/submitNew`、`/req/submitChange`、`/check`、`/req/archive`、`/archiveInfo`、`/req/mergeTargets/{id}`、`/req/matchByName/{id}`、`/replaceCandidates`、`/{id}/replace`。 |
| 作废审核 | `POST /audit` 发起，`PUT /audit/audit/{id}` 审批，`GET /audit/list`、`/audit/{id}`、`/audit/file/{id}`、`/audit/users` 查询。 |
| 目录、版本和日志 | `/dirTree`、`/folder`、`/upload/*`、`/version/*`、`/tag/*`、`/download/*`、`/operlog/*`。日志导出使用 `POST /operlog/export` 与表单筛选参数。 |
| 派发和任务 | `/req/assignGroup`、`/combo/assignWithGroups`、`/combo/assignBatch`、`/project/search`、`/devtask/pendingDispatch`、`/devtask/processDefs`、`POST /devtask/dispatch`。派发返回顶层 `taskNo`、`taskId`。 |
| 工序动作 | `POST /req/process/complete` 使用 multipart，字段为 `processId`、可选 `remark`、`file` 和 `packageName`。`POST /req/process/verify` 使用 JSON，含 `processId`、`pass` 和可选 `remark`。 |
| 改派、编辑与返工 | `POST /devtask/reassignProcess`、`/devtask/updateInfo`、`/devtask/deleteAndRedispatch`、`/req/assign/reassign`、`/req/assign/close`、`/req/assign/terminate`、`/req/assign/rework`、`/req/assign/reworkTask`、`/req/assign/reworkProcess`。 |
| 报告和附件 | `GET /req/report/{id}` 可传 `taskId`，`/req/report/attach/{id}` 下载当前或历史工序附件，`/req/report/download/{id}`、`/req/task/attachZip/{id}`、`/req/task/allAttachZip/{id}`、`/devtask/attach/{id}` 下载附件。 |
| 软件开发任务书 | `GET /req/softwareTask/download/{taskId}/{kind}`。类别为 `instruction` 或 `requirements`，响应为 DOCX。 |

启动前将 `ERP_FILE_ROOT` 指向现有附件根目录。开发机可以使用仓库里的 `template/`，部署时可以用 `ERP_TASK_TEMPLATE_DIR` 指定现有 Word 模板。切换到新后端后重新登录。写入回归使用本地或测试数据库。


## 变更记录

| 日期 | 版本 | 内容 |
| --- | --- | --- |
| 2026-12-03 | v0.1 | 覆盖后端全部 101 条（范围错误） |
| 2026-12-03 | v0.2 | 收窄为已迁移页面，删除未迁移与若依自带接口 |
| 2026-12-04 | v1.0 | 真实联调：全部只读接口实测通过，响应示例替换为真实返回；修正 `home/summary` 的 `counts` 键名；补充列表 37 字段、日期双格式、`total` 为字符串、菜单 `path` 重复等实测结论；新增联调结论与已知问题 |
| 2026-12-04 | v1.1 | 派发页已改接真实接口（`api/processDispatch.ts`），新增第 5 章；修正返回位置不统一（`nextNo` / `reqItems` / `operlog`）与 `processName` 可能为空 |
| 2026-12-04 | v1.2 | 纠正 `/system/file/list` 的性能结论：08:35 测法漏传 `parentId` 导致全表返回；按真实调用复测为 104 ms / 6.8 KB，**不分页**，`total=rows.length`。第二次复测确认部署仍为旧构建 |
| 2026-12-04 | v1.3 | 按源码重算覆盖率：101 条已接 55、未接 46；待迁移章节细化为 12 组逐条清单（含 vue2 参考页面、迁移顺序、3 条待确认接口） |
| 2026-12-04 | v1.4 | 接入 42 条剩余接口。保留 4 条由现行流程覆盖或暂不开放的旧操作。 |
| 2026-12-04 | v1.5 | 适配派发记录接口下线，补齐已派发时间、未读通知和替换归档权限。 |
| 2026-12-04 | v1.6 | 侧栏路由扁平化，增加旧路由重定向、403 与 404，标明系统管理占位入口。 |
| 2026-12-05 | v1.7 | 补记 JDK 25 新后端的 P0–P4 接口和联调状态。 |
