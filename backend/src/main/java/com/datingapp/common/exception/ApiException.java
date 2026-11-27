package com.datingapp.common.exception;

import com.datingapp.common.api.ApiError;

import java.util.List;

/**
 * Base exception for expected business failures. Services throw it; {@link GlobalExceptionHandler}
 * turns it into the standard error envelope with the right HTTP status.
 */
public class ApiException extends RuntimeException {

    private final ErrorCode errorCode;
    private final List<ApiError.FieldViolation> fieldErrors;

    public ApiException(ErrorCode errorCode) {
        this(errorCode, errorCode.defaultMessage());
    }

    public ApiException(ErrorCode errorCode, String message) {
        this(errorCode, message, List.of());
    }

    protected ApiException(ErrorCode errorCode, String message, List<ApiError.FieldViolation> fieldErrors) {
        super(message);
        this.errorCode = errorCode;
        this.fieldErrors = List.copyOf(fieldErrors);
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public List<ApiError.FieldViolation> getFieldErrors() {
        return fieldErrors;
    }
}
