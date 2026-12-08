package org.sgaa.member.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/**
 * 会员（表 member）。
 *
 * <p>由 V1__init_schema.sql 生成，字段与表一一对应；表结构变更时同步修改本类。
 * 生成列 email_verified_key 由数据库计算，不在实体中。
 * 用 @Getter/@Setter 而不是 @Data，避免 toString 输出密码哈希等字段（lombok.config）。
 */
@Getter
@Setter
@TableName("member")
public class Member {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 登录名，唯一 */
    private String username;

    /** 前台显示名，默认取姓名；显示为「昵称 · 2016 届」 */
    private String nickname;

    /** 头像，upload_file.id */
    private Long avatarFileId;

    /** 真实姓名，2–20 字；后台与报名名单显示 */
    private String realName;

    /** 毕业年份，1950 至当年 + 4 */
    private Integer gradYear;

    /** 院系专业 */
    private String major;

    /** 学号，选填，1–20 位字母或数字 */
    private String studentNo;

    /** 手机号，选填，仅作联系方式，不验证；与邮箱至少填一个 */
    private String phone;

    /** 邮箱，选填 */
    private String email;

    /** 邮箱验证通过时间；验证过的邮箱可用于登录和接收验证码 */
    private LocalDateTime emailVerifiedAt;

    /** 推荐人，选填 */
    private String recommender;

    /** 申请备注 */
    private String applyNote;

    /** 个人简介 */
    private String bio;

    /** BCrypt 密码哈希 */
    private String passwordHash;

    /** 1=当前为临时密码，登录后必须修改 */
    private Boolean mustChangePassword;

    /** 临时密码过期时间（重置后 72 小时） */
    private LocalDateTime tempPasswordExpiresAt;

    /** pending 待审核 / approved 已认证 / rejected 已驳回 / disabled 已停用 */
    private String status;

    /** 最近一次驳回原因 */
    private String rejectReason;

    /** 最近一次提交（含重新提交）认证申请的时间 */
    private LocalDateTime submittedAt;

    /** 认证通过时间 */
    private LocalDateTime approvedAt;

    /** 同意的隐私政策版本，对应 site_setting privacy.policy */
    private String privacyVersion;

    /** 同意隐私政策的时间 */
    private LocalDateTime privacyAgreedAt;

    /** 最近登录时间 */
    private LocalDateTime lastLoginTime;

    @TableField(fill = FieldFill.INSERT)
    private Long createUser;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateUser;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
