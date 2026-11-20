package com.ruoyi.file.mapper;

import java.util.List;

import com.ruoyi.file.domain.SysFileMatch;
import com.ruoyi.file.domain.vo.FolderFileVo;
import com.ruoyi.file.domain.vo.FolderHideVo;
import com.ruoyi.file.domain.vo.FolderMatchVo;
import org.apache.ibatis.annotations.Param;

/**
 * 文件新旧匹配组 Mapper
 *
 * @author ruoyi
 */
public interface SysFileMatchMapper
{
    /** 含 doc/docx/xls/xlsx 子文件的文件夹清单，带左右两侧数量与完成标记 */
    List<FolderMatchVo> selectFolderList(@Param("onlyUnfinished") boolean onlyUnfinished,
                                         @Param("onlyOld") boolean onlyOld,
                                         @Param("keyword") String keyword);

    /** 某文件夹内参与匹配的文件 */
    List<FolderFileVo> selectFolderFiles(@Param("folderId") String folderId);

    SysFileMatch selectById(@Param("matchId") String matchId);

    SysFileMatch selectByNewFileId(@Param("newFileId") String newFileId);

    int insert(SysFileMatch match);

    /** 硬删：匹配是处理存量的一次性措施，不留历史 */
    int deleteById(@Param("matchId") String matchId);

    /** 把旧文件挂到组 */
    int bindOldFiles(@Param("matchId") String matchId, @Param("fileIds") List<String> fileIds);

    /** 解除一个组的全部旧文件绑定 */
    int unbindByMatchId(@Param("matchId") String matchId);

    /** 文件是否已被占用（旧文件看 match_id，新文件看 new_file_id） */
    int countFileTaken(@Param("fileId") String fileId);

    FolderFileVo selectFileById(@Param("fileId") String fileId);

    /** 根路径下的直接子文件夹，带是否已隐藏 */
    List<FolderHideVo> selectRootFolders();

    /** 清空隐藏配置（全量覆盖前调用） */
    int deleteAllHide();

    int insertHide(@Param("hideId") String hideId,
                   @Param("folderId") String folderId,
                   @Param("createBy") String createBy);
}
