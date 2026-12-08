package org.sgaa.common;

/**
 * 错误码。前五位规则：前三位对应 HTTP 状态码，后两位区分同一状态下的不同原因。
 * 前端按 code 判断，按 message 显示；新增错误码追加在对应分组末尾，已发布的编码不要改。
 */
public enum ErrorCode {

    OK(0, 200, "ok"),

    /** 参数格式或业务校验不通过，message 给出具体原因。 */
    BAD_REQUEST(40000, 400, "请求参数有误"),
    /** 命中敏感词。 */
    SENSITIVE_WORD(40001, 400, "内容包含敏感词"),
    /** 图形验证码错误或已过期。 */
    CAPTCHA_INVALID(40002, 400, "验证码错误或已过期"),
    /** 上传文件过大。 */
    FILE_TOO_LARGE(40003, 400, "文件过大"),

    /** 未登录或登录已过期；前端收到后先尝试刷新令牌。 */
    UNAUTHORIZED(40100, 401, "请先登录"),

    /** 已登录但没有权限。 */
    FORBIDDEN(40300, 403, "没有权限执行此操作"),
    /** 账号未通过认证（待审核、已驳回），互动权限与游客相同。 */
    MEMBER_NOT_APPROVED(40301, 403, "请先完成校友认证"),
    /** 账号已停用。 */
    ACCOUNT_DISABLED(40302, 403, "账号已停用，如有疑问请联系秘书处"),

    NOT_FOUND(40400, 404, "内容不存在或已下架"),
    METHOD_NOT_ALLOWED(40500, 405, "请求方式不支持"),

    /** 状态冲突，如重复提交、名额已满、已报名。 */
    CONFLICT(40900, 409, "操作冲突，请刷新后重试"),
    /** 报名名额不足。 */
    EVENT_CAPACITY_EXCEEDED(40901, 409, "剩余名额不足"),

    /** 触发频率限制。 */
    TOO_MANY_REQUESTS(42900, 429, "操作过于频繁，请稍后再试"),

    INTERNAL_ERROR(50000, 500, "服务器开小差了，请稍后再试");

    private final int code;
    private final int httpStatus;
    private final String defaultMessage;

    ErrorCode(int code, int httpStatus, String defaultMessage) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }

    public int code() {
        return code;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
