package com.bookworm.common;

import java.time.Instant;
import java.util.List;

public record Problem(
        String type,
        String title,
        int status,
        String detail,
        String instance,
        String code,
        Instant timestamp,
        List<FieldError> errors) {

    public record FieldError(String field, String message) {}
}
