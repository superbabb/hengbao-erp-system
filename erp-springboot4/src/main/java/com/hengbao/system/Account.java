package com.hengbao.system;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import java.util.Date;

/**
 * 映射系统用户表中的账号、部门、状态和登录信息。
 * @author pigzhu
 */
@Data
@lombok.ToString(exclude = "password")
@TableName("sys_user")
public class Account {
    @TableId(type = IdType.AUTO)
    private Long userId;
    private Long deptId;
    private String userName;
    private String nickName;
    private String email;
    private String phonenumber;
    private String sex;
    private String avatar;
    @JsonIgnore
    private String password;
    private String status;
    private String delFlag;
    private String loginIp;
    private Date loginDate;
    private Date pwdUpdateDate;
    private String createBy;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date createTime;
    private String updateBy;
    private Date updateTime;
    private String remark;

    /**
     * 根据系统保留的用户 ID 判断账号是否为管理员。
     * @return 用户 ID 为 1 时返回 true
     */
    public boolean isAdmin() {
        return Long.valueOf(1).equals(userId);
    }
}
