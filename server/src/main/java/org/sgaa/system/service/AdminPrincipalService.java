package org.sgaa.system.service;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;

import org.sgaa.auth.security.PrincipalLoader;
import org.sgaa.system.entity.SysMenu;
import org.sgaa.system.entity.SysUser;
import org.sgaa.system.mapper.SysAuthorityMapper;
import org.sgaa.system.mapper.SysMenuMapper;
import org.sgaa.system.mapper.SysUserMapper;
import org.sgaa.system.rule.MenuTree;
import org.sgaa.system.rule.SysConstants;
import org.sgaa.system.security.AdminPrincipal;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import lombok.RequiredArgsConstructor;

/**
 * 加载后台账号的身份、权限与菜单。每个带后台令牌的请求调用一次 {@link #load(long)}（两次简单查询），
 * 后台访问量很小，不做缓存：改角色、停用账号立即生效。
 */
@Service
@RequiredArgsConstructor
public class AdminPrincipalService implements PrincipalLoader {

    private final SysUserMapper userMapper;
    private final SysMenuMapper menuMapper;
    private final SysAuthorityMapper authorityMapper;

    /** 账号不存在或已停用时返回空。 */
    @Override
    public Optional<AdminPrincipal> load(long id) {
        SysUser user = userMapper.selectById(id);
        if (user == null || !SysConstants.STATUS_ENABLED.equals(user.getStatus())) {
            return Optional.empty();
        }
        return Optional.of(new AdminPrincipal(user.getId(), user.getUsername(), user.getRealName(),
                Boolean.TRUE.equals(user.getMustChangePassword()),
                new HashSet<>(authorityMapper.selectPermissionCodes(id))));
    }

    public MenuTree.Result menus(long userId) {
        List<SysMenu> enabled = menuMapper.selectList(new LambdaQueryWrapper<SysMenu>()
                .eq(SysMenu::getStatus, SysConstants.STATUS_ENABLED));
        return MenuTree.build(enabled, new HashSet<>(authorityMapper.selectMenuIds(userId)));
    }
}
