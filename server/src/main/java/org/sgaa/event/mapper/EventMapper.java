package org.sgaa.event.mapper;

import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.sgaa.event.dto.EventDto;
import org.sgaa.event.entity.Event;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

/** 活动。由 SgaaApplication 上的 @MapperScan 注册。 */
public interface EventMapper extends BaseMapper<Event> {

    @Select("""
            <script>
            SELECT id,title,category_id,summary,location,start_time,end_time,reg_deadline,capacity,
                   registered_count,status,show_in_banner
            FROM event WHERE status IN ('published','closed')
            <choose>
              <when test="filter == 'past'">AND end_time &lt; #{now}</when>
              <when test="filter == 'open'">
                AND end_time >= #{now} AND status='published' AND reg_deadline >= #{now}
                AND (capacity=0 OR registered_count &lt; capacity)
              </when>
              <when test="filter == 'closed'">
                AND end_time >= #{now} AND (status='closed' OR reg_deadline &lt; #{now}
                    OR (capacity > 0 AND registered_count >= capacity))
              </when>
              <when test="filter == 'mine'">
                AND id IN (SELECT event_id FROM event_registration WHERE member_id=#{memberId} AND status='confirmed')
              </when>
            </choose>
            ORDER BY CASE WHEN end_time >= #{now} THEN start_time END IS NULL,
                     CASE WHEN end_time >= #{now} THEN start_time END, start_time DESC, id DESC
            </script>
            """)
    Page<Event> visiblePage(Page<Event> page, String filter, Long memberId, LocalDateTime now);

    @Update("""
            UPDATE event SET registered_count = registered_count + #{n}, update_user = NULL, update_time = #{now}
            WHERE id = #{id} AND status = 'published' AND end_time >= #{now} AND reg_deadline >= #{now}
              AND (capacity = 0 OR registered_count + #{n} <= capacity)
            """)
    int reserve(long id, int n, LocalDateTime now);

    @Update("""
            UPDATE event SET registered_count = registered_count - #{n}, update_user = NULL, update_time = #{now}
            WHERE id = #{id} AND status IN ('published','closed') AND end_time >= #{now}
              AND registered_count > 0 AND registered_count >= #{n}
            """)
    int release(long id, int n, LocalDateTime now);

    @Select("SELECT * FROM event WHERE id = #{id} FOR UPDATE")
    Event lock(long id);

    @Select("""
            SELECT a.id, a.title FROM event_article ea JOIN article a ON a.id=ea.article_id
            WHERE ea.event_id=#{id} AND a.status='published' ORDER BY ea.sort
            """)
    List<EventDto.Option> articles(long id);

    @Select("""
            SELECT p.id, p.title, f.path, f.thumb_path FROM event_photo ep JOIN photo p ON p.id=ep.photo_id
            JOIN upload_file f ON f.id=p.file_id
            WHERE ep.event_id=#{id} AND p.status='published' ORDER BY ep.sort
            """)
    List<EventDto.Photo> photos(long id);

    @Select("SELECT id,title FROM article WHERE status='published' AND title LIKE #{pattern} ORDER BY id DESC LIMIT 50")
    List<EventDto.Option> articleOptions(String pattern);

    @Select("SELECT id,title FROM photo WHERE status='published' AND title LIKE #{pattern} ORDER BY id DESC LIMIT 50")
    List<EventDto.Option> photoOptions(String pattern);
}
