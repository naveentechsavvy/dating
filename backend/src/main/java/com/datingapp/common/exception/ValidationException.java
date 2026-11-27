package com.datingapp.common.exception;

import com.datingapp.common.api.ApiError;

import java.util.List;

/** A business-rule validation failure tied to specific request fields (400 VALIDATION_FAILED). */
public class ValidationException extends ApiException {

    public ValidationException(ApiError.FieldViolation... violations) {
        super(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.defaultMessage(), List.of(violations));
    }
}
