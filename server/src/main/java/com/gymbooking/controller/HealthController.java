package com.gymbooking.controller;

import com.gymbooking.common.api.ApiResponse;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class HealthController {

    private final ObjectProvider<JdbcTemplate> jdbcTemplateProvider;
    private final String storeTimezone;

    public HealthController(
            ObjectProvider<JdbcTemplate> jdbcTemplateProvider,
            @Value("${app.store.timezone:Asia/Shanghai}") String storeTimezone
    ) {
        this.jdbcTemplateProvider = jdbcTemplateProvider;
        this.storeTimezone = storeTimezone;
    }

    @GetMapping("/health")
    public ApiResponse<Map<String, Object>> health() {
        ZoneId zoneId = ZoneId.of(storeTimezone);

        Map<String, Object> dbInfo = new LinkedHashMap<>();
        JdbcTemplate jdbcTemplate = jdbcTemplateProvider.getIfAvailable();
        if (jdbcTemplate == null) {
            dbInfo.put("status", "NOT_CONFIGURED");
            dbInfo.put("detail", "当前未启用数据源");
        } else {
            try {
                Integer result = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
                if (Integer.valueOf(1).equals(result)) {
                    dbInfo.put("status", "UP");
                    dbInfo.put("detail", "数据库连接正常");
                } else {
                    dbInfo.put("status", "UNAVAILABLE");
                    dbInfo.put("detail", "数据库连通性校验未通过");
                }
            } catch (Exception ex) {
                dbInfo.put("status", "UNAVAILABLE");
                dbInfo.put("detail", "数据库暂不可连，请检查本地配置或 MySQL 服务");
            }
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("status", "UP");
        data.put("service", "gym-booking-server");
        data.put("timezone", storeTimezone);
        data.put("serverTime", OffsetDateTime.now(zoneId));
        data.put("database", dbInfo);

        return ApiResponse.ok(data);
    }
}
