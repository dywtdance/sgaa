package org.sgaa.system.service;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.sgaa.common.PageResult;
import org.sgaa.common.text.TextRules;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.system.dto.OperationLogDto;
import org.sgaa.system.entity.SysOperationLog;
import org.sgaa.system.entity.SysUser;
import org.sgaa.system.mapper.SysOperationLogMapper;
import org.sgaa.system.mapper.SysUserMapper;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

/**
 * 后台操作日志（表 sys_operation_log），在后台“操作日志”页查看。
 *
 * <p>记什么：登录、改密，以及会改变他人数据或权限的操作（审核、停用、重置密码、分配角色、导出名单等）。
 * detail 写“改了什么”，不写密码、令牌这类敏感值（AGENTS.md 第 6 节）。
 */
@Service
@RequiredArgsConstructor
public class OperationLogService {

    private final SysOperationLogMapper mapper;
    private final SysUserMapper userMapper;
    private final JsonMapper jsonMapper;

    /**
     * @param module     如 auth / member / role
     * @param action     如 login / approve / assign_role
     * @param targetType 操作对象的类型，如 member、sys_user；没有时为 null
     * @param targetId   操作对象 id；没有时为 null
     * @param detail     任意可序列化为 JSON 的对象（通常是 Map 或 record）；没有时为 null
     */
    public PageResult<OperationLogDto.Item> page(Long userId, String module, String action, LocalDate from, LocalDate to,
            long page, long size) {
        Page<SysOperationLog> result = mapper.selectPage(new Page<>(page, size), new LambdaQueryWrapper<SysOperationLog>()
                .eq(userId != null, SysOperationLog::getUserId, userId)
                .eq(!TextRules.isBlank(module), SysOperationLog::getModule, module)
                .eq(!TextRules.isBlank(action), SysOperationLog::getAction, action)
                .ge(from != null, SysOperationLog::getCreateTime, from == null ? null : from.atStartOfDay())
                .lt(to != null, SysOperationLog::getCreateTime, to == null ? null : to.plusDays(1).atStartOfDay())
                .orderByDesc(SysOperationLog::getId));
        List<Long> userIds = result.getRecords().stream().map(SysOperationLog::getUserId).distinct().toList();
        Map<Long, SysUser> users = new HashMap<>();
        if (!userIds.isEmpty()) {
            userMapper.selectByIds(userIds).forEach(u -> users.put(u.getId(), u));
        }
        return PageResult.of(result, l -> {
            SysUser u = users.get(l.getUserId());
            return new OperationLogDto.Item(l.getId(), l.getUserId(), u == null ? null : u.getUsername(),
                    u == null ? null : u.getRealName(), l.getModule(), l.getAction(), l.getTargetType(), l.getTargetId(),
                    l.getDetail(), l.getIp(), l.getCreateTime());
        });
    }

    public void record(long userId, String module, String action, String targetType, Long targetId, Object detail,
            ClientInfo client) {
        SysOperationLog log = new SysOperationLog();
        log.setUserId(userId);
        log.setModule(module);
        log.setAction(action);
        log.setTargetType(targetType);
        log.setTargetId(targetId);
        log.setDetail(detail == null ? null : jsonMapper.writeValueAsString(detail));
        log.setIp(client.ip());
        log.setUserAgent(client.userAgent());
        mapper.insert(log);
    }
}
