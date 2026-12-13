package org.sgaa.system.dto;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 角色管理的请求与返回体（system.controller.RoleController）。 */
public final class RoleDto {

    private RoleDto() {
    }

    /** @param userCount 分配了这个角色的后台账号数 */
    public record Item(long id, String code, String name, String remark, boolean builtin, String status, int sort,
            long userCount) {
    }

    public record Detail(long id, String code, String name, String remark, boolean builtin, String status, int sort,
            List<Long> menuIds, List<Long> permissionIds) {
    }

    /** 分配角色时的下拉选项：只列启用的角色。 */
    public record Option(long id, String code, String name, boolean builtin) {
    }

    /**
     * 新建与修改。code 只在新建时使用，之后不可改；内置角色只能改名称、备注和排序。
     */
    public record SaveRequest(
            String code,
            @NotBlank(message = "请填写角色名称") String name,
            String remark,
            int sort,
            @NotBlank(message = "请选择状态") String status,
            @NotNull(message = "请选择菜单") @Size(max = 500) List<Long> menuIds,
            @NotNull(message = "请选择权限") @Size(max = 500) List<Long> permissionIds) {
    }

    /** 勾选权限用的树：菜单下挂它的操作权限。 */
    public record PermissionNode(long id, String type, String name, String routeName, boolean enabled,
            List<Permission> permissions, List<PermissionNode> children) {
    }

    public record Permission(long id, String code, String name, String remark) {
    }
}
