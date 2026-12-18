package com.gymbooking.service;

import com.gymbooking.common.api.ErrorCode;
import com.gymbooking.common.exception.BusinessException;
import com.gymbooking.security.AuthContext;
import com.gymbooking.security.AuthUser;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminGroupClassService {

    private static final Set<String> RESOURCE_STATUSES = Set.of("ENABLED", "DISABLED");

    private final JdbcTemplate jdbcTemplate;
    private final DictService dictService;
    private final StoreConfigService storeConfigService;
    private final AuditLogService auditLogService;

    public AdminGroupClassService(
            JdbcTemplate jdbcTemplate,
            DictService dictService,
            StoreConfigService storeConfigService,
            AuditLogService auditLogService
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.dictService = dictService;
        this.storeConfigService = storeConfigService;
        this.auditLogService = auditLogService;
    }

    // ==================== 团课模板管理 ====================

    public List<Map<String, Object>> listTemplates(String categoryCode, String status) {
        StringBuilder where = new StringBuilder(" WHERE 1=1 ");
        List<Object> params = new ArrayList<>();
        if (categoryCode != null && !categoryCode.isBlank()) {
            where.append(" AND category_code = ? ");
            params.add(categoryCode.trim().toUpperCase());
        }
        if (status != null && !status.isBlank()) {
            where.append(" AND status = ? ");
            params.add(normalizeResourceStatus(status, "ENABLED"));
        }
        return jdbcTemplate.query(
                "SELECT id, name, category_code, duration_minutes, description, status FROM course_template" + where + " ORDER BY id ASC",
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("name", rs.getString("name"));
                    row.put("categoryCode", rs.getString("category_code"));
                    row.put("durationMinutes", rs.getInt("duration_minutes"));
                    row.put("description", rs.getString("description"));
                    row.put("status", rs.getString("status"));
                    return row;
                },
                params.toArray()
        );
    }

    @Transactional
    public Map<String, Object> createTemplate(
            String name,
            String categoryCode,
            Integer durationMinutes,
            String description,
            String status
    ) {
        if (name == null || name.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "课程模板名称不能为空");
        }
        String finalCat = categoryCode == null ? "" : categoryCode.trim().toUpperCase();
        dictService.assertEnabledItemExists("course_category", finalCat, "无效或已停用的团课分类：" + finalCat);
        int finalDuration = durationMinutes != null ? durationMinutes : 60;
        if (finalDuration < 15 || finalDuration > 240) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "建议课程时长需在 15~240 分钟之间");
        }
        String finalStatus = normalizeResourceStatus(status, "ENABLED");

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    """
                    INSERT INTO course_template (name, category_code, duration_minutes, description, status)
                    VALUES (?, ?, ?, ?, ?)
                    """,
                    Statement.RETURN_GENERATED_KEYS
            );
            ps.setString(1, name.trim());
            ps.setString(2, finalCat);
            ps.setInt(3, finalDuration);
            ps.setString(4, description);
            ps.setString(5, finalStatus);
            return ps;
        }, keyHolder);
        return getTemplateById(keyHolder.getKey().longValue());
    }

    @Transactional
    public Map<String, Object> updateTemplate(
            Long id,
            String name,
            String categoryCode,
            Integer durationMinutes,
            String description,
            String status
    ) {
        Map<String, Object> existing = getTemplateById(id);
        String finalName = (name != null && !name.isBlank()) ? name.trim() : (String) existing.get("name");
        String finalCat = (categoryCode != null && !categoryCode.isBlank())
                ? categoryCode.trim().toUpperCase()
                : (String) existing.get("categoryCode");
        if (categoryCode != null && !categoryCode.isBlank()) {
            dictService.assertEnabledItemExists("course_category", finalCat, "无效或已停用的团课分类：" + finalCat);
        }
        int finalDuration = durationMinutes != null ? durationMinutes : (Integer) existing.get("durationMinutes");
        if (finalDuration < 15 || finalDuration > 240) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "建议课程时长需在 15~240 分钟之间");
        }
        String finalDesc = description != null ? description : (String) existing.get("description");
        String finalStatus = (status != null && !status.isBlank())
                ? normalizeResourceStatus(status, (String) existing.get("status"))
                : (String) existing.get("status");

        jdbcTemplate.update(
                "UPDATE course_template SET name = ?, category_code = ?, duration_minutes = ?, description = ?, status = ? WHERE id = ?",
                finalName, finalCat, finalDuration, finalDesc, finalStatus, id
        );
        return getTemplateById(id);
    }

    // ==================== 团课场次管理、发布与整场取消 ====================

    public List<Map<String, Object>> listGroupSessions(
            LocalDate sessionDate,
            String sessionStatus,
            Long coachId,
            Long venueId
    ) {
        StringBuilder where = new StringBuilder(" WHERE bs.session_type = 'GROUP_CLASS' ");
        List<Object> params = new ArrayList<>();
        if (sessionDate != null) {
            where.append(" AND DATE(bs.start_time) = ? ");
            params.add(java.sql.Date.valueOf(sessionDate));
        }
        if (sessionStatus != null && !sessionStatus.isBlank()) {
            where.append(" AND bs.session_status = ? ");
            params.add(sessionStatus.trim().toUpperCase());
        }
        if (coachId != null) {
            where.append(" AND bs.coach_id = ? ");
            params.add(coachId);
        }
        if (venueId != null) {
            where.append(" AND bs.venue_id = ? ");
            params.add(venueId);
        }

        return jdbcTemplate.query(
                """
                SELECT bs.id, bs.course_template_id, ct.category_code, bs.title,
                       bs.coach_id, c.name AS coach_name,
                       bs.venue_id, v.name AS venue_name,
                       bs.start_time, bs.end_time, bs.capacity, bs.booked_count,
                       bs.session_status, bs.teaching_status, bs.cancel_reason
                FROM booking_session bs
                LEFT JOIN course_template ct ON ct.id = bs.course_template_id
                LEFT JOIN coach_profile c ON c.id = bs.coach_id
                LEFT JOIN venue v ON v.id = bs.venue_id
                """ + where + " ORDER BY bs.start_time ASC, bs.id ASC",
                (rs, rowNum) -> mapSessionRow(rs),
                params.toArray()
        );
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> createGroupSession(
            Long courseTemplateId,
            String title,
            Long coachId,
            Long venueId,
            LocalDateTime startTime,
            LocalDateTime endTime,
            Integer capacity,
            boolean publishImmediately
    ) {
        validateSameDayInterval(startTime, endTime);
        if (capacity == null || capacity < 1 || capacity > 200) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "团课容量需在 1~200 人之间");
        }
        Map<String, Object> template = getTemplateById(courseTemplateId);
        if (!"ENABLED".equals(template.get("status"))) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "课程模板已停用，无法新建团课场次");
        }
        String finalTitle = (title != null && !title.isBlank()) ? title.trim() : (String) template.get("name");
        ensureCoachAndVenueExist(coachId, venueId);

        AuthUser operator = AuthContext.getOrNull();
        Long operatorId = operator != null ? operator.userId() : null;

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    """
                    INSERT INTO booking_session (
                        session_type, course_template_id, title, coach_id, venue_id,
                        start_time, end_time, capacity, booked_count, session_status, teaching_status, created_by
                    ) VALUES ('GROUP_CLASS', ?, ?, ?, ?, ?, ?, ?, 0, 'DRAFT', 'PENDING', ?)
                    """,
                    Statement.RETURN_GENERATED_KEYS
            );
            ps.setLong(1, courseTemplateId);
            ps.setString(2, finalTitle);
            ps.setLong(3, coachId);
            ps.setLong(4, venueId);
            ps.setTimestamp(5, Timestamp.valueOf(startTime));
            ps.setTimestamp(6, Timestamp.valueOf(endTime));
            ps.setInt(7, capacity);
            if (operatorId == null) {
                ps.setNull(8, java.sql.Types.BIGINT);
            } else {
                ps.setLong(8, operatorId);
            }
            return ps;
        }, keyHolder);

        Long sessionId = keyHolder.getKey().longValue();
        if (publishImmediately) {
            return publishGroupSessionInternal(sessionId);
        }
        return getGroupSessionById(sessionId);
    }

    @Transactional
    public Map<String, Object> updateDraftGroupSession(
            Long sessionId,
            String title,
            Long coachId,
            Long venueId,
            LocalDateTime startTime,
            LocalDateTime endTime,
            Integer capacity
    ) {
        Map<String, Object> existing = getGroupSessionById(sessionId);
        if (!"DRAFT".equals(existing.get("sessionStatus"))) {
            throw new BusinessException(ErrorCode.CONFLICT, "仅草稿状态的团课支持直接编辑；已发布场次请先说明原因取消再重新安排");
        }
        String finalTitle = (title != null && !title.isBlank()) ? title.trim() : (String) existing.get("title");
        Long finalCoachId = coachId != null ? coachId : (Long) existing.get("coachId");
        Long finalVenueId = venueId != null ? venueId : (Long) existing.get("venueId");
        LocalDateTime finalStart = startTime != null ? startTime : LocalDateTime.parse((String) existing.get("startTime"));
        LocalDateTime finalEnd = endTime != null ? endTime : LocalDateTime.parse((String) existing.get("endTime"));
        int finalCapacity = capacity != null ? capacity : (Integer) existing.get("capacity");

        validateSameDayInterval(finalStart, finalEnd);
        if (finalCapacity < 1 || finalCapacity > 200) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "团课容量需在 1~200 人之间");
        }
        ensureCoachAndVenueExist(finalCoachId, finalVenueId);

        jdbcTemplate.update(
                """
                UPDATE booking_session
                SET title = ?, coach_id = ?, venue_id = ?, start_time = ?, end_time = ?, capacity = ?
                WHERE id = ? AND session_status = 'DRAFT'
                """,
                finalTitle, finalCoachId, finalVenueId, Timestamp.valueOf(finalStart), Timestamp.valueOf(finalEnd), finalCapacity, sessionId
        );
        return getGroupSessionById(sessionId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> publishGroupSession(Long sessionId) {
        return publishGroupSessionInternal(sessionId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> cancelGroupSession(Long sessionId, String reasonCode, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "整场取消必须填写取消原因");
        }
        String normalizedReasonCode = null;
        if (reasonCode != null && !reasonCode.isBlank()) {
            normalizedReasonCode = reasonCode.trim().toUpperCase();
            dictService.assertEnabledItemExists("cancel_reason_type", normalizedReasonCode, "无效的取消原因分类：" + normalizedReasonCode);
        }

        // 先读取目标教练与场地，严格遵循全局锁序：coach_profile -> venue -> booking_session
        Map<String, Object> snapshot = getGroupSessionById(sessionId);
        lockCoachAndVenue((Long) snapshot.get("coachId"), (Long) snapshot.get("venueId"));

        Map<String, Object> locked = lockGroupSessionForUpdate(sessionId);
        String currentStatus = (String) locked.get("sessionStatus");
        String teachingStatus = (String) locked.get("teachingStatus");
        if ("CANCELLED".equals(currentStatus)) {
            throw new BusinessException(ErrorCode.CONFLICT, "该团课场次已取消，请勿重复操作");
        }
        if ("FINISHED".equals(currentStatus) || "COMPLETED".equals(teachingStatus)) {
            throw new BusinessException(ErrorCode.CONFLICT, "已结束或已完成授课的团课场次不可取消");
        }

        AuthUser operator = AuthContext.getOrNull();
        Long operatorId = operator != null ? operator.userId() : null;
        Timestamp nowTs = Timestamp.valueOf(LocalDateTime.now(storeConfigService.getStoreZone()));

        // 1. 标记场次取消并清零有效报名数
        jdbcTemplate.update(
                """
                UPDATE booking_session
                SET session_status = 'CANCELLED', booked_count = 0, cancel_reason = ?, cancelled_by = ?, cancelled_at = ?
                WHERE id = ?
                """,
                reason.trim(), operatorId, nowTs, sessionId
        );

        // 2. 释放该场次关联的教练与场地资源占用
        int releasedOccupancies = jdbcTemplate.update(
                "UPDATE resource_occupancy SET status = 'RELEASED' WHERE session_id = ? AND status = 'ACTIVE'",
                sessionId
        );

        // 3. 联动取消该场次下全部有效会员预约，避免残留有效状态
        int cancelledReservations = jdbcTemplate.update(
                """
                UPDATE reservation
                SET status = 'CANCELLED', active_unique_key = NULL,
                    cancel_reason_code = ?, cancel_reason = ?, cancelled_by = ?, cancelled_at = ?
                WHERE session_id = ? AND status = 'ACTIVE'
                """,
                normalizedReasonCode, reason.trim(), operatorId, nowTs, sessionId
        );

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("previousStatus", currentStatus);
        detail.put("releasedOccupancies", releasedOccupancies);
        detail.put("cancelledReservations", cancelledReservations);
        auditLogService.record(
                "ADMIN",
                "ADMIN_CANCEL_SESSION",
                "BOOKING_SESSION",
                String.valueOf(sessionId),
                reason.trim(),
                detail
        );

        Map<String, Object> result = getGroupSessionById(sessionId);
        result.put("releasedOccupancies", releasedOccupancies);
        result.put("cancelledReservations", cancelledReservations);
        return result;
    }

    private Map<String, Object> publishGroupSessionInternal(Long sessionId) {
        Map<String, Object> snapshot = getGroupSessionById(sessionId);
        Long coachId = (Long) snapshot.get("coachId");
        Long venueId = (Long) snapshot.get("venueId");

        // 严格按统一锁序加锁：coach_profile -> venue -> booking_session
        String coachStatus = lockCoachForStatus(coachId);
        String venueStatus = lockVenueForStatus(venueId);
        Map<String, Object> locked = lockGroupSessionForUpdate(sessionId);

        if (!"DRAFT".equals(locked.get("sessionStatus"))) {
            throw new BusinessException(ErrorCode.CONFLICT, "仅草稿状态的团课允许发布，当前状态：" + locked.get("sessionStatus"));
        }
        if (!"ENABLED".equals(coachStatus)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "授课教练当前已停用，无法发布团课");
        }
        if (!"ENABLED".equals(venueStatus)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "授课场地当前已停用，无法发布团课");
        }

        LocalDateTime startTime = (LocalDateTime) locked.get("startTime");
        LocalDateTime endTime = (LocalDateTime) locked.get("endTime");
        Timestamp startTs = Timestamp.valueOf(startTime);
        Timestamp endTs = Timestamp.valueOf(endTime);

        // 校验在教练可用时段范围内
        Integer coachAvail = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM coach_available_slot
                WHERE coach_id = ? AND status = 'ENABLED' AND start_time <= ? AND end_time >= ?
                """,
                Integer.class,
                coachId, startTs, endTs
        );
        if (coachAvail == null || coachAvail == 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "团课时间不在该教练已启用的可用排班时段范围内");
        }

        // 校验在场地开放时段范围内
        Integer venueOpen = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM venue_open_slot
                WHERE venue_id = ? AND status = 'ENABLED' AND start_time <= ? AND end_time >= ?
                """,
                Integer.class,
                venueId, startTs, endTs
        );
        if (venueOpen == null || venueOpen == 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "团课时间不在该场地已启用的开放时段范围内");
        }

        // 左闭右开统一资源冲突检查：existing.start_time < newEnd AND existing.end_time > newStart
        Integer coachConflict = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM resource_occupancy
                WHERE resource_type = 'COACH' AND resource_id = ? AND status = 'ACTIVE'
                  AND start_time < ? AND end_time > ?
                """,
                Integer.class,
                coachId, endTs, startTs
        );
        if (coachConflict != null && coachConflict > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "教练在该时段已有其他团课或一对一安排，存在时间冲突");
        }

        Integer venueConflict = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM resource_occupancy
                WHERE resource_type = 'VENUE' AND resource_id = ? AND status = 'ACTIVE'
                  AND start_time < ? AND end_time > ?
                """,
                Integer.class,
                venueId, endTs, startTs
        );
        if (venueConflict != null && venueConflict > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "场地在该时段已被占用，存在时间冲突");
        }

        // 发布即占用教练和场地（即使当前尚无人报名）
        jdbcTemplate.update("UPDATE booking_session SET session_status = 'PUBLISHED' WHERE id = ?", sessionId);
        jdbcTemplate.update(
                """
                INSERT INTO resource_occupancy (session_id, resource_type, resource_id, start_time, end_time, status)
                VALUES (?, 'COACH', ?, ?, ?, 'ACTIVE')
                """,
                sessionId, coachId, startTs, endTs
        );
        jdbcTemplate.update(
                """
                INSERT INTO resource_occupancy (session_id, resource_type, resource_id, start_time, end_time, status)
                VALUES (?, 'VENUE', ?, ?, ?, 'ACTIVE')
                """,
                sessionId, venueId, startTs, endTs
        );

        return getGroupSessionById(sessionId);
    }

    private void lockCoachAndVenue(Long coachId, Long venueId) {
        if (coachId != null) {
            lockCoachForStatus(coachId);
        }
        if (venueId != null) {
            lockVenueForStatus(venueId);
        }
    }

    private String lockCoachForStatus(Long coachId) {
        List<String> list = jdbcTemplate.queryForList(
                "SELECT status FROM coach_profile WHERE id = ? FOR UPDATE",
                String.class,
                coachId
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "授课教练档案不存在");
        }
        return list.get(0);
    }

    private String lockVenueForStatus(Long venueId) {
        List<String> list = jdbcTemplate.queryForList(
                "SELECT status FROM venue WHERE id = ? FOR UPDATE",
                String.class,
                venueId
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "授课场地不存在");
        }
        return list.get(0);
    }

    private Map<String, Object> lockGroupSessionForUpdate(Long sessionId) {
        List<Map<String, Object>> rows = jdbcTemplate.query(
                """
                SELECT id, session_type, coach_id, venue_id, start_time, end_time, session_status, teaching_status
                FROM booking_session
                WHERE id = ?
                FOR UPDATE
                """,
                (rs, rowNum) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getLong("id"));
                    m.put("sessionType", rs.getString("session_type"));
                    m.put("coachId", rs.getObject("coach_id") != null ? rs.getLong("coach_id") : null);
                    m.put("venueId", rs.getObject("venue_id") != null ? rs.getLong("venue_id") : null);
                    m.put("startTime", rs.getTimestamp("start_time").toLocalDateTime());
                    m.put("endTime", rs.getTimestamp("end_time").toLocalDateTime());
                    m.put("sessionStatus", rs.getString("session_status"));
                    m.put("teachingStatus", rs.getString("teaching_status"));
                    return m;
                },
                sessionId
        );
        if (rows.isEmpty() || !"GROUP_CLASS".equals(rows.get(0).get("sessionType"))) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "团课场次不存在");
        }
        return rows.get(0);
    }

    private void ensureCoachAndVenueExist(Long coachId, Long venueId) {
        Integer coachCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM coach_profile WHERE id = ?", Integer.class, coachId);
        if (coachCount == null || coachCount == 0) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "教练档案不存在");
        }
        Integer venueCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM venue WHERE id = ?", Integer.class, venueId);
        if (venueCount == null || venueCount == 0) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "场地不存在");
        }
    }

    private Map<String, Object> getTemplateById(Long id) {
        List<Map<String, Object>> list = jdbcTemplate.query(
                "SELECT id, name, category_code, duration_minutes, description, status FROM course_template WHERE id = ?",
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("name", rs.getString("name"));
                    row.put("categoryCode", rs.getString("category_code"));
                    row.put("durationMinutes", rs.getInt("duration_minutes"));
                    row.put("description", rs.getString("description"));
                    row.put("status", rs.getString("status"));
                    return row;
                },
                id
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "课程模板不存在");
        }
        return list.get(0);
    }

    private Map<String, Object> getGroupSessionById(Long id) {
        List<Map<String, Object>> list = jdbcTemplate.query(
                """
                SELECT bs.id, bs.course_template_id, ct.category_code, bs.title,
                       bs.coach_id, c.name AS coach_name,
                       bs.venue_id, v.name AS venue_name,
                       bs.start_time, bs.end_time, bs.capacity, bs.booked_count,
                       bs.session_status, bs.teaching_status, bs.cancel_reason
                FROM booking_session bs
                LEFT JOIN course_template ct ON ct.id = bs.course_template_id
                LEFT JOIN coach_profile c ON c.id = bs.coach_id
                LEFT JOIN venue v ON v.id = bs.venue_id
                WHERE bs.id = ? AND bs.session_type = 'GROUP_CLASS'
                """,
                (rs, rowNum) -> mapSessionRow(rs),
                id
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "团课场次不存在");
        }
        return list.get(0);
    }

    private Map<String, Object> mapSessionRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        int capacity = rs.getInt("capacity");
        int bookedCount = rs.getInt("booked_count");
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", rs.getLong("id"));
        row.put("courseTemplateId", rs.getObject("course_template_id") != null ? rs.getLong("course_template_id") : null);
        row.put("categoryCode", rs.getString("category_code"));
        row.put("title", rs.getString("title"));
        row.put("coachId", rs.getObject("coach_id") != null ? rs.getLong("coach_id") : null);
        row.put("coachName", rs.getString("coach_name"));
        row.put("venueId", rs.getObject("venue_id") != null ? rs.getLong("venue_id") : null);
        row.put("venueName", rs.getString("venue_name"));
        row.put("startTime", rs.getTimestamp("start_time").toLocalDateTime().toString());
        row.put("endTime", rs.getTimestamp("end_time").toLocalDateTime().toString());
        row.put("capacity", capacity);
        row.put("bookedCount", bookedCount);
        row.put("remainingSeats", Math.max(0, capacity - bookedCount));
        row.put("sessionStatus", rs.getString("session_status"));
        row.put("teachingStatus", rs.getString("teaching_status"));
        row.put("cancelReason", rs.getString("cancel_reason"));
        return row;
    }

    private String normalizeResourceStatus(String raw, String fallback) {
        String value = (raw == null || raw.isBlank()) ? fallback : raw.trim().toUpperCase();
        if (value == null || !RESOURCE_STATUSES.contains(value)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "状态仅支持 ENABLED / DISABLED");
        }
        return value;
    }

    private void validateSameDayInterval(LocalDateTime startTime, LocalDateTime endTime) {
        if (startTime == null || endTime == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "开始时间与结束时间不能为空");
        }
        if (!startTime.isBefore(endTime)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "开始时间必须早于结束时间");
        }
        if (!startTime.toLocalDate().equals(endTime.toLocalDate())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "单场团课不支持跨日安排");
        }
    }
}
