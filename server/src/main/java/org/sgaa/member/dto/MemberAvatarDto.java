package org.sgaa.member.dto;

/** 会员头像上传与重置返回体（member.controller.MemberAvatarController）。 */
public final class MemberAvatarDto {

    private MemberAvatarDto() {
    }

    /**
     * @param avatarFileId 当前头像对应的 upload_file.id；恢复默认头像时为 null
     * @param avatarUrl    当前头像的可访问地址；恢复默认头像时为 null
     */
    public record Avatar(Long avatarFileId, String avatarUrl) {
    }
}
