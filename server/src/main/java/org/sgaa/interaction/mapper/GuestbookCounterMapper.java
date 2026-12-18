package org.sgaa.interaction.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 留言板主留言的回复计数列维护（docs/database.md 第 1 节“计数”）。
 *
 * <p>写 {@code update_time = update_time}，避免新增或下架回复改动主留言本身的更新时间。
 * 单独成接口，不放进自动生成的 Mapper。
 */
public interface GuestbookCounterMapper {

    @Update("""
            UPDATE guestbook_post SET comment_count = comment_count + #{delta}, update_time = update_time
            WHERE id = #{id} AND comment_count + #{delta} >= 0
            """)
    int addComments(@Param("id") long id, @Param("delta") int delta);
}
