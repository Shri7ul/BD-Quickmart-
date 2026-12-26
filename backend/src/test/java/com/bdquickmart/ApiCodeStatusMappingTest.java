package com.bdquickmart;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.bdquickmart.common.api.ApiCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Step 2 fix: every ApiCode maps to one authoritative HTTP status. */
@DisplayName("ApiCode -> HTTP status mapping")
class ApiCodeStatusMappingTest {

    @Test
    @DisplayName("1. Business codes map to matching HTTP statuses")
    void mappingMatchesCodeSemantics() {
        assertEquals(HttpStatus.OK, ApiCode.SUCCESS.toHttpStatus());
        assertEquals(HttpStatus.BAD_REQUEST, ApiCode.VALIDATION_ERROR.toHttpStatus());
        assertEquals(HttpStatus.UNAUTHORIZED, ApiCode.UNAUTHORIZED.toHttpStatus());
        assertEquals(HttpStatus.UNAUTHORIZED, ApiCode.INVALID_CREDENTIALS.toHttpStatus());
        assertEquals(HttpStatus.UNAUTHORIZED, ApiCode.TOKEN_INVALID.toHttpStatus());
        assertEquals(HttpStatus.UNAUTHORIZED, ApiCode.TOKEN_EXPIRED.toHttpStatus());
        assertEquals(HttpStatus.UNAUTHORIZED, ApiCode.ACCOUNT_DISABLED.toHttpStatus());
        assertEquals(HttpStatus.FORBIDDEN, ApiCode.FORBIDDEN.toHttpStatus());
        assertEquals(HttpStatus.NOT_FOUND, ApiCode.NOT_FOUND.toHttpStatus());
        assertEquals(HttpStatus.CONFLICT, ApiCode.CONFLICT.toHttpStatus());
        assertEquals(HttpStatus.CONFLICT, ApiCode.RIDER_OFFLINE.toHttpStatus());
        assertEquals(HttpStatus.CONFLICT, ApiCode.RIDER_NOT_ACTIVE.toHttpStatus());
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ApiCode.UNPROCESSABLE_ENTITY.toHttpStatus());
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ApiCode.RATE_LIMITED.toHttpStatus());
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, ApiCode.INTERNAL_ERROR.toHttpStatus());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ApiCode.SERVICE_UNAVAILABLE.toHttpStatus());
    }
}
