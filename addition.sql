-- ============================================================
-- 模板文件存储方式改造
-- 说明：将 tpl_file 表的 file_content(nvarchar(max)) 列替换为 file_path(varchar)，
--       文件内容不再写入数据库，改为保存到服务器磁盘（可配置的 profile 路径下），
--       数据库仅保存磁盘文件路径。
-- 原表数据为测试数据，可随时删除。
-- ============================================================

-- 1. 删除原 file_content 列（原存 base64 文件内容）
ALTER TABLE [dbo].[tpl_file] DROP COLUMN [file_content];
GO

-- 2. 新增 file_path 列，存储磁盘绝对路径
ALTER TABLE [dbo].[tpl_file] ADD [file_path] [varchar](500) NULL;
GO
