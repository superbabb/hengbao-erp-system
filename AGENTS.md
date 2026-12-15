本电脑命令行环境使用pwsh指令, 不允许使用powershell。

本电脑提供python, nodejs, java, c++运行环境

本项目是Springboot+vue2的需求表管理系统，使用sqlserver作为数据库。

项目同时使用Vue3+TS作为前端，于erp-vue3文件夹中.

本地数据库连接必须使用sqlcmd -E命令连接, 本地数据库为DB_Compliance

服务器数据库连接信息必须通过环境变量引用，禁止直接写出地址或端口：

- 主机：`$DB_HOST`
- 端口：`$DB_PORT`
- 库名：`$DB_NAME`
- 测试库: `$DB_NAME_TEST`
- 密码:  `$DB_Pass`
- 用户名: `$DB_UserName`
- 服务器IP(59): `$DB_59`
- 用户名(59): `$DB_59_UNAME`
- 密码(59): `$DB_59_PASS`

任何数据库连接命令都必须使用上述变量，不得猜测或硬编码具体值。密码包含空格，应该使用SQLCMDPASSWORD

严禁探查环境变量的内容；一旦解析失败立即放弃尝试并告知我。

老工业化数据库实例名为`HBSS-SCRIP\SQL2K19`

用户名使用`sdpema`

密码使用环境变量`$NSDB_PASS`

localhost系统：
密码统一为123456a.

admin密码为"1q4w72e68r@hbgf"

测试环境系统:196.98.99.239:9051：
密码统一为123456a.
admin密码为"1q4w72e68r@hbgf"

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

密码统一为123456a.

admin密码为"1q4w72e68r@hbgf"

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

不要在前端用户做出操作时返回太长的提示，基本上只要提示能覆盖他们需要的信息即可，不要告诉他们还剩多少工序，或者需求表的状态等，他们不关心这个。所有提示都不要超过1行。

在我不做要求的前提下，不要进行编译测试，告知我验证的方法并由我自行验证。

如果由我进行验证，则当且仅当我反馈错误的情况时才认为验证失败。如果我没有回复验证结果则可以认为验证成功，或者暂时无需验证。

如果你需要进行数据操作，那么测试库的数据可以按照你认为合适的方式进行任何操作，不要进行备份和安全兼容等操作，测试库的数据操作按照简单的流程处理

本机使用edge浏览器开放远程调试功能在9222端口。使用mcp工具进行浏览器访问。

注释使用简短注释，保留业务事实，1.不要写入任何自我辩解 2.功能的取舍推论过程不要写入注释。 3. 当不确认是否应该写入注释时，默认不写入注释。

用例：可以接受的注释：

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



不可以接受的注释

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

