package org.sgaa.common;

import java.util.List;
import java.util.function.Function;

import com.baomidou.mybatisplus.core.metadata.IPage;

/**
 * 分页返回体。page 从 1 开始。
 */
public record PageResult<T>(List<T> records, long total, long page, long size) {

    /** 每页条数上限，与 MyBatis-Plus 分页插件的 maxLimit 一致。 */
    public static final long MAX_SIZE = 100;

    public static <T> PageResult<T> of(IPage<T> page) {
        return new PageResult<>(page.getRecords(), page.getTotal(), page.getCurrent(), page.getSize());
    }

    /** 实体分页转成返回给前端的视图对象。 */
    public static <E, T> PageResult<T> of(IPage<E> page, Function<E, T> mapper) {
        return new PageResult<>(page.getRecords().stream().map(mapper).toList(),
                page.getTotal(), page.getCurrent(), page.getSize());
    }

    public static <T> PageResult<T> empty(long page, long size) {
        return new PageResult<>(List.of(), 0, page, size);
    }
}
