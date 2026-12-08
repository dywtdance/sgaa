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
 * 外发记录（表 notification_delivery）。
 *
 * <p>由 V1__init_schema.sql 生成，字段与表一一对应；表结构变更时同步修改本类。
 * 用 @Getter/@Setter 而不是 @Data，避免 toString 输出密码哈希等字段（lombok.config）。
 */
@Getter
@Setter
@TableName("notification_delivery")
public class NotificationDelivery {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 发送验证码邮件时为空 */
    private Long notificationId;

    /** wechat_template / email */
    private String channel;

    /** member / admin */
    private String recipientType;

    private Long recipientId;

    /** 实际发往的 openid 或邮箱 */
    private String toAddress;

    /** 模板编码（不是微信模板 ID，ID 在配置中按环境映射） */
    private String templateCode;

    /** pending / sent / failed / skipped */
    private String status;

    /** not_subscribed / no_wechat / email_unverified */
    private String skipReason;

    private String errorCode;

    private String errorMsg;

    private Integer retryCount;

    private LocalDateTime sentAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
