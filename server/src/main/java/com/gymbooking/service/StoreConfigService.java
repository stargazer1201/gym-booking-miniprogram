package com.gymbooking.service;

import com.gymbooking.common.api.ErrorCode;
import com.gymbooking.common.exception.BusinessException;
import com.gymbooking.security.AuthContext;
import com.gymbooking.security.AuthUser;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StoreConfigService {

    private final JdbcTemplate jdbcTemplate;
    private final AuditLogService auditLogService;

    public StoreConfigService(JdbcTemplate jdbcTemplate, AuditLogService auditLogService) {
        this.jdbcTemplate = jdbcTemplate;
        this.auditLogService = auditLogService;
    }

    public Map<String, String> getAllConfigMap() {
        Map<String, String> map = new LinkedHashMap<>();
        jdbcTemplate.query(
                "SELECT config_key, config_value FROM store_config ORDER BY id ASC",
                rs -> {
                    map.put(rs.getString("config_key"), rs.getString("config_value"));
                }
        );
        return map;
    }

    public List<Map<String, Object>> listConfigsForAdmin() {
        return jdbcTemplate.query(
                "SELECT id, config_key, config_value, config_name, value_type, remark, updated_at FROM store_config ORDER BY id ASC",
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("configKey", rs.getString("config_key"));
                    row.put("configValue", rs.getString("config_value"));
                    row.put("configName", rs.getString("config_name"));
                    row.put("valueType", rs.getString("value_type"));
                    row.put("remark", rs.getString("remark"));
                    row.put("updatedAt", rs.getTimestamp("updated_at").toLocalDateTime().toString());
                    return row;
                }
        );
    }

    public Map<String, Object> getPublicBookingRules() {
        Map<String, String> all = getAllConfigMap();
        Map<String, Object> rules = new LinkedHashMap<>();
        rules.put("storeTimezone", all.getOrDefault("store_timezone", "Asia/Shanghai"));
        rules.put("openTime", all.getOrDefault("open_time", "08:00"));
        rules.put("closeTime", all.getOrDefault("close_time", "22:00"));
        rules.put("slotDurationMinutes", parseIntOrDefault(all.get("slot_duration_minutes"), 60));
        rules.put("maxAdvanceDays", parseIntOrDefault(all.get("max_advance_days"), 7));
        rules.put("bookingCutoffMinutes", parseIntOrDefault(all.get("booking_cutoff_minutes"), 30));
        rules.put("cancelCutoffMinutes", parseIntOrDefault(all.get("cancel_cutoff_minutes"), 120));
        return rules;
    }

    public ZoneId getStoreZone() {
        return ZoneId.of(getAllConfigMap().getOrDefault("store_timezone", "Asia/Shanghai"));
    }

    public int getSlotDurationMinutes() {
        return parseIntOrDefault(getAllConfigMap().get("slot_duration_minutes"), 60);
    }

    public int getMaxAdvanceDays() {
        return parseIntOrDefault(getAllConfigMap().get("max_advance_days"), 7);
    }

    public int getBookingCutoffMinutes() {
        return parseIntOrDefault(getAllConfigMap().get("booking_cutoff_minutes"), 30);
    }

    public int getCancelCutoffMinutes() {
        return parseIntOrDefault(getAllConfigMap().get("cancel_cutoff_minutes"), 120);
    }

    @Transactional
    public Map<String, Object> updateConfigs(Map<String, String> updates) {
        if (updates == null || updates.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "未提交任何配置变更");
        }
        Map<String, String> merged = new LinkedHashMap<>(getAllConfigMap());
        merged.putAll(updates);

        // 统一合法性校验
        LocalTime openTime = parseTime(merged.getOrDefault("open_time", "08:00"), "营业开始时间");
        LocalTime closeTime = parseTime(merged.getOrDefault("close_time", "22:00"), "营业结束时间");
        if (!openTime.isBefore(closeTime)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "营业开始时间必须早于营业结束时间");
        }
        validateRange(merged.get("slot_duration_minutes"), 15, 240, "默认预约时段长度（分钟）");
        validateRange(merged.get("max_advance_days"), 1, 60, "可提前预约天数");
        validateRange(merged.get("booking_cutoff_minutes"), 0, 1440, "停止报名提前量（分钟）");
        validateRange(merged.get("cancel_cutoff_minutes"), 0, 2880, "自助取消截止提前量（分钟）");
        try {
            ZoneId.of(merged.getOrDefault("store_timezone", "Asia/Shanghai"));
        } catch (Exception ex) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "门店时区格式无效");
        }

        AuthUser current = AuthContext.getOrNull();
        Long operatorId = current != null ? current.userId() : null;

        for (Map.Entry<String, String> entry : updates.entrySet()) {
            if (entry.getKey() == null || entry.getKey().isBlank() || entry.getValue() == null || entry.getValue().isBlank()) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "配置键与配置值不能为空");
            }
            int updated = jdbcTemplate.update(
                    "UPDATE store_config SET config_value = ?, updated_by = ? WHERE config_key = ?",
                    entry.getValue().trim(),
                    operatorId,
                    entry.getKey().trim()
            );
            if (updated == 0) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的配置键：" + entry.getKey());
            }
        }

        auditLogService.record(
                "ADMIN",
                "UPDATE_CONFIG",
                "STORE_CONFIG",
                "GLOBAL",
                "更新门店预约规则配置",
                new LinkedHashMap<>(updates)
        );
        return getPublicBookingRules();
    }

    private LocalTime parseTime(String text, String label) {
        try {
            return LocalTime.parse(text.trim());
        } catch (DateTimeParseException ex) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, label + "格式需为 HH:mm");
        }
    }

    private void validateRange(String raw, int min, int max, String label) {
        try {
            int value = Integer.parseInt(raw.trim());
            if (value < min || value > max) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, label + "需在 " + min + "~" + max + " 之间");
            }
        } catch (NumberFormatException | NullPointerException ex) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, label + "必须为有效整数");
        }
    }

    private int parseIntOrDefault(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}
