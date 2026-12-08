package org.sgaa.system.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/**
 * 角色拥有的操作权限（表 sys_role_permission）。
 *
 * <p>由 V1__init_schema.sql 生成，字段与表一一对应；表结构变更时同步修改本类。
 * 本表为联合主键，MyBatis-Plus 的 xxxById 方法不可用，按条件构造器增删查。
 * 用 @Getter/@Setter 而不是 @Data，避免 toString 输出密码哈希等字段（lombok.config）。
 */
@Getter
@Setter
@TableName("sys_role_permission")
public class SysRolePermission {

    private Long roleId;

    private Long permissionId;

    @TableField(fill = FieldFill.INSERT)
    private Long createUser;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
