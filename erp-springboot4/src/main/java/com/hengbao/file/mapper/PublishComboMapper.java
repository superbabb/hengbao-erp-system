package com.hengbao.file.mapper;

import com.hengbao.file.domain.PublishCombo;
import com.hengbao.file.domain.PublishComboItem;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 查询发布组合及成员需求，关联派发和关闭信息。
 * @author pigzhu
 */
@Mapper
public interface PublishComboMapper {
    /**
     * 按 ID 查询组合及其派发、关闭等属性。
     * @param comboId 发布组合 ID
     * @return 组合记录，不存在时为 null
     */
    @Select("""
            select combo_id, combo_key, combo_label, elem_count, industrial_code, status,
                   assign_id, assign_by, assign_time, group_code, remark,
                   close_flag, close_by, close_by_name, close_time, close_remark,
                   create_by, create_time, del_flag
              from sys_req_combo
             where combo_id = #{comboId}
            """)
    PublishCombo find(@Param("comboId") String comboId);

    /**
     * 查询包含指定需求的未删除发布组合。
     * @param fileId 需求表 ID
     * @return 未派发组合优先、再按创建时间倒序排列的组合列表
     */
    @Select("""
            select c.combo_id, c.combo_key, c.combo_label, c.elem_count, c.industrial_code, c.status,
                   c.assign_id, c.assign_by, c.assign_time, c.group_code, c.remark,
                   c.close_flag, c.close_by, c.close_by_name, c.close_time, c.close_remark,
                   c.create_by, c.create_time, c.del_flag
              from sys_req_combo c
             where c.del_flag = '0'
               and exists (select 1 from sys_req_combo_item i
                            where i.combo_id = c.combo_id and i.file_id = #{fileId})
             order by case when c.status = '0' then 0 else 1 end, c.create_time desc, c.combo_id desc
            """)
    List<PublishCombo> byFile(@Param("fileId") String fileId);

    /**
     * 批量查询组合成员及关联的需求信息。
     * @param comboIds 非空发布组合 ID 列表
     * @return 按组合内顺序排列的成员记录
     */
    @Select("""
            <script>
            select i.item_id, i.combo_id, i.elem_seq, i.file_id, i.version_id, i.create_time,
                   sf.file_name, sf.req_code, sf.audit_status
              from sys_req_combo_item i
              left join sys_file sf on sf.file_id = i.file_id
             where i.combo_id in
             <foreach collection="comboIds" item="cid" open="(" separator="," close=")">#{cid}</foreach>
             order by i.combo_id, i.elem_seq asc
            </script>
            """)
    List<PublishComboItem> items(@Param("comboIds") List<String> comboIds);
}
