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
 * 评论（表 comment）。
 *
 * <p>由 V1__init_schema.sql 生成，字段与表一一对应；表结构变更时同步修改本类。
 * 用 @Getter/@Setter 而不是 @Data，避免 toString 输出密码哈希等字段（lombok.config）。
 */
@Getter
@Setter
@TableName("comment")
public class Comment {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** article / guestbook_post */
    private String targetType;

    /** article.id 或 guestbook_post.id */
    private Long targetId;

    private Long memberId;

    /** 纯文本，单层评论 */
    private String content;

    /** approved / hidden */
    private String status;

    /** pending / reviewed */
    private String reviewStatus;

    private LocalDateTime reviewedAt;

    private String hideReason;

    @TableField(fill = FieldFill.INSERT)
    private Long createUser;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateUser;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
