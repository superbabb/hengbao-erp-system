package com.hengbao.system;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.util.Date;
import lombok.Data;

/**
 * 映射系统角色及角色分配状态。
 * @author pigzhu
 */
@Data
@TableName("sys_role")
public class SystemRole {
    @TableId(type = IdType.AUTO)
    private Long roleId;
    private String roleName;
    private String roleKey;
    private Integer roleSort;
    private String dataScope;
    private Boolean menuCheckStrictly;
    private Boolean deptCheckStrictly;
    private String status;
    private String delFlag;
    private String createBy;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date createTime;
    private String updateBy;
    private Date updateTime;
    private String remark;

    /**
     * 判断是否为系统保留的管理员角色。
     * @return 角色 ID 为 1 时返回 true
     */
    public boolean isAdmin() {
        return Long.valueOf(1).equals(roleId);
    }
}
