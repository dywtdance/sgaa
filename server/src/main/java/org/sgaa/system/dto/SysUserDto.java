package org.sgaa.system.dto;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 后台账号管理的请求与返回体（system.controller.SysUserController）。 */
public final class SysUserDto {

    private SysUserDto() {
    }

    public record RoleRef(long id, String code, String name) {
    }

    /** 列表与详情。不含密码哈希。 */
    public record Item(long id, String username, String realName, String phone, Long memberId, String status,
            boolean mustChangePassword, LocalDateTime lastLoginTime, String lastLoginIp, List<RoleRef> roles,
            LocalDateTime createTime) {
    }

    public record CreateRequest(
            @NotBlank(message = "请填写登录名") String username,
            @NotBlank(message = "请填写姓名") String realName,
            String phone,
            Long memberId,
            List<Long> roleIds) {
    }

    public record UpdateRequest(
            @NotBlank(message = "请填写姓名") String realName,
            String phone,
            Long memberId) {
    }

    public record RolesRequest(@NotNull(message = "请选择角色") @Size(max = 50) List<Long> roleIds) {
    }

    /**
     * 新建账号或重置密码后返回的临时密码，只显示这一次。
     *
     * @param expiresAt 临时密码过期时间，过期后需再次重置
     */
    public record TempPasswordResponse(long id, String username, String tempPassword, LocalDateTime expiresAt) {

        @Override
        public String toString() {
            return "TempPasswordResponse[id=" + id + ", username=" + username + "]";
        }
    }
}
