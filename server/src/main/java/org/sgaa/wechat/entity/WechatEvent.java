package org.sgaa.wechat.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/**
 * 微信推送（表 wechat_event）。
 *
 * <p>由 V1__init_schema.sql 生成，字段与表一一对应；表结构变更时同步修改本类。
 * 用 @Getter/@Setter 而不是 @Data，避免 toString 输出密码哈希等字段（lombok.config）。
 */
@Getter
@Setter
@TableName("wechat_event")
public class WechatEvent {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 普通消息用 MsgId；事件用 openid + CreateTime + 事件类型 */
    private String dedupeKey;

    private String openid;

    /** event / text / ... */
    private String msgType;

    /** subscribe / unsubscribe / SCAN / ... */
    private String eventType;

    /** 扫码场景值（subscribe 时带 qrscene_ 前缀） */
    private String eventKey;

    /** 解密后的原始报文 */
    private String rawXml;

    /** received / processed / failed */
    private String status;

    private LocalDateTime processedAt;

    private String errorMsg;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
