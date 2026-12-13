package org.sgaa.support;

import org.apache.ibatis.builder.MapperBuilderAssistant;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;

/**
 * 不启动 Spring 和数据库时，LambdaQueryWrapper / LambdaUpdateWrapper 需要实体的表信息才能把
 * {@code SysUser::getUsername} 解析成列名。单元测试里先调用 {@link #init(Class[])}。
 */
public final class MybatisPlusTestSupport {

    private static final MybatisConfiguration CONFIGURATION = new MybatisConfiguration();

    private MybatisPlusTestSupport() {
    }

    public static synchronized void init(Class<?>... entities) {
        for (Class<?> entity : entities) {
            if (TableInfoHelper.getTableInfo(entity) == null) {
                TableInfoHelper.initTableInfo(new MapperBuilderAssistant(CONFIGURATION, ""), entity);
            }
        }
    }
}
