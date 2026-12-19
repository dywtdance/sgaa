package org.sgaa.interaction.dto;

import java.time.LocalDateTime;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 文章评论（interaction.controller.ArticleCommentController）。评论是纯文本，前端按文本输出，不用 v-html。 */
public final class CommentDto {

    private CommentDto() {
    }

    /**
     * @param authorName      「昵称 · 2016 届」
     * @param authorAvatarUrl 作者头像地址；未设置时为 null
     * @param staff           作者是后台人员（以关联的会员账号发言），前台显示「管理员」标记（docs/database.md 4.5）
     * @param mine            是当前会员自己发的
     */
    public record Item(long id, String authorName, String authorAvatarUrl, boolean staff, boolean mine, String content,
            LocalDateTime createTime) {
    }

    /** 长度在服务层按字数（而不是 UTF-16 单元）再校验一次，这里只挡住异常大的请求。 */
    public record CreateRequest(@NotNull(message = "内容不能为空") @Size(max = 2000, message = "内容不能超过 500 字") String content) {
    }
}
