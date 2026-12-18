package org.sgaa.member.mapper;

import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import lombok.Getter;
import lombok.Setter;

/**
 * 个人中心跨表查询（我的报名、我的收藏、我的留言与评论），同时兼容 MySQL 8 与测试用 H2 MySQL 模式。
 * 所有查询均按 {@code member_id = #{memberId}} 严格隔离，仅返回当前会员本人数据。
 */
public interface MemberCenterQueryMapper {

    @Select("""
            SELECT COUNT(*)
            FROM event_registration r
            JOIN event e ON e.id = r.event_id
            WHERE r.member_id = #{memberId}
              AND r.status = 'confirmed'
              AND e.status IN ('published', 'closed')
            """)
    long countMyRegistrations(@Param("memberId") long memberId);

    @Select("""
            SELECT r.id AS registrationId,
                   r.event_id AS eventId,
                   e.title AS eventTitle,
                   e.category_id AS categoryId,
                   e.location AS location,
                   e.start_time AS startTime,
                   e.end_time AS endTime,
                   e.reg_deadline AS regDeadline,
                   e.capacity AS capacity,
                   e.registered_count AS registeredCount,
                   e.status AS eventStatus,
                   r.attendees AS attendees,
                   r.checked_in AS checkedIn,
                   r.create_time AS registeredAt
            FROM event_registration r
            JOIN event e ON e.id = r.event_id
            WHERE r.member_id = #{memberId}
              AND r.status = 'confirmed'
              AND e.status IN ('published', 'closed')
            ORDER BY r.create_time DESC, r.id DESC
            LIMIT #{size} OFFSET #{offset}
            """)
    List<RegistrationRow> selectMyRegistrations(@Param("memberId") long memberId,
            @Param("size") long size, @Param("offset") long offset);

    @Select("""
            SELECT COUNT(*)
            FROM article_favorite af
            JOIN article a ON a.id = af.article_id
            WHERE af.member_id = #{memberId}
              AND a.status = 'published'
            """)
    long countMyFavorites(@Param("memberId") long memberId);

    @Select("""
            SELECT af.article_id
            FROM article_favorite af
            JOIN article a ON a.id = af.article_id
            WHERE af.member_id = #{memberId}
              AND a.status = 'published'
            ORDER BY af.create_time DESC, a.id DESC
            LIMIT #{size} OFFSET #{offset}
            """)
    List<Long> selectMyFavoriteArticleIds(@Param("memberId") long memberId,
            @Param("size") long size, @Param("offset") long offset);

    @Select("""
            SELECT (SELECT COUNT(*) FROM guestbook_post WHERE member_id = #{memberId})
                 + (SELECT COUNT(*) FROM comment WHERE member_id = #{memberId})
            """)
    long countMyContents(@Param("memberId") long memberId);

    @Select("""
            SELECT t.* FROM (
                SELECT 'guestbook_post' AS kind,
                       id,
                       NULL AS targetId,
                       category_id AS categoryId,
                       content,
                       status,
                       hide_reason AS hideReason,
                       create_time AS createTime
                FROM guestbook_post
                WHERE member_id = #{memberId}
                UNION ALL
                SELECT CASE WHEN target_type = 'article' THEN 'article_comment' ELSE 'guestbook_comment' END AS kind,
                       id,
                       target_id AS targetId,
                       NULL AS categoryId,
                       content,
                       status,
                       hide_reason AS hideReason,
                       create_time AS createTime
                FROM comment
                WHERE member_id = #{memberId}
            ) t
            ORDER BY t.createTime DESC, t.kind ASC, t.id DESC
            LIMIT #{size} OFFSET #{offset}
            """)
    List<ContentRow> selectMyContents(@Param("memberId") long memberId,
            @Param("size") long size, @Param("offset") long offset);

    @Getter
    @Setter
    class RegistrationRow {
        private Long registrationId;
        private Long eventId;
        private String eventTitle;
        private Long categoryId;
        private String location;
        private LocalDateTime startTime;
        private LocalDateTime endTime;
        private LocalDateTime regDeadline;
        private Integer capacity;
        private Integer registeredCount;
        private String eventStatus;
        private Integer attendees;
        private Boolean checkedIn;
        private LocalDateTime registeredAt;
    }

    @Getter
    @Setter
    class ContentRow {
        private String kind;
        private Long id;
        private Long targetId;
        private Long categoryId;
        private String content;
        private String status;
        private String hideReason;
        private LocalDateTime createTime;
    }
}
