package org.sgaa.auth.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/**
 * refresh token（表 refresh_token）。
 *
 * <p>由 V1__init_schema.sql 生成，字段与表一一对应；表结构变更时同步修改本类。
 * 用 @Getter/@Setter 而不是 @Data，避免 toString 输出密码哈希等字段（lombok.config）。
 */
@Getter
@Setter
@TableName("refresh_token")
public class RefreshToken {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** member 前台会员 / admin 后台账号 */
    private String subjectType;

    /** member.id 或 sys_user.id */
    private Long subjectId;

    /** refresh token 的 SHA-256（十六进制），不存原文 */
    private String tokenHash;

    /** 令牌链：同一次登录轮换产生的令牌共用；旧令牌被重复使用时整条作废 */
    private String familyId;

    private LocalDateTime expiresAt;

    /** 已被轮换（换出了新令牌）的时间 */
    private LocalDateTime usedAt;

    /** 作废时间 */
    private LocalDateTime revokedAt;

    /** logout / reuse_detected / password_changed / disabled / role_changed / password_reset */
    private String revokeReason;

    private String ip;

    private String userAgent;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
