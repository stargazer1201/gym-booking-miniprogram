package com.gymbooking.controller;

import com.gymbooking.common.api.ApiResponse;
import com.gymbooking.security.AuthContext;
import com.gymbooking.security.AuthInterceptor;
import com.gymbooking.security.AuthUser;
import com.gymbooking.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/auth/wechat-login")
    public ApiResponse<Map<String, Object>> wechatLogin(@Valid @RequestBody WechatLoginRequest request) {
        return ApiResponse.ok(authService.wechatLogin(request.code(), request.nickname(), request.avatarUrl()));
    }

    @PostMapping("/auth/dev-login")
    public ApiResponse<Map<String, Object>> devMockLogin(@Valid @RequestBody DevLoginRequest request) {
        return ApiResponse.ok(authService.devMockLogin(request.openid(), request.nickname()));
    }

    @PostMapping("/auth/logout")
    public ApiResponse<Void> logout(HttpServletRequest request) {
        AuthContext.requireUser();
        String token = (String) request.getAttribute(AuthInterceptor.ATTR_AUTH_TOKEN);
        authService.logout(token);
        return ApiResponse.ok("已退出登录", null);
    }

    @PostMapping("/auth/bind-profile")
    public ApiResponse<Map<String, Object>> bindProfile(@Valid @RequestBody BindProfileRequest request) {
        AuthUser current = AuthContext.requireUser();
        return ApiResponse.ok(authService.redeemBindingCode(current.userId(), request.code()));
    }

    @GetMapping("/me")
    public ApiResponse<Map<String, Object>> me() {
        AuthUser current = AuthContext.requireUser();
        return ApiResponse.ok(authService.getCurrentUserInfo(current.userId()));
    }

    @PutMapping("/me/profile")
    public ApiResponse<Map<String, Object>> updateMyProfile(@RequestBody UpdateProfileRequest request) {
        AuthUser current = AuthContext.requireUser();
        return ApiResponse.ok(authService.updateOwnProfile(
                current.userId(), request.nickname(), request.avatarUrl(), request.phone()
        ));
    }

    @GetMapping("/coach/me")
    public ApiResponse<Map<String, Object>> coachMe() {
        AuthContext.requireRole("COACH");
        AuthUser current = AuthContext.requireUser();
        return ApiResponse.ok(authService.getCurrentUserInfo(current.userId()));
    }

    @PostMapping("/admin/auth/binding-codes")
    public ApiResponse<Map<String, Object>> generateBindingCode(@Valid @RequestBody GenerateBindingCodeRequest request) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(authService.generateBindingCode(
                request.targetRole(), request.targetProfileId(), request.expireHours()
        ));
    }

    public record WechatLoginRequest(
            @NotBlank(message = "微信登录凭证 code 不能为空") String code,
            String nickname,
            String avatarUrl
    ) {
    }

    public record DevLoginRequest(
            @NotBlank(message = "模拟登录 openid 不能为空") String openid,
            String nickname
    ) {
    }

    public record BindProfileRequest(
            @NotBlank(message = "绑定码不能为空") String code
    ) {
    }

    public record UpdateProfileRequest(
            String nickname,
            String avatarUrl,
            String phone
    ) {
    }

    public record GenerateBindingCodeRequest(
            @NotBlank(message = "目标角色不能为空") String targetRole,
            Long targetProfileId,
            Integer expireHours
    ) {
    }
}
