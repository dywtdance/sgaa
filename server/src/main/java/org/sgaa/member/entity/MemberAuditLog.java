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
 * 会员审核与状态变更记录（表 member_audit_log）。
 *
 * <p>由 V1__init_schema.sql 生成，字段与表一一对应；表结构变更时同步修改本类。
 * 用 @Getter/@Setter 而不是 @Data，避免 toString 输出密码哈希等字段（lombok.config）。
 */
@Getter
@Setter
@TableName("member_audit_log")
public class MemberAuditLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long memberId;

    /** submit / resubmit / approve / reject / disable / restore / reset_password / rebind_wechat */
    private String action;

    private String fromStatus;

    private String toStatus;

    /** 驳回、停用等原因 */
    private String reason;

    /** 提交时的申请内容快照，重新提交后仍可查看上一版 */
    private String snapshot;

    /** 后台操作人；会员自己提交时为空 */
    @TableField(fill = FieldFill.INSERT)
    private Long createUser;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
