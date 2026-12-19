package org.sgaa.member.service;

import java.time.Clock;
import java.time.LocalDateTime;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.file.ImageUploadService;
import org.sgaa.member.dto.MemberAvatarDto;
import org.sgaa.member.entity.Member;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.rule.MemberStatusRules;
import org.sgaa.member.security.MemberPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 会员头像上传与重置服务：复用 {@link ImageUploadService}（bizType = avatar，JPEG/PNG/WebP，<= 5MB），
 * 仅允许已登录且未被停用的会员更新自己的 {@code member.avatar_file_id}。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberAvatarService {

    private final MemberMapper members;
    private final ImageUploadService imageUploadService;
    private final Clock clock;

    public MemberAvatarDto.Avatar upload(MemberPrincipal principal, MultipartFile file) {
        Member member = requireActiveMember(principal);
        ImageUploadService.Result uploaded = imageUploadService.uploadMemberAvatar(member.getId(), file);
        members.update(null, new LambdaUpdateWrapper<Member>()
                .set(Member::getAvatarFileId, uploaded.id())
                .set(Member::getUpdateUser, null)
                .set(Member::getUpdateTime, LocalDateTime.now(clock))
                .eq(Member::getId, member.getId()));
        log.info("会员已更新头像 memberId={} fileId={}", member.getId(), uploaded.id());
        return new MemberAvatarDto.Avatar(uploaded.id(), uploaded.url());
    }

    public MemberAvatarDto.Avatar remove(MemberPrincipal principal) {
        Member member = requireActiveMember(principal);
        members.update(null, new LambdaUpdateWrapper<Member>()
                .set(Member::getAvatarFileId, null)
                .set(Member::getUpdateUser, null)
                .set(Member::getUpdateTime, LocalDateTime.now(clock))
                .eq(Member::getId, member.getId()));
        log.info("会员已恢复默认头像 memberId={}", member.getId());
        return new MemberAvatarDto.Avatar(null, null);
    }

    private Member requireActiveMember(MemberPrincipal principal) {
        if (principal == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (MemberPrincipal.STATUS_DISABLED.equals(principal.status())) {
            throw new BizException(ErrorCode.ACCOUNT_DISABLED);
        }
        Member member = members.selectById(principal.id());
        if (member == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (MemberStatusRules.DISABLED.equals(member.getStatus())) {
            throw new BizException(ErrorCode.ACCOUNT_DISABLED);
        }
        return member;
    }
}
