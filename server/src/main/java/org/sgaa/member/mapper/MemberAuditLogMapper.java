package org.sgaa.member.mapper;

import org.sgaa.member.entity.MemberAuditLog;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;

/** 会员审核与状态变更记录。由 SgaaApplication 上的 @MapperScan 注册。 */
public interface MemberAuditLogMapper extends BaseMapper<MemberAuditLog> {
}
