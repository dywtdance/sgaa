package org.sgaa.notify.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/**
 * 通知已读记录（表 notification_read）。
 *
 * <p>由 V1__init_schema.sql 生成，字段与表一一对应；表结构变更时同步修改本类。
 * 本表为联合主键，MyBatis-Plus 的 xxxById 方法不可用，按条件构造器增删查。
 * 用 @Getter/@Setter 而不是 @Data，避免 toString 输出密码哈希等字段（lombok.config）。
 */
@Getter
@Setter
@TableName("notification_read")
public class NotificationRead {

    /** member / admin；游客已读状态存在浏览器本地 */
    private String readerType;

    private Long readerId;

    private Long notificationId;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
