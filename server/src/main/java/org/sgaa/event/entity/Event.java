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
 * 活动（表 event）。
 *
 * <p>由 V1__init_schema.sql 生成，字段与表一一对应；表结构变更时同步修改本类。
 * 用 @Getter/@Setter 而不是 @Data，避免 toString 输出密码哈希等字段（lombok.config）。
 */
@Getter
@Setter
@TableName("event")
public class Event {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String title;

    private Long categoryId;

    private Long coverFileId;

    private String summary;

    private String contentHtml;

    private String location;

    private LocalDateTime startTime;

    private LocalDateTime endTime;

    /** 报名截止时间 */
    private LocalDateTime regDeadline;

    /** 名额，0 表示不限 */
    private Integer capacity;

    /** 有效报名人数之和（按 attendees 累加），用条件更新扣减防超员 */
    private Integer registeredCount;

    /** published / closed 管理员手动截止报名 / unpublished */
    private String status;

    /** 是否上首页轮播（仅「报名中」时展示） */
    private Boolean showInBanner;

    /** 轮播文案 */
    private String bannerNotice;

    private LocalDateTime publishedAt;

    @TableField(fill = FieldFill.INSERT)
    private Long createUser;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateUser;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
