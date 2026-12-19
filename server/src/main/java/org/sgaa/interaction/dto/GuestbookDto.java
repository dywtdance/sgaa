package org.sgaa.interaction.dto;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 前台留言板（interaction.controller.GuestbookController）。正文与回复均为纯文本，前端按文本输出。 */
public final class GuestbookDto {

    private GuestbookDto() {
    }

    public record CategoryItem(long id, String name) {
    }

    /**
     * 公开主留言及附带的公开回复列表。
     *
     * @param authorName      「昵称 · 2016 届」
     * @param authorAvatarUrl 作者头像地址；未设置时为 null
     * @param staff           作者是后台人员（以关联的会员账号发言），前台显示「管理员」标记
     * @param mine            是当前会员自己发的
     * @param commentCount    公开回复总数
     * @param comments        公开回复列表（按发布时间正序）
     */
    public record PostItem(long id, Long categoryId, String categoryName, String authorName, String authorAvatarUrl,
            boolean staff, boolean mine, String content, int commentCount, List<CommentDto.Item> comments,
            LocalDateTime createTime) {
    }

    /** 长度在服务层按 Unicode 码点再校验一次（不超过 500 字），这里只挡住异常大的请求。 */
    public record CreatePostRequest(
            Long categoryId,
            @NotNull(message = "内容不能为空") @Size(max = 2000, message = "内容不能超过 500 字") String content) {
    }
}
