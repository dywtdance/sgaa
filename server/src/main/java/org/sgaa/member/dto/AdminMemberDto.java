package org.sgaa.member.dto;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 后台会员管理的请求与返回体（member.controller.AdminMemberController）。后台显示真名与完整联系方式。 */
public final class AdminMemberDto {

    private AdminMemberDto() {
    }

    public record Item(long id, String username, String nickname, String realName, int gradYear, String major,
            String phone, String email, String status, LocalDateTime submittedAt, LocalDateTime approvedAt,
            boolean wechatBound) {
    }

    /**
     * @param wechat 微信绑定情况；openid 不返回
     * @param logs   审核与状态变更记录，最新的在前
     */
    public record Detail(long id, String username, String nickname, String realName, int gradYear, String major,
            String studentNo, String phone, String email, boolean emailVerified, String recommender, String applyNote,
            String status, String rejectReason, LocalDateTime submittedAt, LocalDateTime approvedAt,
            LocalDateTime lastLoginTime, LocalDateTime createTime, Wechat wechat, List<AuditLog> logs) {
    }

    public record Wechat(boolean subscribed, LocalDateTime boundAt) {
    }

    /**
     * @param operator 后台操作人姓名；会员自己提交时为空
     * @param snapshot 提交时的申请内容（JSON），只有提交、重新提交有
     */
    public record AuditLog(long id, String action, String fromStatus, String toStatus, String reason, String operator,
            String snapshot, LocalDateTime createTime) {
    }

    /** 重置密码的结果：临时密码只返回这一次。toString 不输出密码，避免进日志。 */
    public record TempPassword(long id, String username, String tempPassword, LocalDateTime expiresAt) {

        @Override
        public String toString() {
            return "TempPassword[id=" + id + ", username=" + username + "]";
        }
    }

    public record ReasonRequest(@Size(max = 255, message = "原因最多 255 个字") String reason) {
    }

    public record RejectRequest(
            @NotBlank(message = "请填写驳回原因") @Size(max = 255, message = "原因最多 255 个字") String reason) {
    }
}
