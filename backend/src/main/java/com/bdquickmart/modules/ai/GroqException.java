package com.bdquickmart.modules.ai;

/** Failure talking to the Groq API. Carries whether a single retry is allowed. */
public class GroqException extends RuntimeException {

    private final boolean retryable;
    private final int statusCode;

    public GroqException(boolean retryable, int statusCode, String message) {
        super(message);
        this.retryable = retryable;
        this.statusCode = statusCode;
    }

    public boolean isRetryable() {
        return retryable;
    }

    public int getStatusCode() {
        return statusCode;
    }
}
