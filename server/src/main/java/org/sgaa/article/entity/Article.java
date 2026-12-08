package org.sgaa.article.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/**
 * 文章（表 article）。
 *
 * <p>由 V1__init_schema.sql 生成，字段与表一一对应；表结构变更时同步修改本类。
 * 用 @Getter/@Setter 而不是 @Data，避免 toString 输出密码哈希等字段（lombok.config）。
 */
@Getter
@Setter
@TableName("article")
public class Article {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** rich 站内富文本 / wechat 公众号文章链接 */
    private String type;

    private String title;

    private String summary;

    private Long categoryId;

    /** upload_file.id */
    private Long coverFileId;

    /** 前台显示的作者，可编辑（如「秘书处」）；发布账号见 create_user */
    private String authorName;

    /** 仅 wechat 类型，必须以 https://mp.weixin.qq.com/ 开头 */
    private String wechatUrl;

    /** 仅 rich 类型；保存前白名单清洗，图片地址存为 sgaa-file:<路径> */
    private String contentHtml;

    /** 阅读时长（分钟），保存时按字数估算 */
    private Integer readMinutes;

    private Boolean pinned;

    /** published / unpublished */
    private String status;

    /** 首次发布时间，上一篇 / 下一篇按它排序；为空表示从未发布 */
    private LocalDateTime publishedAt;

    private Integer viewCount;

    private Integer likeCount;

    private Integer favoriteCount;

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
