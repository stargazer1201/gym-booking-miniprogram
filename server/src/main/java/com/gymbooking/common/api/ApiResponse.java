package com.gymbooking.common.api;

import java.time.OffsetDateTime;
import java.time.ZoneId;

public record ApiResponse<T>(
        String code,
        String message,
        T data,
        OffsetDateTime timestamp
) {
    private static final ZoneId STORE_ZONE = ZoneId.of("Asia/Shanghai");

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(ErrorCode.OK.code(), ErrorCode.OK.defaultMessage(), data, OffsetDateTime.now(STORE_ZONE));
    }

    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>(ErrorCode.OK.code(), message, data, OffsetDateTime.now(STORE_ZONE));
    }

    public static ApiResponse<Void> error(ErrorCode errorCode, String message) {
        String finalMessage = (message == null || message.isBlank()) ? errorCode.defaultMessage() : message;
        return new ApiResponse<>(errorCode.code(), finalMessage, null, OffsetDateTime.now(STORE_ZONE));
    }
}
