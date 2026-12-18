package com.gymbooking.security;

import com.gymbooking.common.api.ErrorCode;
import com.gymbooking.common.exception.BusinessException;

public final class AuthContext {

    private static final ThreadLocal<AuthUser> CURRENT = new ThreadLocal<>();

    private AuthContext() {
    }

    public static void set(AuthUser user) {
        CURRENT.set(user);
    }

    public static AuthUser getOrNull() {
        return CURRENT.get();
    }

    public static AuthUser requireUser() {
        AuthUser user = CURRENT.get();
        if (user == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "未登录或登录会话已失效");
        }
        return user;
    }

    public static void requireRole(String roleCode) {
        AuthUser user = requireUser();
        if (!user.hasRole(roleCode)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权限执行该操作");
        }
    }

    public static void clear() {
        CURRENT.remove();
    }
}
