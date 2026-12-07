package com.hengbao.file.mapper;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.util.Date;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 读写需求审核历史。
 * @author pigzhu
 */
@Mapper
public interface RequirementCheckMapper {
    /**
     * 追加审核记录。
     * @param check 审核人、结果与状态变更
     */
    @Insert("""
            insert into sys_file_check (check_id, file_id, version_id, before_status, after_status,
               check_result, check_remark, check_by, check_by_name, check_time, create_by, create_time)
            values (#{checkId}, #{fileId}, #{versionId,jdbcType=VARCHAR}, #{beforeStatus}, #{afterStatus},
                    #{checkResult}, #{checkRemark}, #{checkBy}, #{checkByName}, getdate(), #{checkBy}, getdate())
            """)
    void insert(Check check);

    /**
     * 查询需求的每一次审核结果。
     * @param fileId 文件 ID
     * @return 按审核时间排列的记录
     */
    @Select("""
            select check_id, file_id, version_id, before_status, after_status,
                   check_result, check_remark, check_by, check_by_name, check_time
            from sys_file_check where file_id = #{fileId} order by check_time, check_id
            """)
    List<Check> checks(@Param("fileId") String fileId);

    /**
     * 需求或版本的审核记录。
     * @author pigzhu
     */
    record Check(String checkId, String fileId, String versionId, String beforeStatus, String afterStatus,
                 String checkResult, String checkRemark, String checkBy, String checkByName,
                 @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai") Date checkTime) {}
}
