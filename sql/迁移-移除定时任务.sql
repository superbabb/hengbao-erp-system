-- 移除定时任务（Quartz）相关数据
-- 适用：从含定时任务的版本升级到无定时任务版本时执行一次
-- 内容：
--   1. 删除定时任务菜单（110）及其 6 个按钮权限
--   2. 删除 sys_job / sys_job_log 业务表
--   3. 删除 Quartz 调度器所需的 11 张 QRTZ_* 表
-- 说明：QRTZ_* 表之间有外键，按子表到父表顺序删除
-- 幂等：重复执行不报错

SET NOCOUNT ON;

BEGIN TRANSACTION;
BEGIN TRY
    -- 1. 菜单：先清角色关联，再删按钮权限，最后删菜单本身
    DELETE FROM sys_role_menu
     WHERE menu_id = 110
        OR menu_id IN (SELECT menu_id FROM sys_menu WHERE parent_id = 110);

    DELETE FROM sys_menu WHERE parent_id = 110;
    DELETE FROM sys_menu WHERE menu_id = 110;

    -- 2. 业务表
    IF OBJECT_ID('sys_job_log', 'U') IS NOT NULL
        DROP TABLE sys_job_log;

    IF OBJECT_ID('sys_job', 'U') IS NOT NULL
        DROP TABLE sys_job;

    -- 3. Quartz 表：子表先删，父表后删
    IF OBJECT_ID('QRTZ_BLOB_TRIGGERS', 'U') IS NOT NULL
        DROP TABLE QRTZ_BLOB_TRIGGERS;

    IF OBJECT_ID('QRTZ_CRON_TRIGGERS', 'U') IS NOT NULL
        DROP TABLE QRTZ_CRON_TRIGGERS;

    IF OBJECT_ID('QRTZ_SIMPLE_TRIGGERS', 'U') IS NOT NULL
        DROP TABLE QRTZ_SIMPLE_TRIGGERS;

    IF OBJECT_ID('QRTZ_SIMPROP_TRIGGERS', 'U') IS NOT NULL
        DROP TABLE QRTZ_SIMPROP_TRIGGERS;

    IF OBJECT_ID('QRTZ_TRIGGERS', 'U') IS NOT NULL
        DROP TABLE QRTZ_TRIGGERS;

    IF OBJECT_ID('QRTZ_JOB_DETAILS', 'U') IS NOT NULL
        DROP TABLE QRTZ_JOB_DETAILS;

    IF OBJECT_ID('QRTZ_CALENDARS', 'U') IS NOT NULL
        DROP TABLE QRTZ_CALENDARS;

    IF OBJECT_ID('QRTZ_FIRED_TRIGGERS', 'U') IS NOT NULL
        DROP TABLE QRTZ_FIRED_TRIGGERS;

    IF OBJECT_ID('QRTZ_LOCKS', 'U') IS NOT NULL
        DROP TABLE QRTZ_LOCKS;

    IF OBJECT_ID('QRTZ_PAUSED_TRIGGER_GRPS', 'U') IS NOT NULL
        DROP TABLE QRTZ_PAUSED_TRIGGER_GRPS;

    IF OBJECT_ID('QRTZ_SCHEDULER_STATE', 'U') IS NOT NULL
        DROP TABLE QRTZ_SCHEDULER_STATE;

    COMMIT TRANSACTION;
    PRINT 'OK: 定时任务数据清理完成';
END TRY
BEGIN CATCH
    ROLLBACK TRANSACTION;
    PRINT 'FAILED: ' + ERROR_MESSAGE();
    THROW;
END CATCH
