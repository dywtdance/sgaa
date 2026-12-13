package org.sgaa.member.service;

import java.util.Optional;

import org.sgaa.auth.security.PrincipalLoader;
import org.sgaa.member.entity.Member;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.security.MemberPrincipal;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import lombok.RequiredArgsConstructor;

/**
 * 加载当前会员身份。每个带前台令牌的请求调用一次，只查认证需要的几列。
 * 已停用的会员也返回身份（能看到“已停用”状态卡片），互动权限由 {@link MemberPrincipal#authorities()} 控制。
 */
@Service
@RequiredArgsConstructor
public class MemberPrincipalService implements PrincipalLoader {

    private final MemberMapper memberMapper;

    @Override
    public Optional<MemberPrincipal> load(long id) {
        Member member = memberMapper.selectOne(new LambdaQueryWrapper<Member>()
                .select(Member::getId, Member::getStatus, Member::getMustChangePassword)
                .eq(Member::getId, id));
        if (member == null) {
            return Optional.empty();
        }
        return Optional.of(new MemberPrincipal(member.getId(), member.getStatus(),
                Boolean.TRUE.equals(member.getMustChangePassword())));
    }
}
