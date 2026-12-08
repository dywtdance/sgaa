package org.sgaa.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class ErrorCodeTest {

    @Test
    void codesAreUniqueAndMatchHttpStatus() {
        Set<Integer> seen = new HashSet<>();
        for (ErrorCode code : ErrorCode.values()) {
            assertTrue(seen.add(code.code()), "错误码重复：" + code);
            if (code != ErrorCode.OK) {
                assertEquals(code.httpStatus(), code.code() / 100, "前三位应等于 HTTP 状态码：" + code);
            }
        }
    }

    @Test
    void bizExceptionUsesDefaultMessage() {
        BizException e = new BizException(ErrorCode.NOT_FOUND);
        assertEquals("内容不存在或已下架", e.getMessage());
        assertEquals(ErrorCode.NOT_FOUND, e.getErrorCode());
        assertEquals("名额不足", BizException.conflict("名额不足").getMessage());
    }

    @Test
    void failResponseFallsBackToDefaultMessage() {
        ApiResponse<Object> r = ApiResponse.fail(ErrorCode.FORBIDDEN, null);
        assertEquals(40300, r.code());
        assertEquals("没有权限执行此操作", r.message());
        assertEquals(0, ApiResponse.ok().code());
    }
}
