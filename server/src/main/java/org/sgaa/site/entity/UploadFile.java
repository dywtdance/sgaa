package org.sgaa.site.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/**
 * 上传文件登记（表 upload_file）。
 *
 * <p>由 V1__init_schema.sql 生成，字段与表一一对应；表结构变更时同步修改本类。
 * 用 @Getter/@Setter 而不是 @Data，避免 toString 输出密码哈希等字段（lombok.config）。
 */
@Getter
@Setter
@TableName("upload_file")
public class UploadFile {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** local 开发期本地 / cos 正式环境 */
    private String storageType;

    /** 存储路径，如 photos/2026/12/abc.jpg，不含域名；访问地址由后端按配置拼接 */
    private String path;

    /** 缩略图存储路径 */
    private String thumbPath;

    private String originalName;

    private String mimeType;

    private Long sizeBytes;

    private Integer width;

    private Integer height;

    /** article_cover / article_content / photo / event_cover / avatar / site */
    private String bizType;

    /** 会员上传（头像）时记录是谁；后台上传用 create_user */
    private Long memberId;

    @TableField(fill = FieldFill.INSERT)
    private Long createUser;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateUser;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
