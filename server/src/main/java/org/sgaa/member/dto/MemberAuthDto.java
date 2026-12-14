package org.sgaa.member.dto;

import java.time.LocalDateTime;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 前台登录与认证申请的请求与返回体（member.controller）。 */
public final class MemberAuthDto {

    private MemberAuthDto() {
    }

    /** @param account 登录名，或验证过的邮箱 */
    public record LoginRequest(
            @NotBlank(message = "请输入登录名或邮箱") @Size(max = 128, message = "账号或密码错误") String account,
            @NotBlank(message = "请输入密码") @Size(max = 64, message = "账号或密码错误") String password,
            @NotBlank(message = "请刷新验证码") String captchaId,
            @NotBlank(message = "请输入验证码") @Size(max = 8, message = "验证码错误或已过期") String captchaCode) {

        @Override
        public String toString() {
            return "LoginRequest[]";
        }
    }

    /**
     * 当前会员。前台据此显示状态卡片（待审核、已驳回、已停用）和互动入口。
     *
     * @param displayName 前台显示名：「昵称 · 2016 届」
     */
    public record Me(long id, String username, String nickname, String displayName, String realName, int gradYear,
            String major, String status, String rejectReason, boolean mustChangePassword, boolean emailVerified,
            boolean wechatBound) {
    }

    /**
     * 首次提交认证申请（游客）。
     *
     * @param wechatTicket 可选。已拿到微信身份时的一次性凭据（wechat.service.WechatTicketService），传了就随申请一起绑定微信；
     *                     不传则只建网站账号，之后再在“我的”里关联微信。微信绑定不是申请的前提。
     */
    public record ApplyRequest(
            String wechatTicket,
            @NotBlank(message = "请填写登录名") String username,
            @NotBlank(message = "请设置登录密码") String password,
            @NotBlank(message = "请填写姓名") String realName,
            @NotNull(message = "请填写毕业年份") Integer gradYear,
            @NotBlank(message = "请填写院系专业") String major,
            String studentNo,
            String phone,
            String email,
            String recommender,
            String applyNote,
            @AssertTrue(message = "请阅读并同意隐私政策") boolean privacyAgreed,
            @NotBlank(message = "请刷新验证码") String captchaId,
            @NotBlank(message = "请输入验证码") String captchaCode) {

        @Override
        public String toString() {
            return "ApplyRequest[username=" + username + "]";
        }
    }

    /** 被驳回后修改资料重新提交（登录名、密码不在这里改）。 */
    public record ResubmitRequest(
            @NotBlank(message = "请填写姓名") String realName,
            @NotNull(message = "请填写毕业年份") Integer gradYear,
            @NotBlank(message = "请填写院系专业") String major,
            String studentNo,
            String phone,
            String email,
            String recommender,
            String applyNote) {
    }

    /** 我的认证申请：重新提交时回填表单。 */
    public record Application(String realName, int gradYear, String major, String studentNo, String phone, String email,
            String recommender, String applyNote, String status, String rejectReason, LocalDateTime submittedAt) {
    }
}
