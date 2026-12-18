package com.gymbooking.common.api;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    OK("OK", "操作成功", HttpStatus.OK),
    BAD_REQUEST("BAD_REQUEST", "请求参数不合法", HttpStatus.BAD_REQUEST),
    UNAUTHORIZED("UNAUTHORIZED", "未登录或登录已失效", HttpStatus.UNAUTHORIZED),
    FORBIDDEN("FORBIDDEN", "无权限执行该操作", HttpStatus.FORBIDDEN),
    NOT_FOUND("NOT_FOUND", "请求的资源不存在", HttpStatus.NOT_FOUND),
    CONFLICT("CONFLICT", "预约或资源存在冲突", HttpStatus.CONFLICT),
    INTERNAL_ERROR("INTERNAL_ERROR", "服务内部异常，请稍后重试", HttpStatus.INTERNAL_SERVER_ERROR);

    private final String code;
    private final String defaultMessage;
    private final HttpStatus httpStatus;

    ErrorCode(String code, String defaultMessage, HttpStatus httpStatus) {
        this.code = code;
        this.defaultMessage = defaultMessage;
        this.httpStatus = httpStatus;
    }

    public String code() {
        return code;
    }

    public String defaultMessage() {
        return defaultMessage;
    }

    public HttpStatus httpStatus() {
        return httpStatus;
    }
}
