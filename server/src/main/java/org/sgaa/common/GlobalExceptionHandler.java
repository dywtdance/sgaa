package org.sgaa.common;

import java.util.stream.Collectors;

import org.sgaa.auth.security.AuthPrincipal;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;

/**
 * 全局异常处理：所有接口出错时都返回 {@link ApiResponse}，HTTP 状态码与 {@link ErrorCode} 对应。
 *
 * <p>日志分级（AGENTS.md 第 6 节）：
 * <ul>
 *   <li>5xx：ERROR，带完整堆栈。只记日志，不把内部信息返回给前端；前端凭响应头 X-Trace-Id 报错。</li>
 *   <li>401、403、429：INFO，便于排查越权和刷接口。</li>
 *   <li>其他业务异常和参数校验失败：DEBUG，属于正常业务分支。</li>
 * </ul>
 * 每行日志都自动带追踪号和当前用户（common.log.LogContext）。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BizException.class)
    public ResponseEntity<ApiResponse<Void>> handleBiz(BizException e, HttpServletRequest request) {
        ErrorCode code = e.getErrorCode();
        int status = code.httpStatus();
        if (status >= 500) {
            log.error("业务异常 {} {} code={} msg={}", request.getMethod(), request.getRequestURI(), code.code(), e.getMessage(), e);
        } else if (status == 401 || status == 403 || status == 429) {
            log.info("访问被拒绝 {} {} code={} msg={}", request.getMethod(), request.getRequestURI(), code.code(), e.getMessage());
        } else {
            log.debug("业务异常 {} {} code={} msg={}", request.getMethod(), request.getRequestURI(), code.code(), e.getMessage());
        }
        return build(code, e.getMessage());
    }

    /** @RequestBody 上的 @Valid 校验失败：返回第一个字段的提示。 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleBodyValidation(MethodArgumentNotValidException e, HttpServletRequest request) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(err -> err.getDefaultMessage())
                .findFirst()
                .orElse(ErrorCode.BAD_REQUEST.defaultMessage());
        if (log.isDebugEnabled()) {
            String fields = e.getBindingResult().getFieldErrors().stream()
                    .map(err -> err.getField())
                    .collect(Collectors.joining(","));
            log.debug("参数校验失败 {} {} fields={}", request.getMethod(), request.getRequestURI(), fields);
        }
        return build(ErrorCode.BAD_REQUEST, message);
    }

    /** 方法参数（@RequestParam、@PathVariable）上的约束校验失败。 */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiResponse<Void>> handleParamValidation(HandlerMethodValidationException e, HttpServletRequest request) {
        String message = e.getAllErrors().stream()
                .map(err -> err.getDefaultMessage())
                .filter(m -> m != null && !m.isBlank())
                .collect(Collectors.joining("；"));
        log.debug("参数校验失败 {} {} msg={}", request.getMethod(), request.getRequestURI(), message);
        return build(ErrorCode.BAD_REQUEST, message.isEmpty() ? null : message);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiResponse<Void>> handleBadRequest(Exception e, HttpServletRequest request) {
        log.debug("请求参数无法解析 {} {}：{}", request.getMethod(), request.getRequestURI(), e.getMessage());
        return build(ErrorCode.BAD_REQUEST, null);
    }

    /** 唯一约束冲突：并发下两个请求同时通过了“是否已存在”的检查。 */
    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<ApiResponse<Void>> handleDuplicate(DuplicateKeyException e, HttpServletRequest request) {
        log.info("唯一约束冲突 {} {}", request.getMethod(), request.getRequestURI());
        return build(ErrorCode.CONFLICT, "数据已存在，请刷新后重试");
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleUploadTooLarge(MaxUploadSizeExceededException e, HttpServletRequest request) {
        log.info("上传文件过大 {} {}", request.getMethod(), request.getRequestURI());
        return build(ErrorCode.FILE_TOO_LARGE, null);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(NoResourceFoundException e) {
        return build(ErrorCode.NOT_FOUND, "接口不存在");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethod(HttpRequestMethodNotSupportedException e) {
        return build(ErrorCode.METHOD_NOT_ALLOWED, null);
    }

    /**
     * 方法上的 {@code @PreAuthorize} 校验不通过。这类异常在进入控制器之后才抛出，不经过 Spring Security 的
     * AccessDeniedHandler，必须在这里转成 403，否则会落到下面的兜底处理变成 500。
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(AccessDeniedException e, HttpServletRequest request) {
        ErrorCode code = deniedCode(SecurityContextHolder.getContext().getAuthentication());
        log.info("权限不足 {} {} code={}", request.getMethod(), request.getRequestURI(), code.code());
        return build(code, null);
    }

    /**
     * 游客访问公开路径下要登录的方法（如前台文章的点赞）返回 401，前端去登录；已登录账号按
     * {@link AuthPrincipal#accessDeniedCode()}：后台 403，前台会员区分“未认证”与“已停用”。
     */
    static ErrorCode deniedCode(Authentication authentication) {
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            return ErrorCode.UNAUTHORIZED;
        }
        return authentication.getPrincipal() instanceof AuthPrincipal principal
                ? principal.accessDeniedCode()
                : ErrorCode.FORBIDDEN;
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiResponse<Void>> handleAuthentication(AuthenticationException e, HttpServletRequest request) {
        log.info("未登录 {} {}", request.getMethod(), request.getRequestURI());
        return build(ErrorCode.UNAUTHORIZED, null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception e, HttpServletRequest request) {
        log.error("未处理的异常 {} {}", request.getMethod(), request.getRequestURI(), e);
        return build(ErrorCode.INTERNAL_ERROR, null);
    }

    private static ResponseEntity<ApiResponse<Void>> build(ErrorCode code, String message) {
        return ResponseEntity.status(code.httpStatus()).body(ApiResponse.fail(code, message));
    }
}
