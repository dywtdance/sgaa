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

    /**
     * @param account      登录名，或验证过的邮箱
     * @param captchaToken 拼图滑块通过后的一次性凭证（auth.captcha.CaptchaService）
     */
    public record LoginRequest(
            @NotBlank(message = "请输入登录名或邮箱") @Size(max = 128, message = "账号或密码错误") String account,
            @NotBlank(message = "请输入密码") @Size(max = 64, message = "账号或密码错误") String password,
            @NotBlank(message = "请先完成安全验证") String captchaToken) {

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
            boolean wechatBound, String avatarUrl) {
    }

    /**
     * 获取邮箱验证码（member.emailcode.EmailCodeService）。要先过拼图滑块。
     *
     * @param captchaToken 拼图滑块通过后的一次性凭证
     */
    public record EmailCodeRequest(
            @NotBlank(message = "请填写邮箱") String email,
            @NotBlank(message = "请先完成安全验证") String captchaToken) {

        @Override
        public String toString() {
            return "EmailCodeRequest[]";
        }
    }

    /**
     * @param cooldown  多少秒后才能再次获取
     * @param expiresIn 验证码有效秒数
     */
    public record EmailCodeSent(long cooldown, long expiresIn) {
    }

    /**
     * 通过邮箱验证码重置密码（member.service.MemberAuthService）。
     *
     * @param email       已验证的会员邮箱
     * @param emailCode   邮箱收到的 6 位验证码（一次有效）
     * @param newPassword 新密码（8–64 位，含字母和数字，不能与登录名或原密码相同）
     */
    public record ResetPasswordRequest(
            @NotBlank(message = "请填写邮箱") String email,
            @NotBlank(message = "请输入邮箱验证码") String emailCode,
            @NotBlank(message = "请输入新密码") @Size(max = 64, message = "密码长度为 8–64 位") String newPassword) {

        @Override
        public String toString() {
            return "ResetPasswordRequest[]";
        }
    }

    /**
     * 首次提交认证申请（游客）。邮箱必填并用验证码验证，手机号选填（docs/database.md 第 7 节 2026-12-14）。
     * 不再要安全验证：获取邮箱验证码时已经过了一次拼图滑块，提交时又必须带上邮箱验证码。
     *
     * @param wechatTicket 可选。已拿到微信身份时的一次性凭据（wechat.service.WechatTicketService），传了就随申请一起绑定微信；
     *                     不传则只建网站账号，之后再在“我的”里关联微信。微信绑定不是申请的前提。
     * @param emailCode    邮箱收到的 6 位验证码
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
            @NotBlank(message = "请填写邮箱") String email,
            @NotBlank(message = "请输入邮箱验证码") String emailCode,
            String recommender,
            String applyNote,
            @AssertTrue(message = "请阅读并同意隐私政策") boolean privacyAgreed) {

        @Override
        public String toString() {
            return "ApplyRequest[username=" + username + "]";
        }
    }

    /**
     * 被驳回后修改资料重新提交（登录名、密码不在这里改）。
     *
     * @param emailCode 邮箱改了、或原来的邮箱还没验证过时必填；邮箱没改且已验证时不需要
     */
    public record ResubmitRequest(
            @NotBlank(message = "请填写姓名") String realName,
            @NotNull(message = "请填写毕业年份") Integer gradYear,
            @NotBlank(message = "请填写院系专业") String major,
            String studentNo,
            String phone,
            @NotBlank(message = "请填写邮箱") String email,
            String emailCode,
            String recommender,
            String applyNote) {

        @Override
        public String toString() {
            return "ResubmitRequest[]";
        }
    }

    /**
     * 我的认证申请：重新提交时回填表单。
     *
     * @param emailVerified 当前邮箱已验证；重新提交时邮箱不改就不用再收验证码
     */
    public record Application(String realName, int gradYear, String major, String studentNo, String phone, String email,
            boolean emailVerified, String recommender, String applyNote, String status, String rejectReason,
            LocalDateTime submittedAt) {
    }
}
