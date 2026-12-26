package com.bdquickmart.common.api;

import org.springframework.http.HttpStatus;

/**
 * Application-level result codes carried in {@link ApiResponse#code()}.
 *
 * <p>These are stable, machine-readable identifiers that clients may branch on.
 * HTTP status codes remain the primary signal; {@link #toHttpStatus()} defines
 * the single authoritative mapping from an {@code ApiCode} to the HTTP status
 * returned by the exception handler.
 */
public enum ApiCode {

    SUCCESS("BDQM-0000", "Request completed successfully"),

    // 4xx - client errors
    VALIDATION_ERROR("BDQM-0400", "Request validation failed"),
    UNAUTHORIZED("BDQM-0401", "Authentication is required"),
    INVALID_CREDENTIALS("BDQM-0402", "Invalid credentials"),
    FORBIDDEN("BDQM-0403", "Access is denied"),
    NOT_FOUND("BDQM-0404", "Resource not found"),
    CONFLICT("BDQM-0409", "Resource conflict"),
    TOKEN_INVALID("BDQM-0410", "Token is invalid"),
    TOKEN_EXPIRED("BDQM-0411", "Token has expired"),
    ACCOUNT_DISABLED("BDQM-0412", "Account is not active"),
    RIDER_OFFLINE("BDQM-0413", "Rider is offline"),
    RIDER_NOT_ACTIVE("BDQM-0414", "Rider is not approved or active"),
    UNPROCESSABLE_ENTITY("BDQM-0422", "Request could not be processed"),
    RATE_LIMITED("BDQM-0429", "Too many requests"),

    // 5xx - server errors
    INTERNAL_ERROR("BDQM-0500", "Unexpected server error"),
    SERVICE_UNAVAILABLE("BDQM-0503", "Service temporarily unavailable");

    private final String code;
    private final String defaultMessage;

    ApiCode(String code, String defaultMessage) {
        this.code = code;
        this.defaultMessage = defaultMessage;
    }

    public String getCode() {
        return code;
    }

    public String getDefaultMessage() {
        return defaultMessage;
    }

    /** Authoritative HTTP status for this application code. */
    public HttpStatus toHttpStatus() {
        return switch (this) {
            case SUCCESS -> HttpStatus.OK;
            case VALIDATION_ERROR -> HttpStatus.BAD_REQUEST;
            case UNAUTHORIZED, INVALID_CREDENTIALS, TOKEN_INVALID, TOKEN_EXPIRED,
                 ACCOUNT_DISABLED -> HttpStatus.UNAUTHORIZED;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CONFLICT, RIDER_OFFLINE, RIDER_NOT_ACTIVE -> HttpStatus.CONFLICT;
            case UNPROCESSABLE_ENTITY -> HttpStatus.UNPROCESSABLE_ENTITY;
            case RATE_LIMITED -> HttpStatus.TOO_MANY_REQUESTS;
            case INTERNAL_ERROR -> HttpStatus.INTERNAL_SERVER_ERROR;
            case SERVICE_UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
        };
    }
}
