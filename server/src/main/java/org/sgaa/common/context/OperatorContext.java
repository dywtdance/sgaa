package org.sgaa.common.context;

/**
 * 当前请求的后台操作人（sys_user.id），供公共字段 create_user / update_user 自动填充。
 *
 * <p>由后台认证过滤器在请求开始时 {@link #setAdminUserId(Long)}，请求结束时必须 {@link #clear()}（M1 实现）。
 * 前台会员的请求不设置，公共字段保持为空（docs/database.md 第 1 节）。
 */
public final class OperatorContext {

    private static final ThreadLocal<Long> ADMIN_USER_ID = new ThreadLocal<>();

    private OperatorContext() {
    }

    public static void setAdminUserId(Long adminUserId) {
        ADMIN_USER_ID.set(adminUserId);
    }

    /** 当前后台操作人；前台请求、定时任务、未登录时为 null。 */
    public static Long adminUserId() {
        return ADMIN_USER_ID.get();
    }

    public static void clear() {
        ADMIN_USER_ID.remove();
    }
}
