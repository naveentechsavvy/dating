package com.datingapp.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * Error details returned to clients. {@code code} is a stable, machine-readable value;
 * {@code message} is safe to show to users and never contains internal details.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ApiError(String code, String message, List<FieldViolation> fieldErrors, String requestId) {

    public record FieldViolation(String field, String message) {
    }
}
