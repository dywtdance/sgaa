package org.sgaa.member.service;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.file.FileStorage;
import org.sgaa.common.file.ImageUploadService;
import org.sgaa.common.redis.RedisCounter;
import org.sgaa.common.text.TextRules;
import org.sgaa.member.dto.MemberAvatarDto;
import org.sgaa.member.entity.Member;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.rule.MemberStatusRules;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.site.entity.UploadFile;
import org.sgaa.site.mapper.UploadFileMapper;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 会员头像上传与重置服务：复用 {@link ImageUploadService}（bizType = avatar，JPEG/PNG/WebP，<= 5MB），
 * 仅允许已登录且未被停用的会员更新自己的 {@code member.avatar_file_id}；
 * 含单人上传频控（每分钟最多 5 次）以及替换/恢复默认后的旧头像 best-effort 清理。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberAvatarService {

    static final Duration UPLOAD_RATE_WINDOW = Duration.ofMinutes(1);
    static final int MAX_UPLOADS_PER_MINUTE = 5;
    private static final String UPLOAD_RATE_PREFIX = "sgaa:rate:avatar:member:";

    private final MemberMapper members;
    private final UploadFileMapper uploadFiles;
    private final FileStorage storage;
    private final ImageUploadService imageUploadService;
    private final RedisCounter counter;
    private final Clock clock;

    public MemberAvatarDto.Avatar upload(MemberPrincipal principal, MultipartFile file) {
        Member member = requireActiveMember(principal);
        if (counter.increment(UPLOAD_RATE_PREFIX + member.getId(), UPLOAD_RATE_WINDOW) > MAX_UPLOADS_PER_MINUTE) {
            log.info("会员上传头像过于频繁 memberId={}", member.getId());
            throw new BizException(ErrorCode.TOO_MANY_REQUESTS, "更换头像过于频繁，请稍后再试");
        }
        Long previousFileId = member.getAvatarFileId();
        ImageUploadService.Result uploaded = imageUploadService.uploadMemberAvatar(member.getId(), file);
        members.update(null, new LambdaUpdateWrapper<Member>()
                .set(Member::getAvatarFileId, uploaded.id())
                .set(Member::getUpdateUser, null)
                .set(Member::getUpdateTime, LocalDateTime.now(clock))
                .eq(Member::getId, member.getId()));
        cleanupOldAvatar(member.getId(), previousFileId, uploaded.id());
        log.info("会员已更新头像 memberId={} fileId={}", member.getId(), uploaded.id());
        String avatarUrl = TextRules.isBlank(uploaded.thumbUrl()) ? uploaded.url() : uploaded.thumbUrl();
        return new MemberAvatarDto.Avatar(uploaded.id(), avatarUrl);
    }

    public MemberAvatarDto.Avatar remove(MemberPrincipal principal) {
        Member member = requireActiveMember(principal);
        Long previousFileId = member.getAvatarFileId();
        members.update(null, new LambdaUpdateWrapper<Member>()
                .set(Member::getAvatarFileId, null)
                .set(Member::getUpdateUser, null)
                .set(Member::getUpdateTime, LocalDateTime.now(clock))
                .eq(Member::getId, member.getId()));
        cleanupOldAvatar(member.getId(), previousFileId, null);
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

    private void cleanupOldAvatar(long memberId, Long oldFileId, Long currentFileId) {
        if (oldFileId == null || Objects.equals(oldFileId, currentFileId)) {
            return;
        }
        try {
            UploadFile old = uploadFiles.selectById(oldFileId);
            if (old == null
                    || !ImageUploadService.BIZ_TYPE_AVATAR.equals(old.getBizType())
                    || !Objects.equals(old.getMemberId(), memberId)) {
                return;
            }
            deleteStorageObject(memberId, oldFileId, old.getThumbPath());
            if (!Objects.equals(old.getPath(), old.getThumbPath())) {
                deleteStorageObject(memberId, oldFileId, old.getPath());
            }
            uploadFiles.deleteById(oldFileId);
        } catch (RuntimeException e) {
            log.warn("旧头像记录清理失败 memberId={} fileId={}", memberId, oldFileId, e);
        }
    }

    private void deleteStorageObject(long memberId, long fileId, String path) {
        if (TextRules.isBlank(path)) {
            return;
        }
        try {
            storage.delete(path);
        } catch (IOException | RuntimeException e) {
            log.warn("旧头像文件清理失败 memberId={} fileId={} path={}", memberId, fileId, path, e);
        }
    }
}
