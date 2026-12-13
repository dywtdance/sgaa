package org.sgaa.system.rule;

/** 后台账号、角色、菜单共用的状态值与内置编码（V1、V2 迁移脚本）。 */
public final class SysConstants {

    public static final String STATUS_ENABLED = "enabled";
    public static final String STATUS_DISABLED = "disabled";

    /** 内置角色：拥有全部菜单与权限，不可删除、不可修改权限，不能撤销最后一名超级管理员。 */
    public static final String ROLE_SUPER_ADMIN = "super_admin";

    private SysConstants() {
    }
}
