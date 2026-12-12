package com.ruoyi.file.mapper;

import java.util.List;

import com.ruoyi.file.domain.SysIndChecklist;
import com.ruoyi.file.domain.SysIndChecklistFile;
import org.apache.ibatis.annotations.Param;

/**
 * 工业化检查表 Mapper
 *
 * @author ruoyi
 */
public interface SysIndChecklistMapper
{
    /** 某工业化单下的检查表，按编号排序，带文件条目数 */
    List<SysIndChecklist> selectByParamId(@Param("paramId") String paramId);

    /** 某工业化单号下的检查表；单还没导入时用 */
    List<SysIndChecklist> selectByIndustrialCode(@Param("industrialCode") String industrialCode);

    /** 某检查表的 SVN 文件条目，按旧系统顺序 */
    List<SysIndChecklistFile> selectFiles(@Param("checklistId") String checklistId);

    /** 某工业化单下全部检查表的 SVN 文件，平铺返回 */
    List<SysIndChecklistFile> selectFilesByParamId(@Param("paramId") String paramId);

    SysIndChecklist selectById(@Param("checklistId") String checklistId);

    /** 把尚未关联的单回填 param_id；补单后调用 */
    int rebindParamId(@Param("paramId") String paramId, @Param("industrialCode") String industrialCode);

    /** 按检查表编号取一条；开发提交的占位检查表靠它复用 */
    SysIndChecklist selectByCheckCode(@Param("checkCode") String checkCode);

    /** 新建检查表；开发提交 SVN 地址时建占位检查表 */
    int insertChecklist(SysIndChecklist checklist);

    /** 批量写入 SVN 文件条目 */
    int batchInsertFiles(@Param("list") List<SysIndChecklistFile> list);

    /** 按文件 ID 取一条 */
    SysIndChecklistFile selectFileById(@Param("fileId") String fileId);

    /** 改文件名与 SVN 地址 */
    int updateFile(@Param("fileId") String fileId,
                   @Param("fileName") String fileName,
                   @Param("svnUrl") String svnUrl);

    /** 软删一条文件 */
    int softDeleteFile(@Param("fileId") String fileId);
}
