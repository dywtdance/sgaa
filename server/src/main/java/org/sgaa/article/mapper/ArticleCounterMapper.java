package org.sgaa.article.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 文章的计数列与点赞、收藏关联表（docs/database.md 第 1 节“计数”：计数列与关联表在同一事务更新）。
 *
 * <ul>
 *   <li>点赞、收藏用 INSERT IGNORE：重复点、两个标签页同时点都只插入一行，只有真正插入时才给计数加一。</li>
 *   <li>计数加减用一条 UPDATE 完成，不先读后写，并发时不会丢失；减一时不低于 0。</li>
 *   <li>每条 UPDATE 都写 {@code update_time = update_time}：MySQL 的 ON UPDATE CURRENT_TIMESTAMP 在显式赋原值时不触发，
 *       阅读、点赞不会改动后台看到的“更新时间”。</li>
 * </ul>
 * 单独成一个接口，不放进由 tools/gen_entities.py 生成的 Mapper，重新生成实体时不会被覆盖。
 */
public interface ArticleCounterMapper {

    @Update("""
            UPDATE article SET view_count = view_count + 1, update_time = update_time
            WHERE id = #{id} AND status = 'published'
            """)
    int incrementViews(@Param("id") long id);

    @Insert("INSERT IGNORE INTO article_like (article_id, member_id) VALUES (#{articleId}, #{memberId})")
    int insertLike(@Param("articleId") long articleId, @Param("memberId") long memberId);

    @Delete("DELETE FROM article_like WHERE article_id = #{articleId} AND member_id = #{memberId}")
    int deleteLike(@Param("articleId") long articleId, @Param("memberId") long memberId);

    @Insert("INSERT IGNORE INTO article_favorite (article_id, member_id) VALUES (#{articleId}, #{memberId})")
    int insertFavorite(@Param("articleId") long articleId, @Param("memberId") long memberId);

    @Delete("DELETE FROM article_favorite WHERE article_id = #{articleId} AND member_id = #{memberId}")
    int deleteFavorite(@Param("articleId") long articleId, @Param("memberId") long memberId);

    @Update("UPDATE article SET like_count = like_count + #{delta}, update_time = update_time WHERE id = #{id} AND like_count + #{delta} >= 0")
    int addLikes(@Param("id") long id, @Param("delta") int delta);

    @Update("UPDATE article SET favorite_count = favorite_count + #{delta}, update_time = update_time WHERE id = #{id} AND favorite_count + #{delta} >= 0")
    int addFavorites(@Param("id") long id, @Param("delta") int delta);

    @Update("UPDATE article SET comment_count = comment_count + #{delta}, update_time = update_time WHERE id = #{id} AND comment_count + #{delta} >= 0")
    int addComments(@Param("id") long id, @Param("delta") int delta);
}
