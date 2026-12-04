# ERP 前后端接口清单（Vue 2 基线）

> 本文件是 **vue2 时期整理的全量后端映射清单**，覆盖 `ruoyi-file-version` 下全部 101 个 HTTP 接口，用于 vue3 迁移时做对照基准。
> 已迁移接口、联调样例和 Vue 3 请求约定见 [ERP 前后端接口清单（Vue 3）](./ERP前后端接口清单vue3.md)。

表格使用后端原始路径。每节的路径前缀与表中子路径拼接。大括号是路径参数，表中另外列出查询、JSON 和表单参数。分页接口另支持 `pageNum` 和 `pageSize`。查询对象字段以 `ruoyi-file-version/src/main/java/com/ruoyi/file/domain` 下同名实体及对应 Mapper 的查询条件为准。

权限列列出 Controller 声明的权限。无单独权限注解的接口仍走登录校验，业务内可能继续检查身份或数据范围。普通 JSON 从 `data` 取业务数据（如有），分页从顶层取 `rows` 和 `total`。

## 需求提交、审核与归档

路径前缀 `/system/file`，源文件 `FileReqController.java`。

| 方法 | 子路径 | 入参 | 返回 | 权限 |
| --- | --- | --- | --- | --- |
| POST | `/check` | JSON `{ fileId, checkResult, remark, targetPath, mergeIntoFileId, projectName, tags }` | JSON | `system:file:check:audit` |
| POST | `/req/submitNew` | 表单 `file`、`fileName`、`remark` | JSON | `system:file:req:submit` |
| GET | `/req/seriesCheck` | 查询 `fileName` | JSON，按文件名检查需求系列 | `system:file:req:submit` |
| POST | `/req/submitChange` | 表单 `file`、`fileId`、`tags`、`remark` | JSON，`tags` 是字符串参数 | `system:file:req:edit` |
| GET | `/req/auditCenter/list` | 查询 `auditTab` 和 `FileManage` 筛选字段 | 分页 | `system:file:audit:center` |
| GET | `/req/mySubmit/list` | 查询 `FileManage 字段` | 分页 | `system:file:req:mysubmit` |
| GET | `/home/summary` | — | JSON，`data` 含角色、身份和计数 | — |
| GET | `/req/timeline/{fileId}` | 查询 `scope` | JSON，`data.checks`、`data.logs`，非 `public` 范围另有 `data.assigns` | `system:file:list` |
| GET | `/req/mergeTargets/{parentId}` | — | JSON | `system:file:check:audit` |
| GET | `/req/matchByName/{fileId}` | — | JSON | `system:file:check:audit` |
| POST | `/req/archive` | JSON `{ fileId, targetPath, projectName, tags, mergeIntoFileId, remark }` | JSON | `system:file:check:audit` |

## 需求库、目录与替换归档件

路径前缀 `/system/file`，源文件 `FileManageController.java`。

| 方法 | 子路径 | 入参 | 返回 | 权限 |
| --- | --- | --- | --- | --- |
| POST | `/upload/batch` | 表单 `files`（可重复）、`FileManage` 字段、`skipDuplicateCheck`、`retryUpload` | JSON，逐文件读取 `data` 里的结果 | `system:file:upload` |
| POST | `/upload/batchInDirectory` | 表单 `files`（可重复）、`FileManage` 字段、`parentId`、`parentPath`、`skipDuplicateCheck`、`retryUpload` | JSON，逐文件读取 `data` 里的结果 | `system:file:upload` |
| GET | `/download/{fileId}` | — | 文件 | `system:file:download` |
| POST | `/download/batch` | JSON `{ fileIds: string[] }` | 文件，ZIP | `system:file:batchDownload` |
| PUT | `/invalid/{fileIds}` | — | JSON | `system:file:invalid` |
| PUT | `/restore/{fileIds}` | — | JSON | `system:file:invalid` |
| PUT | `/move/{fileId}` | 查询 `targetPath` | JSON | `system:file:move` |
| GET | `/tag/{fileId}` | — | JSON | `system:file:tag` |
| PUT | `/tag/{fileId}` | JSON `{ tags: string[] }` | JSON | `system:file:tag` |
| GET | `/tag/version/{versionId}` | — | JSON | `system:file:tag` |
| PUT | `/tag/version/{versionId}` | JSON `{ tags: string[] }` | JSON | `system:file:tag` |
| DELETE | `/{fileIds}` | — | JSON | `system:file:remove` |
| POST | `/batchRemove` | JSON `string[]` | JSON | `system:file:remove` |
| DELETE | `/batch/{fileIds}` | — | JSON | `system:file:remove` |
| DELETE | `/folder/{folderId}` | — | JSON | `system:file:remove` |
| POST | `/folder` | JSON `FileManage`，见旧版 `createFolder` 调用 | JSON | `system:file:new_folder` |
| GET | `/dirTree` | — | JSON | `system:file:list` |
| GET | `/list` | 查询 `FileManage` 字段，目录 ID 与路径均省略时默认根目录 | 目录列表（`rows`、`total`，不分页） | `system:file:list` |
| GET | `/users` | — | JSON | `system:file:list` |
| GET | `/archiveInfo` | 查询 `fileId` | JSON | `system:file:list` |
| GET | `/replaceCandidates` | 查询 `keyword` | JSON | `system:file:list` |
| POST | `/{fileId}/replace` | 表单 `file` | JSON | `system:file:check:audit` |

## 文件版本

路径前缀 `/system/file`，源文件 `FileVersionController.java`。

| 方法 | 子路径 | 入参 | 返回 | 权限 |
| --- | --- | --- | --- | --- |
| GET | `/version/list/{fileId}` | — | JSON，`data` 为版本列表 | `system:file:version:list` |
| POST | `/upload/version` | 表单 `file`、`fileId`、`versionName`、`versionDesc`、`tags` | JSON，`tags` 是字符串参数 | `system:file:version` |
| GET | `/download/version/{versionId}` | — | 文件 | `system:file:version:download` |
| PUT | `/version/set/{versionId}/{fileId}` | — | JSON | `system:file:version:set` |
| PUT | `/version/invalid/{versionIds}` | — | JSON | `system:file:version:invalid` |
| PUT | `/version/restore/{versionIds}` | — | JSON | `system:file:version:restore` |
| DELETE | `/version/{versionIds}` | — | JSON | `system:file:version:remove` |

## 派到组、工序流转及任务附件

路径前缀 `/system/file/req`，源文件 `FileAssignController.java`。

| 方法 | 子路径 | 入参 | 返回 | 权限 |
| --- | --- | --- | --- | --- |
| POST | `/assignGroup` | JSON `{ fileId, groupCodes: string[], remark, requirementList: string[] }` | JSON | `system:file:check:audit` |
| GET | `/softwareTask/download/{taskId}/{kind}` | — | 文件 | `system:file:list` |
| POST | `/assign/reassign` | JSON `{ assignId, newDevUserId, remark }` | JSON | `system:file:assign:staff` |
| POST | `/assign/rework` | JSON `{ assignId, fromProcessId, newDevUserId, remark }` | JSON | `system:file:assign:staff` 或 `system:file:assign:team` |
| POST | `/assign/reworkTask` | JSON `{ taskId, fromProcessCode, newDevUserId, remark }` | JSON | `system:file:assign:staff` 或 `system:file:assign:team` |
| POST | `/assign/close` | JSON `{ assignId, remark }` | JSON | `system:file:assign:staff` 或 `system:file:assign:team` |
| POST | `/assign/terminate` | JSON `{ assignId, lineType, remark }` | JSON | `system:file:assign:staff` 或 `system:file:assign:team` |
| POST | `/assign/reworkProcess` | JSON `{ taskId, processCode, newDevUserId, remark }` | JSON | `system:file:assign:staff` 或 `system:file:assign:team` |
| GET | `/report/{fileId}` | 查询 `taskId` | JSON | `system:file:list` |
| GET | `/report/attach/{processId}` | — | 文件 | `system:file:list` |
| GET | `/report/download/{fileId}` | — | 文件 | `system:file:list` |
| GET | `/task/allAttachZip/{taskId}` | — | 文件 | `system:file:list` |
| GET | `/task/attachZip/{taskId}` | — | 文件 | `system:file:list` |
| GET | `/devUsers/{groupCode}` | — | JSON | `system:file:assign:staff` |
| GET | `/data/list` | 查询 `done` | JSON | `system:file:task:list` |
| GET | `/myTasks` | 查询 `status` | JSON | `system:file:task:list` |
| POST | `/process/complete` | 表单 `file`、`processId`、`remark` | JSON，附件规则随工序变化 | `system:file:dev:finish` |
| POST | `/process/verify` | JSON `{ processId, pass: boolean, remark }` | JSON | `system:file:dev:verify` |
| GET | `/dispatcher/tasks` | — | JSON | `system:file:task:list` |
| GET | `/process/list/{fileId}` | — | JSON | `system:file:list` |
| GET | `/assign/list/{fileId}` | — | JSON | `system:file:list` |

## 组内任务与派发

路径前缀 `/system/file/devtask`，源文件 `SysDevTaskController.java`。

| 方法 | 子路径 | 入参 | 返回 | 权限 |
| --- | --- | --- | --- | --- |
| GET | `/list` | 查询 `SysDevTask 字段` | 分页 | `system:file:task:list` |
| GET | `/nextNo` | 查询 `category`、`lineType` | JSON | `system:file:assign:staff` |
| GET | `/processDefs` | 查询 `lineType`、`fileId`、`taskId` | JSON | `system:file:assign:staff` |
| GET | `/reqItems` | 查询 `fileId`、`lineType` | JSON，`data` 是条目列表，顶层另有 `source` | `system:file:assign:staff` |
| GET | `/admin/all` | 查询 `pageNum, pageSize, keyword, groupCodes, categories, developUserId, finishBegin, finishEnd, sortBy` | JSON，内部检查管理员身份，分页结果在 `data` | — |
| GET | `/attach/{taskId}` | — | 文件 | `system:file:task:list` |
| POST | `/dispatch` | JSON `{ fileId, assignId, lineType, projectType, category, orderNo, projectName, remark, taskId, fileIds, items, requirements }` | JSON | `system:file:assign:staff` |
| GET | `/pendingDispatch` | 查询 `groupCode` | JSON | `system:file:assign:staff` |
| GET | `/pendingUpperVerify` | — | JSON | `system:file:dev:verify` 或 `system:file:assign:team` |
| GET | `/searchFiles` | 查询 `keyword` | JSON | `system:file:assign:staff` |
| POST | `/updateInfo` | JSON `{ taskId, addFileIds, removeFileIds, projectName, projectType, category, orderNo, remark, workerRemark, expectFinishTime, requirements }` | JSON | `system:file:assign:staff` |
| GET | `/searchAttachable/{taskId}` | 查询 `keyword` | JSON | `system:file:assign:staff` |
| GET | `/changeLogs/{taskId}` | — | JSON | `system:file:task:list` |
| GET | `/searchArchivedByProject` | 查询 `projectId`、`excludeFileId` | JSON | `system:file:assign:staff` |
| POST | `/reassignProcess` | JSON `{ processId, devUserId, remark }` | JSON | `system:file:assign:staff` |
| GET | `/myTasks` | 查询 `tab` | JSON | `system:file:task:list` |
| GET | `/taskFiles/{taskId}` | — | JSON | `system:file:task:list` |
| GET | `/processHistory/{taskId}` | — | JSON | `system:file:task:list` |
| POST | `/deleteAndRedispatch` | JSON `{ fileId, lineType }` | JSON | `system:dev:task:assign` |

## 派发总览

路径前缀 `/system/file/dispatch-overview`，源文件 `FileDispatchOverviewController.java`。

| 方法 | 子路径 | 入参 | 返回 | 权限 |
| --- | --- | --- | --- | --- |
| GET | `/list` | 查询 `fileName` | 分页 | `system:file:dispatch:list` |
| GET | `/lines` | 查询 `fileId` | JSON | `system:file:dispatch:list` |

## 项目查询

路径前缀 `/system/file/project`，源文件 `SysProjectController.java`。

| 方法 | 子路径 | 入参 | 返回 | 权限 |
| --- | --- | --- | --- | --- |
| GET | `/list` | 查询 `SysProject 字段` | 分页 | `system:project:list` |
| GET | `/search` | 查询 `keyword` | JSON | `system:file:assign:staff` |
| GET | `/files` | 查询 `projectId`、`groupCode` | JSON | `system:file:assign:staff` |
| GET | `/status` | 查询 `projectId` | JSON | `system:file:assign:staff` |

## 个人站内通知

路径前缀 `/system/notice`，源文件 `SysUserNoticeController.java`。

| 方法 | 子路径 | 入参 | 返回 | 权限 |
| --- | --- | --- | --- | --- |
| GET | `/unread` | — | JSON | — |
| PUT | `/read` | JSON `{ ids: [...] }` | JSON | — |
| PUT | `/readAll` | — | JSON | — |

## 文件审核

路径前缀 `/system/file/audit`，源文件 `FileAuditController.java`。

| 方法 | 子路径 | 入参 | 返回 | 权限 |
| --- | --- | --- | --- | --- |
| POST | `（前缀本身）` | JSON `FileAudit`，见旧版 `addAudit` 调用 | JSON | `system:file:audit:add` |
| PUT | `/audit/{auditId}` | 查询 `auditStatus`、`auditRemark` | JSON | `system:file:audit:audit` |
| GET | `/list` | 查询 `FileAudit 字段` | 分页 | `system:file:audit:list` |
| GET | `/{auditId}` | — | JSON | `system:file:audit:query` |
| GET | `/file/{fileId}` | — | JSON | `system:file:audit:query` |
| GET | `/users` | — | JSON | `system:file:audit:list` |

## 文件业务日志

路径前缀 `/system/file/operlog`，源文件 `FileOperLogController.java`。

| 方法 | 子路径 | 入参 | 返回 | 权限 |
| --- | --- | --- | --- | --- |
| DELETE | `/clean` | — | JSON | `system:file:operlog:remove` |
| DELETE | `/{operIds}` | — | JSON | `system:file:operlog:remove` |
| GET | `/list` | 查询 `FileOperLog 字段` | 分页 | `system:file:operlog:list` 或 `system:file:assign:staff` |
| GET | `/{operId}` | — | JSON | `system:file:operlog:query` |
| POST | `/export` | 表单 `FileOperLog` 查询字段 | 文件 | `system:file:operlog:export` |
| GET | `/stats` | 查询 `FileOperLog 字段` | JSON | `system:file:operlog:list` |
