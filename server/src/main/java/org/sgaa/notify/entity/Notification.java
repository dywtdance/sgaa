package org.sgaa.notify.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/**
 * 站内通知（表 notification）。
 *
 * <p>由 V1__init_schema.sql 生成，字段与表一一对应；表结构变更时同步修改本类。
 * 用 @Getter/@Setter 而不是 @Data，避免 toString 输出密码哈希等字段（lombok.config）。
 */
@Getter
@Setter
@TableName("notification")
public class Notification {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 事件编码，如 member.approved / event.registered / content.hidden / password.reset / member.applied / announcement */
    private String type;

    /** all 全站公告 / member 某个会员 / admin 后台 */
    private String audience;

    /** audience = member 时填写 */
    private Long targetMemberId;

    /** audience = admin 时填写，如 member:audit，发给拥有该权限的后台账号 */
    private String requiredPermission;

    private String title;

    private String content;

    /** 点击后跳转的页面路径 */
    private String link;

    /** 关联对象类型 */
    private String bizType;

    private Long bizId;

    /** 含临时密码的通知：过期或会员改密后正文中的临时密码替换为「已失效」 */
    private LocalDateTime expiresAt;

    @TableField(fill = FieldFill.INSERT)
    private Long createUser;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateUser;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
