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
 * 会员微信绑定（表 member_wechat）。
 *
 * <p>由 V1__init_schema.sql 生成，字段与表一一对应；表结构变更时同步修改本类。
 * 用 @Getter/@Setter 而不是 @Data，避免 toString 输出密码哈希等字段（lombok.config）。
 */
@Getter
@Setter
@TableName("member_wechat")
public class MemberWechat {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** member.id，一个会员只绑一个微信 */
    private Long memberId;

    /** 服务号 openid，一个微信只绑一个会员 */
    private String openid;

    /** 开放平台 unionid，二期 App 打通身份用 */
    private String unionid;

    /** 是否关注服务号；未关注不推送模板消息 */
    private Boolean subscribed;

    /** 最近关注时间 */
    private LocalDateTime subscribedAt;

    /** 最近取消关注时间；取消关注只做标记，绑定保留 */
    private LocalDateTime unsubscribedAt;

    /** 绑定时间（换绑后为新的绑定时间） */
    private LocalDateTime boundAt;

    @TableField(fill = FieldFill.INSERT)
    private Long createUser;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateUser;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
