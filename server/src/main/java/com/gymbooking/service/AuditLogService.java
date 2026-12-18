package com.gymbooking.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gymbooking.security.AuthContext;
import com.gymbooking.security.AuthUser;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class AuditLogService {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public AuditLogService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public void record(
            String operatorRole,
            String action,
            String targetType,
            String targetId,
            String reason,
            Map<String, Object> detail
    ) {
        AuthUser current = AuthContext.getOrNull();
        Long operatorUserId = current != null ? current.userId() : null;
        String detailJson = null;
        if (detail != null && !detail.isEmpty()) {
            try {
                detailJson = objectMapper.writeValueAsString(detail);
            } catch (JsonProcessingException ignored) {
                detailJson = detail.toString();
            }
        }
        jdbcTemplate.update(
                """
                INSERT INTO audit_log (operator_user_id, operator_role, action, target_type, target_id, result, reason, detail_json)
                VALUES (?, ?, ?, ?, ?, 'SUCCESS', ?, ?)
                """,
                operatorUserId, operatorRole, action, targetType, targetId, reason, detailJson
        );
    }

    public Map<String, Object> listLogs(String action, int page, int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        int offset = (safePage - 1) * safeSize;

        String whereClause = (action != null && !action.isBlank()) ? " WHERE a.action = ? " : "";
        Object[] countParams = (action != null && !action.isBlank()) ? new Object[]{action} : new Object[]{};
        Object[] listParams = (action != null && !action.isBlank())
                ? new Object[]{action, safeSize, offset}
                : new Object[]{safeSize, offset};

        Integer total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_log a" + whereClause,
                Integer.class,
                countParams
        );

        List<Map<String, Object>> items = jdbcTemplate.query(
                """
                SELECT a.id, a.operator_user_id, u.nickname AS operator_name, a.operator_role,
                       a.action, a.target_type, a.target_id, a.result, a.reason, a.detail_json, a.created_at
                FROM audit_log a
                LEFT JOIN sys_user u ON u.id = a.operator_user_id
                """ + whereClause + " ORDER BY a.id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("operatorUserId", rs.getObject("operator_user_id"));
                    row.put("operatorName", rs.getString("operator_name"));
                    row.put("operatorRole", rs.getString("operator_role"));
                    row.put("action", rs.getString("action"));
                    row.put("targetType", rs.getString("target_type"));
                    row.put("targetId", rs.getString("target_id"));
                    row.put("result", rs.getString("result"));
                    row.put("reason", rs.getString("reason"));
                    row.put("detailJson", rs.getString("detail_json"));
                    row.put("createdAt", rs.getTimestamp("created_at").toLocalDateTime().toString());
                    return row;
                },
                listParams
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("page", safePage);
        result.put("size", safeSize);
        result.put("total", total != null ? total : 0);
        result.put("items", items);
        return result;
    }
}
