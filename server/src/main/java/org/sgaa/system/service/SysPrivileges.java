package org.sgaa.system.service;

import java.util.Collection;
import java.util.List;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.system.mapper.SysAuthorityMapper;
import org.sgaa.system.security.AdminPrincipal;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * 防越权与防锁死的公共判断（docs/database.md“后台账号与权限”）：
 * <ul>
 *   <li>超级管理员只能由超级管理员授予、撤销、停用、重置密码；</li>
 *   <li>非超级管理员分配角色或编辑角色时，不能授出自己没有的权限（不能借此给别人或自己“升级”）；</li>
 *   <li>不能停用或撤销最后一名启用的超级管理员。</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class SysPrivileges {

    private final SysAuthorityMapper authorityMapper;

    public boolean isSuperAdmin(long userId) {
        return authorityMapper.countSuperAdminRole(userId) > 0;
    }

    public long enabledSuperAdmins() {
        return authorityMapper.countEnabledSuperAdmins();
    }

    /** 操作对象是超级管理员时，要求操作人也是超级管理员；否则以 message 拒绝。 */
    public void requireSuperAdminIfTargetIs(AdminPrincipal me, long targetUserId, String message) {
        if (isSuperAdmin(targetUserId) && !isSuperAdmin(me.id())) {
            throw new BizException(ErrorCode.FORBIDDEN, message);
        }
    }

    /** 授出的权限必须都是操作人自己拥有的；超级管理员不受限。 */
    public void requireCanGrant(AdminPrincipal me, Collection<String> permissionCodes) {
        if (!me.permissions().containsAll(permissionCodes) && !isSuperAdmin(me.id())) {
            throw new BizException(ErrorCode.FORBIDDEN, "不能授出自己没有的权限");
        }
    }

    public List<String> permissionCodesOfRole(long roleId) {
        return authorityMapper.selectPermissionCodesByRole(roleId);
    }
}
