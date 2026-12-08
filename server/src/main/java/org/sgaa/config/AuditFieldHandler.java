package org.sgaa.config;

import java.time.Clock;
import java.time.LocalDateTime;

import org.apache.ibatis.reflection.MetaObject;
import org.sgaa.common.context.OperatorContext;
import org.springframework.stereotype.Component;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;

/**
 * 公共字段自动填充（docs/database.md 第 1 节）：create_user、create_time、update_user、update_time。
 *
 * <ul>
 *   <li>只对实体上标了 {@code @TableField(fill = ...)} 的字段生效，实体由 V1 脚本生成时已标好。</li>
 *   <li>新增时：业务代码没赋值才填。</li>
 *   <li>更新时：总是覆盖 update_time、update_user。因为先查后改的实体带着旧的 update_time，
 *       如果不覆盖，MySQL 的 ON UPDATE CURRENT_TIMESTAMP 也不会生效。</li>
 *   <li>只有传实体的更新才会触发填充；用 UpdateWrapper 且实体为 null 的更新，需要自己 set update_time。</li>
 * </ul>
 */
@Component
public class AuditFieldHandler implements MetaObjectHandler {

    private static final String CREATE_USER = "createUser";
    private static final String CREATE_TIME = "createTime";
    private static final String UPDATE_USER = "updateUser";
    private static final String UPDATE_TIME = "updateTime";

    private final Clock clock;

    public AuditFieldHandler() {
        this(Clock.systemDefaultZone());
    }

    AuditFieldHandler(Clock clock) {
        this.clock = clock;
    }

    @Override
    public void insertFill(MetaObject metaObject) {
        LocalDateTime now = LocalDateTime.now(clock);
        Long operator = OperatorContext.adminUserId();
        strictInsertFill(metaObject, CREATE_TIME, () -> now, LocalDateTime.class);
        strictInsertFill(metaObject, UPDATE_TIME, () -> now, LocalDateTime.class);
        strictInsertFill(metaObject, CREATE_USER, () -> operator, Long.class);
        strictInsertFill(metaObject, UPDATE_USER, () -> operator, Long.class);
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        if (metaObject.hasSetter(UPDATE_TIME)) {
            setFieldValByName(UPDATE_TIME, LocalDateTime.now(clock), metaObject);
        }
        if (metaObject.hasSetter(UPDATE_USER)) {
            setFieldValByName(UPDATE_USER, OperatorContext.adminUserId(), metaObject);
        }
    }
}
