package org.sgaa.moderation.mapper;

import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import lombok.Getter;
import lombok.Setter;

/**
 * 后台留言与评论治理的跨表合并查询（guestbook_post + comment），同时兼容 MySQL 8 与测试用 H2 MySQL 模式。
 */
public interface ModerationQueryMapper {

    String UNION_SQL = """
            SELECT 'guestbook_post' AS itemType,
                   id,
                   'guestbook_post' AS source,
                   NULL AS targetId,
                   category_id AS categoryId,
                   member_id AS memberId,
                   content,
                   status,
                   review_status AS reviewStatus,
                   reviewed_at AS reviewedAt,
                   hide_reason AS hideReason,
                   update_user AS updateUser,
                   create_time AS createTime
            FROM guestbook_post
            UNION ALL
            SELECT 'comment' AS itemType,
                   id,
                   CASE WHEN target_type = 'article' THEN 'article_comment' ELSE 'guestbook_comment' END AS source,
                   target_id AS targetId,
                   NULL AS categoryId,
                   member_id AS memberId,
                   content,
                   status,
                   review_status AS reviewStatus,
                   reviewed_at AS reviewedAt,
                   hide_reason AS hideReason,
                   update_user AS updateUser,
                   create_time AS createTime
            FROM comment
            """;

    @Select("""
            <script>
            SELECT COUNT(*) FROM (
            """ + UNION_SQL + """
            ) t
            <where>
              <if test="source != null and source != ''"> AND t.source = #{source} </if>
              <if test="status != null and status != ''"> AND t.status = #{status} </if>
              <if test="reviewStatus != null and reviewStatus != ''"> AND t.reviewStatus = #{reviewStatus} </if>
              <if test="keywordPattern != null and keywordPattern != ''">
                AND t.content LIKE CONCAT('%', #{keywordPattern}, '%') ESCAPE '!'
              </if>
            </where>
            </script>
            """)
    long countItems(@Param("source") String source, @Param("status") String status,
            @Param("reviewStatus") String reviewStatus, @Param("keywordPattern") String keywordPattern);

    @Select("""
            <script>
            SELECT t.* FROM (
            """ + UNION_SQL + """
            ) t
            <where>
              <if test="source != null and source != ''"> AND t.source = #{source} </if>
              <if test="status != null and status != ''"> AND t.status = #{status} </if>
              <if test="reviewStatus != null and reviewStatus != ''"> AND t.reviewStatus = #{reviewStatus} </if>
              <if test="keywordPattern != null and keywordPattern != ''">
                AND t.content LIKE CONCAT('%', #{keywordPattern}, '%') ESCAPE '!'
              </if>
            </where>
            ORDER BY t.createTime DESC, t.itemType ASC, t.id DESC
            LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<Row> selectItems(@Param("source") String source, @Param("status") String status,
            @Param("reviewStatus") String reviewStatus, @Param("keywordPattern") String keywordPattern,
            @Param("size") long size, @Param("offset") long offset);

    @Select("""
            SELECT (SELECT COUNT(*) FROM guestbook_post WHERE review_status = 'pending')
                 + (SELECT COUNT(*) FROM comment WHERE review_status = 'pending')
            """)
    long countPending();

    @Getter
    @Setter
    class Row {
        private String itemType;
        private Long id;
        private String source;
        private Long targetId;
        private Long categoryId;
        private Long memberId;
        private String content;
        private String status;
        private String reviewStatus;
        private LocalDateTime reviewedAt;
        private String hideReason;
        private Long updateUser;
        private LocalDateTime createTime;
    }
}
