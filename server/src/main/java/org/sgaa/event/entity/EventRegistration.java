package org.sgaa.event.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/**
 * 活动报名（表 event_registration）。
 *
 * <p>由 V1__init_schema.sql 生成，字段与表一一对应；表结构变更时同步修改本类。
 * 用 @Getter/@Setter 而不是 @Data，避免 toString 输出密码哈希等字段（lombok.config）。
 */
@Getter
@Setter
@TableName("event_registration")
public class EventRegistration {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long eventId;

    private Long memberId;

    /** 报名人姓名 */
    private String name;

    /** 11 位中国大陆手机号，报名时必填 */
    private String phone;

    /** 报名人数 1–5 */
    private Integer attendees;

    private String remark;

    /** confirmed / cancelled；取消后重新报名复用本行 */
    private String status;

    private LocalDateTime cancelledAt;

    private Boolean checkedIn;

    /** 签到操作人见 update_user */
    private LocalDateTime checkedInAt;

    @TableField(fill = FieldFill.INSERT)
    private Long createUser;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateUser;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
