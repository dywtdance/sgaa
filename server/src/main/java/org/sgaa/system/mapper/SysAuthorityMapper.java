package org.sgaa.system.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 后台账号的权限与菜单查询（跨 sys_user_role、sys_role、sys_role_permission、sys_role_menu 的联表）。
 * 只算“启用”状态的角色：角色停用后，其权限立即不算。
 *
 * <p>单独成一个接口，不放进由 tools/gen_entities.py 生成的 Mapper，重新生成实体时不会被覆盖。
 */
public interface SysAuthorityMapper {

    @Select("""
            SELECT DISTINCT p.code
            FROM sys_user_role ur
            JOIN sys_role r ON r.id = ur.role_id AND r.status = 'enabled'
            JOIN sys_role_permission rp ON rp.role_id = r.id
            JOIN sys_permission p ON p.id = rp.permission_id
            WHERE ur.user_id = #{userId}
            """)
    List<String> selectPermissionCodes(@Param("userId") long userId);

    @Select("""
            SELECT DISTINCT rm.menu_id
            FROM sys_user_role ur
            JOIN sys_role r ON r.id = ur.role_id AND r.status = 'enabled'
            JOIN sys_role_menu rm ON rm.role_id = r.id
            WHERE ur.user_id = #{userId}
            """)
    List<Long> selectMenuIds(@Param("userId") long userId);

    /** 某个角色拥有的权限编码。非超级管理员分配角色、编辑角色时，不能授出自己没有的权限。 */
    @Select("""
            SELECT p.code
            FROM sys_role_permission rp
            JOIN sys_permission p ON p.id = rp.permission_id
            WHERE rp.role_id = #{roleId}
            """)
    List<String> selectPermissionCodesByRole(@Param("roleId") long roleId);

    /** 启用状态、且拥有 super_admin 角色的后台账号数。防锁死：不能停用或撤销最后一名。 */
    @Select("""
            SELECT COUNT(DISTINCT u.id)
            FROM sys_user u
            JOIN sys_user_role ur ON ur.user_id = u.id
            JOIN sys_role r ON r.id = ur.role_id
            WHERE r.code = 'super_admin' AND u.status = 'enabled'
            """)
    long countEnabledSuperAdmins();

    @Select("""
            SELECT COUNT(*)
            FROM sys_user_role ur
            JOIN sys_role r ON r.id = ur.role_id
            WHERE ur.user_id = #{userId} AND r.code = 'super_admin'
            """)
    long countSuperAdminRole(@Param("userId") long userId);
}
