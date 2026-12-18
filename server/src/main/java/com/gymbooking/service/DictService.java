package com.gymbooking.service;

import com.gymbooking.common.api.ErrorCode;
import com.gymbooking.common.exception.BusinessException;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DictService {

    private static final Set<String> ALLOWED_TAG_STYLES = Set.of("primary", "success", "warning", "danger", "default");
    private static final Set<String> ALLOWED_STATUSES = Set.of("ENABLED", "DISABLED");

    private final JdbcTemplate jdbcTemplate;
    private final AuditLogService auditLogService;

    public DictService(JdbcTemplate jdbcTemplate, AuditLogService auditLogService) {
        this.jdbcTemplate = jdbcTemplate;
        this.auditLogService = auditLogService;
    }

    public Map<String, List<Map<String, Object>>> getAllEnabledDictsGrouped() {
        List<Map<String, Object>> rows = jdbcTemplate.query(
                """
                SELECT i.id, i.dict_code, i.item_code, i.item_label, i.tag_style, i.sort_order, i.is_system, i.status, i.remark
                FROM sys_dict_item i
                INNER JOIN sys_dict_type t ON t.dict_code = i.dict_code
                WHERE t.status = 'ENABLED' AND i.status = 'ENABLED'
                ORDER BY i.dict_code ASC, i.sort_order ASC, i.id ASC
                """,
                (rs, rowNum) -> mapItem(rs)
        );
        Map<String, List<Map<String, Object>>> grouped = new LinkedHashMap<>();
        for (Map<String, Object> item : rows) {
            String dictCode = (String) item.get("dictCode");
            grouped.computeIfAbsent(dictCode, k -> new ArrayList<>()).add(item);
        }
        return grouped;
    }

    public List<Map<String, Object>> getEnabledItemsByDictCode(String dictCode) {
        ensureDictTypeExists(dictCode);
        return jdbcTemplate.query(
                """
                SELECT id, dict_code, item_code, item_label, tag_style, sort_order, is_system, status, remark
                FROM sys_dict_item
                WHERE dict_code = ? AND status = 'ENABLED'
                ORDER BY sort_order ASC, id ASC
                """,
                (rs, rowNum) -> mapItem(rs),
                dictCode
        );
    }

    public void assertEnabledItemExists(String dictCode, String itemCode, String errorMessage) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_dict_item WHERE dict_code = ? AND item_code = ? AND status = 'ENABLED'",
                Integer.class,
                dictCode,
                itemCode
        );
        if (count == null || count == 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, errorMessage);
        }
    }

    public List<Map<String, Object>> listDictTypesForAdmin() {
        return jdbcTemplate.query(
                """
                SELECT t.id, t.dict_code, t.dict_name, t.category, t.is_system, t.status, t.remark,
                       (SELECT COUNT(*) FROM sys_dict_item i WHERE i.dict_code = t.dict_code) AS item_count
                FROM sys_dict_type t
                ORDER BY t.category ASC, t.id ASC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("dictCode", rs.getString("dict_code"));
                    row.put("dictName", rs.getString("dict_name"));
                    row.put("category", rs.getString("category"));
                    row.put("isSystem", rs.getBoolean("is_system"));
                    row.put("status", rs.getString("status"));
                    row.put("remark", rs.getString("remark"));
                    row.put("itemCount", rs.getInt("item_count"));
                    return row;
                }
        );
    }

    public List<Map<String, Object>> listItemsForAdmin(String dictCode) {
        ensureDictTypeExists(dictCode);
        return jdbcTemplate.query(
                """
                SELECT id, dict_code, item_code, item_label, tag_style, sort_order, is_system, status, remark
                FROM sys_dict_item
                WHERE dict_code = ?
                ORDER BY sort_order ASC, id ASC
                """,
                (rs, rowNum) -> mapItem(rs),
                dictCode
        );
    }

    @Transactional
    public Map<String, Object> createDictItem(
            String dictCode,
            String itemCode,
            String itemLabel,
            String tagStyle,
            Integer sortOrder,
            String remark
    ) {
        Map<String, Object> typeInfo = ensureDictTypeExists(dictCode);
        if (!"BUSINESS_CATEGORY".equals(typeInfo.get("category"))) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "系统内置状态字典不允许新增状态编码，仅可维护展示名称、配色和排序");
        }
        String normalizedCode = itemCode == null ? "" : itemCode.trim().toUpperCase();
        if (!normalizedCode.matches("^[A-Z0-9_]{2,64}$")) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "字典项编码需为 2~64 位大写字母、数字或下划线");
        }
        String normalizedLabel = itemLabel == null ? "" : itemLabel.trim();
        if (normalizedLabel.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "字典项中文名称不能为空");
        }
        String finalTagStyle = validateTagStyle(tagStyle);
        int finalSort = sortOrder != null ? sortOrder : 10;

        KeyHolder keyHolder = new GeneratedKeyHolder();
        try {
            jdbcTemplate.update(con -> {
                PreparedStatement ps = con.prepareStatement(
                        """
                        INSERT INTO sys_dict_item (dict_code, item_code, item_label, tag_style, sort_order, is_system, status, remark)
                        VALUES (?, ?, ?, ?, ?, 0, 'ENABLED', ?)
                        """,
                        Statement.RETURN_GENERATED_KEYS
                );
                ps.setString(1, dictCode);
                ps.setString(2, normalizedCode);
                ps.setString(3, normalizedLabel);
                ps.setString(4, finalTagStyle);
                ps.setInt(5, finalSort);
                ps.setString(6, remark);
                return ps;
            }, keyHolder);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.CONFLICT, "该字典下已存在相同编码：" + normalizedCode);
        }

        Long id = keyHolder.getKey().longValue();
        auditLogService.record(
                "ADMIN",
                "UPDATE_DICT",
                "DICT_ITEM",
                String.valueOf(id),
                "新增数据字典项",
                Map.of("dictCode", dictCode, "itemCode", normalizedCode, "itemLabel", normalizedLabel)
        );
        return getItemById(id);
    }

    @Transactional
    public Map<String, Object> updateDictItem(
            Long id,
            String itemLabel,
            String tagStyle,
            Integer sortOrder,
            String status,
            String remark
    ) {
        Map<String, Object> existing = getItemById(id);
        boolean isSystem = Boolean.TRUE.equals(existing.get("isSystem"));

        String finalLabel = (itemLabel != null && !itemLabel.isBlank())
                ? itemLabel.trim()
                : (String) existing.get("itemLabel");
        String finalTagStyle = (tagStyle != null && !tagStyle.isBlank())
                ? validateTagStyle(tagStyle)
                : (String) existing.get("tagStyle");
        int finalSort = sortOrder != null ? sortOrder : (Integer) existing.get("sortOrder");
        String finalStatus = (status != null && !status.isBlank()) ? status.trim().toUpperCase() : (String) existing.get("status");

        if (!ALLOWED_STATUSES.contains(finalStatus)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "字典项状态仅支持 ENABLED 或 DISABLED");
        }
        if (isSystem && "DISABLED".equals(finalStatus)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "系统内置状态字典项不可停用，仅允许调整显示名称、配色和排序");
        }
        String finalRemark = remark != null ? remark : (String) existing.get("remark");

        jdbcTemplate.update(
                """
                UPDATE sys_dict_item
                SET item_label = ?, tag_style = ?, sort_order = ?, status = ?, remark = ?
                WHERE id = ?
                """,
                finalLabel, finalTagStyle, finalSort, finalStatus, finalRemark, id
        );

        auditLogService.record(
                "ADMIN",
                "UPDATE_DICT",
                "DICT_ITEM",
                String.valueOf(id),
                "更新数据字典项",
                Map.of(
                        "dictCode", existing.get("dictCode"),
                        "itemCode", existing.get("itemCode"),
                        "itemLabel", finalLabel,
                        "tagStyle", finalTagStyle,
                        "status", finalStatus
                )
        );
        return getItemById(id);
    }

    @Transactional
    public void deleteDictItem(Long id) {
        Map<String, Object> existing = getItemById(id);
        if (Boolean.TRUE.equals(existing.get("isSystem"))) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "系统内置状态字典项禁止删除");
        }
        String dictCode = (String) existing.get("dictCode");
        String itemCode = (String) existing.get("itemCode");

        if ("venue_type".equals(dictCode)) {
            Integer refCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM venue WHERE venue_type = ?", Integer.class, itemCode
            );
            if (refCount != null && refCount > 0) {
                throw new BusinessException(ErrorCode.CONFLICT, "已有场地使用该场地类型，无法删除，请改为停用");
            }
        } else if ("course_category".equals(dictCode)) {
            Integer refCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM course_template WHERE category_code = ?", Integer.class, itemCode
            );
            if (refCount != null && refCount > 0) {
                throw new BusinessException(ErrorCode.CONFLICT, "已有团课模板使用该分类，无法删除，请改为停用");
            }
        }

        jdbcTemplate.update("DELETE FROM sys_dict_item WHERE id = ?", id);
        auditLogService.record(
                "ADMIN",
                "UPDATE_DICT",
                "DICT_ITEM",
                String.valueOf(id),
                "删除自定义字典项",
                Map.of("dictCode", dictCode, "itemCode", itemCode)
        );
    }

    private Map<String, Object> ensureDictTypeExists(String dictCode) {
        List<Map<String, Object>> list = jdbcTemplate.query(
                "SELECT dict_code, dict_name, category, is_system, status FROM sys_dict_type WHERE dict_code = ?",
                (rs, rowNum) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("dictCode", rs.getString("dict_code"));
                    m.put("dictName", rs.getString("dict_name"));
                    m.put("category", rs.getString("category"));
                    m.put("isSystem", rs.getBoolean("is_system"));
                    m.put("status", rs.getString("status"));
                    return m;
                },
                dictCode
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "数据字典类型不存在：" + dictCode);
        }
        return list.get(0);
    }

    private Map<String, Object> getItemById(Long id) {
        List<Map<String, Object>> list = jdbcTemplate.query(
                """
                SELECT id, dict_code, item_code, item_label, tag_style, sort_order, is_system, status, remark
                FROM sys_dict_item
                WHERE id = ?
                """,
                (rs, rowNum) -> mapItem(rs),
                id
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "数据字典项不存在");
        }
        return list.get(0);
    }

    private String validateTagStyle(String tagStyle) {
        String normalized = (tagStyle == null || tagStyle.isBlank()) ? "default" : tagStyle.trim().toLowerCase();
        if (!ALLOWED_TAG_STYLES.contains(normalized)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "标签样式仅支持 primary/success/warning/danger/default");
        }
        return normalized;
    }

    private Map<String, Object> mapItem(java.sql.ResultSet rs) throws java.sql.SQLException {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", rs.getLong("id"));
        row.put("dictCode", rs.getString("dict_code"));
        row.put("itemCode", rs.getString("item_code"));
        row.put("itemLabel", rs.getString("item_label"));
        row.put("tagStyle", rs.getString("tag_style"));
        row.put("sortOrder", rs.getInt("sort_order"));
        row.put("isSystem", rs.getBoolean("is_system"));
        row.put("status", rs.getString("status"));
        row.put("remark", rs.getString("remark"));
        return row;
    }
}
