package com.hengbao.file.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hengbao.file.domain.FileLogRow;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 保存文件业务日志并按授权进行清理。
 * @author pigzhu
 */
@Mapper
public interface FileOperationMapper extends BaseMapper<FileLogRow> {
    /**
     * 清理所有文件业务日志。
     * @return 删除记录数
     */
    @Delete("delete from sys_file_oper_log")
    int clean();

    /**
     * 删除指定的文件业务日志。
     * @param ids 非空日志 ID 列表
     */
    @Delete("""
            <script>
            delete from sys_file_oper_log where oper_id in
              <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    void remove(@Param("ids") List<String> ids);
}
