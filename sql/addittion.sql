
use DB_Compliance;
-- 导出  表 filedb.sys_file 结构
IF NOT EXISTS (SELECT * FROM sysobjects WHERE name='sys_file' AND xtype='U')
BEGIN
CREATE TABLE [sys_file] (
    [file_id] VARCHAR(50) COLLATE Chinese_PRC_CI_AS NOT NULL DEFAULT '',
    [file_name] VARCHAR(200) COLLATE Chinese_PRC_CI_AS NOT NULL,
    [file_type] VARCHAR(50) COLLATE Chinese_PRC_CI_AS NULL,
    [file_size] BIGINT NULL,
    [file_path] VARCHAR(200) COLLATE Chinese_PRC_CI_AS NOT NULL,
    [file_url] VARCHAR(200) COLLATE Chinese_PRC_CI_AS NULL,
    [is_folder] VARCHAR(1) COLLATE Chinese_PRC_CI_AS NULL DEFAULT '0',
    [parent_id] VARCHAR(50) COLLATE Chinese_PRC_CI_AS NULL,
    [current_path] VARCHAR(200) COLLATE Chinese_PRC_CI_AS NULL DEFAULT '/',
    [business_type] VARCHAR(10) COLLATE Chinese_PRC_CI_AS NULL,
    [project_id] VARCHAR(100) COLLATE Chinese_PRC_CI_AS NULL,
    [project_name] VARCHAR(200) COLLATE Chinese_PRC_CI_AS NULL,
    [download_count] INT NOT NULL DEFAULT 0,
    [remark] VARCHAR(200) COLLATE Chinese_PRC_CI_AS NULL,
    [create_by] VARCHAR(64) COLLATE Chinese_PRC_CI_AS NOT NULL,
    [create_time] DATETIME NOT NULL DEFAULT getdate(),
    [update_by] VARCHAR(64) COLLATE Chinese_PRC_CI_AS NULL,
    [update_time] DATETIME NULL,
    [delete_flag] VARCHAR(1) COLLATE Chinese_PRC_CI_AS NULL DEFAULT '0',
    CONSTRAINT [PK_sys_file] PRIMARY KEY ([file_id])
    )
END;


-- 导出  表 filedb.sys_file_oper_log 结构
IF NOT EXISTS (SELECT * FROM sysobjects WHERE name='sys_file_oper_log' AND xtype='U')
BEGIN
CREATE TABLE [sys_file_oper_log] (
    [oper_id] VARCHAR(50) COLLATE Chinese_PRC_CI_AS NOT NULL,
    [file_id] VARCHAR(50) COLLATE Chinese_PRC_CI_AS NULL,
    [version_id] VARCHAR(50) COLLATE Chinese_PRC_CI_AS NULL,
    [oper_type] VARCHAR(20) COLLATE Chinese_PRC_CI_AS NOT NULL,
    [oper_user_id] BIGINT NOT NULL,
    [oper_user_name] VARCHAR(30) COLLATE Chinese_PRC_CI_AS NULL,
    [oper_user_nick_name] VARCHAR(30) COLLATE Chinese_PRC_CI_AS NULL,
    [oper_ip] VARCHAR(128) COLLATE Chinese_PRC_CI_AS NULL,
    [oper_time] DATETIME NOT NULL DEFAULT getdate(),
    [file_name] VARCHAR(255) COLLATE Chinese_PRC_CI_AS NULL,
    [file_size] BIGINT NULL,
    [business_type] VARCHAR(50) COLLATE Chinese_PRC_CI_AS NULL,
    [project_name] VARCHAR(100) COLLATE Chinese_PRC_CI_AS NULL,
    [remark] VARCHAR(500) COLLATE Chinese_PRC_CI_AS NULL,
    [version_number] VARCHAR(50) COLLATE Chinese_PRC_CI_AS NULL,
    [create_by] VARCHAR(64) COLLATE Chinese_PRC_CI_AS NULL,
    [create_time] DATETIME NULL DEFAULT getdate(),
    [update_by] VARCHAR(64) COLLATE Chinese_PRC_CI_AS NULL,
    [update_time] DATETIME NULL DEFAULT getdate(),
    CONSTRAINT [PK_sys_file_oper_log] PRIMARY KEY ([oper_id])
    )
END;


-- 导出  表 filedb.sys_file_version 结构
IF NOT EXISTS (SELECT * FROM sysobjects WHERE name='sys_file_version' AND xtype='U')
BEGIN
CREATE TABLE [sys_file_version] (
    [version_id] VARCHAR(50) COLLATE Chinese_PRC_CI_AS NOT NULL,
    [file_id] VARCHAR(50) COLLATE Chinese_PRC_CI_AS NOT NULL,
    [file_name] VARCHAR(200) COLLATE Chinese_PRC_CI_AS NULL,
    [version_name] VARCHAR(100) COLLATE Chinese_PRC_CI_AS NOT NULL,
    [version_desc] VARCHAR(100) COLLATE Chinese_PRC_CI_AS NULL,
    [version_number] VARCHAR(50) COLLATE Chinese_PRC_CI_AS NOT NULL,
    [file_path] VARCHAR(200) COLLATE Chinese_PRC_CI_AS NOT NULL,
    [file_size] BIGINT NULL,
    [is_current] CHAR(1) COLLATE Chinese_PRC_CI_AS NULL DEFAULT '0',
    [create_by] VARCHAR(64) COLLATE Chinese_PRC_CI_AS NOT NULL,
    [create_time] DATETIME NOT NULL DEFAULT getdate(),
    [update_by] VARCHAR(64) COLLATE Chinese_PRC_CI_AS NOT NULL,
    [update_time] DATETIME NOT NULL DEFAULT getdate(),
    [remark] VARCHAR(100) COLLATE Chinese_PRC_CI_AS NULL,
    [delete_flag] VARCHAR(1) COLLATE Chinese_PRC_CI_AS NULL DEFAULT '0',
    [download_count] INT NOT NULL DEFAULT 0,
    CONSTRAINT [PK_sys_file_version] PRIMARY KEY ([version_id])
    )
END;