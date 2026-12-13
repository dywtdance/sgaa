package org.sgaa.auth.token;

/**
 * 一次刷新的结果。
 *
 * @param status          结果
 * @param subjectId       账号 id；无效时为 null
 * @param newRefreshToken 轮换出的新令牌原文，要写回 Cookie；只发 access token 时为 null
 */
public record RefreshResult(Status status, Long subjectId, String newRefreshToken) {

    public enum Status {
        /** 正常轮换：发新的 access token，并把新的 refresh token 写回 Cookie */
        ROTATED,
        /** 宽限期内的并发刷新：只发新的 access token，Cookie 不动 */
        ACCESS_ONLY,
        /** 无效、过期、已作废或被判定盗用：需要重新登录 */
        INVALID
    }

    static RefreshResult rotated(long subjectId, String newRefreshToken) {
        return new RefreshResult(Status.ROTATED, subjectId, newRefreshToken);
    }

    static RefreshResult accessOnly(long subjectId) {
        return new RefreshResult(Status.ACCESS_ONLY, subjectId, null);
    }

    static RefreshResult invalid() {
        return new RefreshResult(Status.INVALID, null, null);
    }

    public boolean isValid() {
        return status != Status.INVALID;
    }

    @Override
    public String toString() {
        return "RefreshResult[status=" + status + ", subjectId=" + subjectId + "]";
    }
}
