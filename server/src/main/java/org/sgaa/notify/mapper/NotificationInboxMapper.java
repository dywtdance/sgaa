package org.sgaa.notify.mapper;

import java.util.Collection;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

/**
 * 收件箱的写入：批量标记已读。已经读过的跳过（notification_read 主键冲突时 INSERT IGNORE 不报错），
 * 两个标签页同时点“全部已读”也不会出错。
 *
 * <p>单独成一个接口，不放进由 tools/gen_entities.py 生成的 Mapper，重新生成实体时不会被覆盖。
 */
public interface NotificationInboxMapper {

    @Insert("""
            <script>
            INSERT IGNORE INTO notification_read (reader_type, reader_id, notification_id) VALUES
            <foreach collection="ids" item="id" separator=",">(#{readerType}, #{readerId}, #{id})</foreach>
            </script>
            """)
    int insertRead(@Param("readerType") String readerType, @Param("readerId") long readerId,
            @Param("ids") Collection<Long> ids);
}
