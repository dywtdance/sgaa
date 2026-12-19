package org.sgaa.member.service;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.sgaa.common.file.FileStorage;
import org.sgaa.common.file.ImageUploadService;
import org.sgaa.common.text.TextRules;
import org.sgaa.site.entity.UploadFile;
import org.sgaa.site.mapper.UploadFileMapper;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

/**
 * 统一解析会员头像地址（member.avatar_file_id -> FileStorage#publicUrl）。
 * 列表场景使用 {@link #resolveByFileIds} 经 {@code selectByIds} 批量查询，避免 N+1。
 */
@Service
@RequiredArgsConstructor
public class MemberAvatarResolver {

    private final UploadFileMapper files;
    private final FileStorage storage;

    /** 解析单个头像文件 ID，未设置或记录缺失时返回 null。 */
    public String resolve(Long avatarFileId) {
        if (avatarFileId == null) {
            return null;
        }
        UploadFile file = files.selectById(avatarFileId);
        return toPublicUrl(file);
    }

    /** 批量解析头像文件 ID 集合，返回 fileId -> publicUrl 映射；未找到的键不包含在内。 */
    public Map<Long, String> resolveByFileIds(Collection<Long> avatarFileIds) {
        if (avatarFileIds == null || avatarFileIds.isEmpty()) {
            return Map.of();
        }
        Set<Long> wanted = new HashSet<>();
        for (Long id : avatarFileIds) {
            if (id != null) {
                wanted.add(id);
            }
        }
        if (wanted.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> map = new HashMap<>();
        for (UploadFile file : files.selectByIds(wanted)) {
            String url = toPublicUrl(file);
            if (url != null) {
                map.put(file.getId(), url);
            }
        }
        return map;
    }

    private String toPublicUrl(UploadFile file) {
        if (file == null || !ImageUploadService.BIZ_TYPE_AVATAR.equals(file.getBizType())) {
            return null;
        }
        String chosen = TextRules.isBlank(file.getThumbPath()) ? file.getPath() : file.getThumbPath();
        if (TextRules.isBlank(chosen)) {
            return null;
        }
        return storage.publicUrl(chosen);
    }
}
