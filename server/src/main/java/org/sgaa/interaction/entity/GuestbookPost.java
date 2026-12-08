package org.sgaa.interaction.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/**
 * 留言板主留言（表 guestbook_post）。
 *
 * <p>由 V1__init_schema.sql 生成，字段与表一一对应；表结构变更时同步修改本类。
 * 用 @Getter/@Setter 而不是 @Data，避免 toString 输出密码哈希等字段（lombok.config）。
 */
@Getter
@Setter
@TableName("guestbook_post")
public class GuestbookPost {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 作者；后台人员以关联的会员账号发言 */
    private Long memberId;

    /** 主题标签，category.scope = guestbook */
    private Long categoryId;

    /** 纯文本，输出时转义 */
    private String content;

    /** approved 公开 / hidden 下架（先发后审） */
    private String status;

    /** pending 待复核 / reviewed 已复核 */
    private String reviewStatus;

    /** 复核人见 update_user */
    private LocalDateTime reviewedAt;

    /** 下架原因，选填，随下架通知发给作者 */
    private String hideReason;

    /** 只统计公开评论 */
    private Integer commentCount;

    @TableField(fill = FieldFill.INSERT)
    private Long createUser;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateUser;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
