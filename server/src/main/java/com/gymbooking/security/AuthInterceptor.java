package com.gymbooking.security;

import com.gymbooking.common.api.ErrorCode;
import com.gymbooking.common.exception.BusinessException;
import com.gymbooking.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

public class AuthInterceptor implements HandlerInterceptor {

    public static final String ATTR_AUTH_TOKEN = "GYM_AUTH_TOKEN";

    private final AuthService authService;

    public AuthInterceptor(AuthService authService) {
        this.authService = authService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String token = extractToken(request);
        AuthUser user = authService.resolveSessionUser(token);
        if (user == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "未登录或登录会话已失效");
        }

        AuthContext.set(user);
        request.setAttribute(ATTR_AUTH_TOKEN, token);

        String path = request.getRequestURI();
        if (path.startsWith("/api/admin/")) {
            if (!user.hasRole("ADMIN")) {
                throw new BusinessException(ErrorCode.FORBIDDEN, "仅管理员可执行该操作");
            }
        } else if (path.startsWith("/api/coach/")) {
            if (!user.hasRole("COACH") || user.coachProfileId() == null) {
                throw new BusinessException(ErrorCode.FORBIDDEN, "仅教练可执行该操作");
            }
        } else if (path.startsWith("/api/reservations")
                || path.startsWith("/api/me/reservations")
                || path.startsWith("/api/me/training-records")) {
            if (!user.hasRole("MEMBER") || user.memberProfileId() == null) {
                throw new BusinessException(ErrorCode.FORBIDDEN, "仅已绑定会员档案的账号可执行该会员操作");
            }
        }
        return true;
    }

    @Override
    public void afterCompletion(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler,
            Exception ex
    ) {
        AuthContext.clear();
    }

    public static String extractToken(HttpServletRequest request) {
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return authHeader.substring(7).trim();
        }
        String fallback = request.getHeader("X-Auth-Token");
        return fallback != null ? fallback.trim() : null;
    }
}
