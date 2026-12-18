package com.gymbooking.config;

import com.gymbooking.security.AuthInterceptor;
import com.gymbooking.service.AuthService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final ObjectProvider<AuthService> authServiceProvider;

    public WebMvcConfig(ObjectProvider<AuthService> authServiceProvider) {
        this.authServiceProvider = authServiceProvider;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        AuthService authService = authServiceProvider.getIfAvailable();
        if (authService != null) {
            registry.addInterceptor(new AuthInterceptor(authService))
                    .addPathPatterns("/api/**")
                    .excludePathPatterns(
                            "/api/health",
                            "/api/dicts",
                            "/api/dicts/**",
                            "/api/config/booking-rules",
                            "/api/auth/wechat-login",
                            "/api/auth/dev-login",
                            "/api/venues",
                            "/api/venues/**",
                            "/api/coaches",
                            "/api/coaches/**",
                            "/api/class-sessions",
                            "/api/class-sessions/**"
                    );
        }
    }
}
