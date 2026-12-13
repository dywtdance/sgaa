package org.sgaa.system.dto;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 菜单管理的请求与返回体（system.controller.MenuController）。菜单由开发随代码登记，后台只调整显示。 */
public final class MenuDto {

    private MenuDto() {
    }

    /**
     * @param permissions 挂在这个页面下的权限编码
     * @param locked      受保护：不能停用或隐藏（system.rule.SysRules.PROTECTED_ROUTES）
     */
    public record Node(long id, long parentId, String type, String name, String icon, String routeName, int sort,
            boolean visible, String status, String remark, List<String> permissions, boolean locked,
            List<Node> children) {
    }

    /** @param parentId 页面所在的目录；目录固定为 0（只有一级目录） */
    public record UpdateRequest(
            @NotBlank(message = "请填写菜单名称") String name,
            String icon,
            int sort,
            @NotNull(message = "请选择是否显示") Boolean visible,
            @NotBlank(message = "请选择状态") String status,
            Long parentId,
            String remark) {
    }
}
