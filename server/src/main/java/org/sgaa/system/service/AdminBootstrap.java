package org.sgaa.system.service;

import org.sgaa.auth.rule.CredentialRules;
import org.sgaa.system.entity.SysRole;
import org.sgaa.system.entity.SysUser;
import org.sgaa.system.entity.SysUserRole;
import org.sgaa.system.mapper.SysRoleMapper;
import org.sgaa.system.mapper.SysUserMapper;
import org.sgaa.system.mapper.SysUserRoleMapper;
import org.sgaa.system.rule.SysConstants;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 启动时创建首个超级管理员（docs/database.md 第 5 节）。迁移脚本不预置任何后台账号，仓库里不出现密码或哈希。
 *
 * <ul>
 *   <li>sys_user 为空且配置了 {@code SGAA_INIT_ADMIN_USERNAME}、{@code SGAA_INIT_ADMIN_PASSWORD}：创建账号，
 *       授予内置角色 super_admin，并要求首次登录修改密码；</li>
 *   <li>sys_user 为空但没配置：只告警，其他功能照常启动；</li>
 *   <li>已有后台账号：什么也不做。环境变量可以删掉了。</li>
 * </ul>
 * 配置的登录名或密码不符合规则时启动失败，提示原因（不打印密码）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminBootstrap implements ApplicationRunner {

    private final InitAdminProperties properties;
    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        long existing = userMapper.selectCount(null);
        if (existing > 0) {
            if (properties.configured()) {
                log.info("已有后台账号，忽略 SGAA_INIT_ADMIN_USERNAME / SGAA_INIT_ADMIN_PASSWORD，可从环境变量中删除");
            }
            return;
        }
        if (!properties.configured()) {
            log.warn("还没有任何后台账号。设置环境变量 SGAA_INIT_ADMIN_USERNAME 和 SGAA_INIT_ADMIN_PASSWORD 后重启，即可创建首个超级管理员");
            return;
        }
        String username = properties.username().trim();
        String usernameError = CredentialRules.checkUsername(username);
        if (usernameError != null) {
            throw new IllegalStateException("SGAA_INIT_ADMIN_USERNAME 不符合要求：" + usernameError);
        }
        String passwordError = CredentialRules.checkPassword(properties.password(), username);
        if (passwordError != null) {
            throw new IllegalStateException("SGAA_INIT_ADMIN_PASSWORD 不符合要求：" + passwordError);
        }
        SysRole superAdmin = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getCode, SysConstants.ROLE_SUPER_ADMIN));
        if (superAdmin == null) {
            throw new IllegalStateException("缺少内置角色 super_admin，请检查 V2__seed_base_data.sql 是否已执行");
        }

        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(properties.password()));
        user.setRealName("超级管理员");
        user.setStatus(SysConstants.STATUS_ENABLED);
        user.setMustChangePassword(true);
        userMapper.insert(user);

        SysUserRole link = new SysUserRole();
        link.setUserId(user.getId());
        link.setRoleId(superAdmin.getId());
        userRoleMapper.insert(link);

        log.info("已创建首个超级管理员 username={} id={}，首次登录须修改密码；之后可从环境变量中删除 SGAA_INIT_ADMIN_PASSWORD",
                username, user.getId());
    }
}
