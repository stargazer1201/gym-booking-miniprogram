package com.gymbooking.service;

import com.gymbooking.common.api.ErrorCode;
import com.gymbooking.common.exception.BusinessException;
import com.gymbooking.security.AuthContext;
import com.gymbooking.security.AuthUser;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminOperationService {

    private static final Set<String> RESERVATION_TYPES = Set.of("VENUE_BOOKING", "PRIVATE_TRAINING", "GROUP_CLASS");
    private static final Set<String> TEACHING_TYPES = Set.of("GROUP_CLASS", "PRIVATE_TRAINING");
    private static final Set<String> RESERVATION_STATUSES = Set.of("ACTIVE", "CANCELLED");
    private static final Set<String> ATTENDANCE_STATUSES = Set.of("UNRECORDED", "ATTENDED", "ABSENT");
    private static final Set<String> TEACHING_STATUSES = Set.of("PENDING", "COMPLETED");

    private final JdbcTemplate jdbcTemplate;
    private final StoreConfigService storeConfigService;
    private final DictService dictService;
    private final AuditLogService auditLogService;

    public AdminOperationService(
            JdbcTemplate jdbcTemplate,
            StoreConfigService storeConfigService,
            DictService dictService,
            AuditLogService auditLogService
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.storeConfigService = storeConfigService;
        this.dictService = dictService;
        this.auditLogService = auditLogService;
    }

    // ==================== 管理端：全店预约查询 ====================

    public Map<String, Object> listReservations(
            LocalDate date,
            String reservationType,
            String status,
            String attendanceStatus,
            String teachingStatus,
            Long memberId,
            Long coachId,
            Long venueId,
            String keyword,
            int page,
            int size
    ) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        int offset = (safePage - 1) * safeSize;

        StringBuilder where = new StringBuilder(" WHERE 1=1 ");
        List<Object> params = new ArrayList<>();

        if (date != null) {
            where.append(" AND DATE(r.start_time) = ? ");
            params.add(Date.valueOf(date));
        }
        if (reservationType != null && !reservationType.isBlank()) {
            String v = reservationType.trim().toUpperCase();
            if (!RESERVATION_TYPES.contains(v)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "无效的预约类型筛选：" + reservationType);
            }
            where.append(" AND r.reservation_type = ? ");
            params.add(v);
        }
        if (status != null && !status.isBlank()) {
            String v = status.trim().toUpperCase();
            if (!RESERVATION_STATUSES.contains(v)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "无效的预约状态筛选：" + status);
            }
            where.append(" AND r.status = ? ");
            params.add(v);
        }
        if (attendanceStatus != null && !attendanceStatus.isBlank()) {
            String v = attendanceStatus.trim().toUpperCase();
            if (!ATTENDANCE_STATUSES.contains(v)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "无效的到课状态筛选：" + attendanceStatus);
            }
            where.append(" AND r.attendance_status = ? ");
            params.add(v);
        }
        if (teachingStatus != null && !teachingStatus.isBlank()) {
            String v = teachingStatus.trim().toUpperCase();
            if (!TEACHING_STATUSES.contains(v)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "无效的授课状态筛选：" + teachingStatus);
            }
            where.append(" AND bs.teaching_status = ? ");
            params.add(v);
        }
        if (memberId != null) {
            where.append(" AND r.member_id = ? ");
            params.add(memberId);
        }
        if (coachId != null) {
            where.append(" AND bs.coach_id = ? ");
            params.add(coachId);
        }
        if (venueId != null) {
            where.append(" AND bs.venue_id = ? ");
            params.add(venueId);
        }
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim() + "%";
            where.append(" AND (r.reservation_no LIKE ? OR m.member_no LIKE ? OR m.name LIKE ? OR bs.title LIKE ?) ");
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }

        Integer total = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM reservation r
                INNER JOIN booking_session bs ON bs.id = r.session_id
                INNER JOIN member_profile m ON m.id = r.member_id
                """ + where,
                Integer.class,
                params.toArray()
        );

        List<Object> queryParams = new ArrayList<>(params);
        queryParams.add(safeSize);
        queryParams.add(offset);

        List<Map<String, Object>> items = jdbcTemplate.query(
                """
                SELECT r.id, r.reservation_no, r.session_id, r.member_id,
                       m.member_no, m.name AS member_name, m.phone AS member_phone,
                       r.reservation_type, r.start_time, r.end_time, r.status,
                       r.attendance_status, r.attendance_updated_at, r.member_remark,
                       r.cancel_reason_code, r.cancel_reason, r.cancelled_at, r.created_at,
                       bs.title AS session_title, bs.session_status, bs.teaching_status,
                       bs.coach_id, c.name AS coach_name,
                       bs.venue_id, v.name AS venue_name
                FROM reservation r
                INNER JOIN booking_session bs ON bs.id = r.session_id
                INNER JOIN member_profile m ON m.id = r.member_id
                LEFT JOIN coach_profile c ON c.id = bs.coach_id
                LEFT JOIN venue v ON v.id = bs.venue_id
                """ + where + " ORDER BY r.start_time DESC, r.id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("reservationNo", rs.getString("reservation_no"));
                    row.put("sessionId", rs.getLong("session_id"));
                    row.put("memberId", rs.getLong("member_id"));
                    row.put("memberNo", rs.getString("member_no"));
                    row.put("memberName", rs.getString("member_name"));
                    row.put("memberPhone", rs.getString("member_phone"));
                    row.put("reservationType", rs.getString("reservation_type"));
                    row.put("title", rs.getString("session_title"));
                    row.put("coachId", rs.getObject("coach_id") != null ? rs.getLong("coach_id") : null);
                    row.put("coachName", rs.getString("coach_name"));
                    row.put("venueId", rs.getObject("venue_id") != null ? rs.getLong("venue_id") : null);
                    row.put("venueName", rs.getString("venue_name"));
                    row.put("startTime", rs.getTimestamp("start_time").toLocalDateTime().toString());
                    row.put("endTime", rs.getTimestamp("end_time").toLocalDateTime().toString());
                    row.put("status", rs.getString("status"));
                    row.put("sessionStatus", rs.getString("session_status"));
                    row.put("teachingStatus", rs.getString("teaching_status"));
                    row.put("attendanceStatus", rs.getString("attendance_status"));
                    row.put("attendanceUpdatedAt", rs.getTimestamp("attendance_updated_at") != null
                            ? rs.getTimestamp("attendance_updated_at").toLocalDateTime().toString()
                            : null);
                    row.put("memberRemark", rs.getString("member_remark"));
                    row.put("cancelReasonCode", rs.getString("cancel_reason_code"));
                    row.put("cancelReason", rs.getString("cancel_reason"));
                    row.put("cancelledAt", rs.getTimestamp("cancelled_at") != null
                            ? rs.getTimestamp("cancelled_at").toLocalDateTime().toString()
                            : null);
                    row.put("createdAt", rs.getTimestamp("created_at").toLocalDateTime().toString());
                    return row;
                },
                queryParams.toArray()
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("page", safePage);
        result.put("size", safeSize);
        result.put("total", total != null ? total : 0);
        result.put("items", items);
        return result;
    }

    // ==================== 管理端：受控取消单条预约 ====================

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> adminCancelReservation(Long reservationId, String reasonCode, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "管理员取消预约必须填写取消原因");
        }
        String normalizedReasonCode = null;
        if (reasonCode != null && !reasonCode.isBlank()) {
            normalizedReasonCode = reasonCode.trim().toUpperCase();
            dictService.assertEnabledItemExists("cancel_reason_type", normalizedReasonCode, "无效的取消原因分类：" + normalizedReasonCode);
        }

        // 先读取目标关联对象，严格按全局锁序加锁：member_profile -> coach_profile -> venue -> booking_session
        List<Map<String, Object>> snaps = jdbcTemplate.queryForList(
                """
                SELECT r.id, r.member_id, r.session_id, bs.coach_id, bs.venue_id
                FROM reservation r
                INNER JOIN booking_session bs ON bs.id = r.session_id
                WHERE r.id = ?
                """,
                reservationId
        );
        if (snaps.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "预约记录不存在");
        }
        Map<String, Object> snap = snaps.get(0);
        Long memberId = ((Number) snap.get("member_id")).longValue();
        Long sessionId = ((Number) snap.get("session_id")).longValue();
        Long coachId = snap.get("coach_id") != null ? ((Number) snap.get("coach_id")).longValue() : null;
        Long venueId = snap.get("venue_id") != null ? ((Number) snap.get("venue_id")).longValue() : null;

        jdbcTemplate.queryForList("SELECT id FROM member_profile WHERE id = ? FOR UPDATE", memberId);
        if (coachId != null) {
            jdbcTemplate.queryForList("SELECT id FROM coach_profile WHERE id = ? FOR UPDATE", coachId);
        }
        if (venueId != null) {
            jdbcTemplate.queryForList("SELECT id FROM venue WHERE id = ? FOR UPDATE", venueId);
        }
        Map<String, Object> session = jdbcTemplate.queryForMap(
                "SELECT id, session_type, session_status, teaching_status, booked_count FROM booking_session WHERE id = ? FOR UPDATE",
                sessionId
        );
        Map<String, Object> res = jdbcTemplate.queryForMap(
                "SELECT id, reservation_no, reservation_type, status, attendance_status FROM reservation WHERE id = ? FOR UPDATE",
                reservationId
        );

        if ("CANCELLED".equals(res.get("status"))) {
            throw new BusinessException(ErrorCode.CONFLICT, "该预约已取消，请勿重复操作");
        }
        if ("FINISHED".equals(session.get("session_status")) || "COMPLETED".equals(session.get("teaching_status"))) {
            throw new BusinessException(ErrorCode.CONFLICT, "已结束或已完成授课的预约不可取消");
        }
        if (!"UNRECORDED".equals(res.get("attendance_status"))) {
            throw new BusinessException(ErrorCode.CONFLICT, "该预约已登记到课状态，不可直接取消，请先更正到课记录");
        }

        AuthUser operator = AuthContext.getOrNull();
        Long operatorId = operator != null ? operator.userId() : null;
        LocalDateTime now = LocalDateTime.now(storeConfigService.getStoreZone());
        Timestamp nowTs = Timestamp.valueOf(now);
        String trimmedReason = reason.trim();

        jdbcTemplate.update(
                """
                UPDATE reservation
                SET status = 'CANCELLED', active_unique_key = NULL,
                    cancel_reason_code = ?, cancel_reason = ?, cancelled_by = ?, cancelled_at = ?
                WHERE id = ? AND status = 'ACTIVE'
                """,
                normalizedReasonCode, trimmedReason, operatorId, nowTs, reservationId
        );

        int releasedOccupancies = 0;
        String resType = (String) res.get("reservation_type");
        if ("GROUP_CLASS".equals(resType)) {
            jdbcTemplate.update(
                    "UPDATE booking_session SET booked_count = GREATEST(0, booked_count - 1) WHERE id = ?",
                    sessionId
            );
        } else {
            releasedOccupancies = jdbcTemplate.update(
                    "UPDATE resource_occupancy SET status = 'RELEASED' WHERE session_id = ? AND status = 'ACTIVE'",
                    sessionId
            );
            jdbcTemplate.update(
                    """
                    UPDATE booking_session
                    SET session_status = 'CANCELLED', booked_count = 0,
                        cancel_reason = ?, cancelled_by = ?, cancelled_at = ?
                    WHERE id = ?
                    """,
                    trimmedReason, operatorId, nowTs, sessionId
            );
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("reservationNo", res.get("reservation_no"));
        detail.put("reservationType", resType);
        detail.put("sessionId", sessionId);
        detail.put("memberId", memberId);
        detail.put("releasedOccupancies", releasedOccupancies);
        auditLogService.record(
                "ADMIN",
                "ADMIN_CANCEL_RESERVATION",
                "RESERVATION",
                String.valueOf(reservationId),
                trimmedReason,
                detail
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", reservationId);
        result.put("reservationNo", res.get("reservation_no"));
        result.put("sessionId", sessionId);
        result.put("reservationType", resType);
        result.put("status", "CANCELLED");
        result.put("cancelReasonCode", normalizedReasonCode);
        result.put("cancelReason", trimmedReason);
        result.put("releasedOccupancies", releasedOccupancies);
        result.put("cancelledAt", now.toString());
        return result;
    }

    // ==================== 管理端：到课记录异常更正 ====================

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> correctAttendance(Long reservationId, String attendanceStatus, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "更正到课状态必须填写更正原因");
        }
        String targetStatus = attendanceStatus == null ? "" : attendanceStatus.trim().toUpperCase();
        if (!ATTENDANCE_STATUSES.contains(targetStatus)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "到课状态仅支持 UNRECORDED / ATTENDED / ABSENT");
        }

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                """
                SELECT id, reservation_no, session_id, member_id, reservation_type, status, attendance_status
                FROM reservation WHERE id = ? FOR UPDATE
                """,
                reservationId
        );
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "预约记录不存在");
        }
        Map<String, Object> res = rows.get(0);
        String resType = (String) res.get("reservation_type");
        if (!TEACHING_TYPES.contains(resType)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "场地自主训练没有到课记录，无需更正");
        }
        if (!"ACTIVE".equals(res.get("status"))) {
            throw new BusinessException(ErrorCode.CONFLICT, "已取消的预约记录不可更正到课状态");
        }

        String beforeStatus = (String) res.get("attendance_status");
        AuthUser operator = AuthContext.getOrNull();
        Long operatorId = operator != null ? operator.userId() : null;
        LocalDateTime now = LocalDateTime.now(storeConfigService.getStoreZone());
        String trimmedReason = reason.trim();

        jdbcTemplate.update(
                """
                UPDATE reservation
                SET attendance_status = ?, attendance_updated_by = ?, attendance_updated_at = ?
                WHERE id = ?
                """,
                targetStatus, operatorId, Timestamp.valueOf(now), reservationId
        );

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("reservationNo", res.get("reservation_no"));
        detail.put("sessionId", res.get("session_id"));
        detail.put("memberId", res.get("member_id"));
        detail.put("beforeAttendanceStatus", beforeStatus);
        detail.put("afterAttendanceStatus", targetStatus);
        auditLogService.record(
                "ADMIN",
                "CORRECT_ATTENDANCE",
                "RESERVATION",
                String.valueOf(reservationId),
                trimmedReason,
                detail
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("reservationId", reservationId);
        result.put("reservationNo", res.get("reservation_no"));
        result.put("beforeAttendanceStatus", beforeStatus);
        result.put("attendanceStatus", targetStatus);
        result.put("reason", trimmedReason);
        result.put("updatedAt", now.toString());
        return result;
    }

    // ==================== 管理端：授课记录异常更正 ====================

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> correctTeachingRecord(Long sessionId, String teachingStatus, String summary, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "更正授课记录必须填写更正原因");
        }
        String targetStatus = (teachingStatus == null || teachingStatus.isBlank())
                ? "COMPLETED"
                : teachingStatus.trim().toUpperCase();
        if (!TEACHING_STATUSES.contains(targetStatus)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "授课状态仅支持 PENDING / COMPLETED");
        }
        if (summary != null && summary.length() > 500) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "授课备注不能超过 500 字");
        }

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                """
                SELECT id, session_type, coach_id, title, session_status, teaching_status
                FROM booking_session WHERE id = ? FOR UPDATE
                """,
                sessionId
        );
        if (rows.isEmpty() || !TEACHING_TYPES.contains(rows.get(0).get("session_type"))) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "授课场次不存在");
        }
        Map<String, Object> session = rows.get(0);
        String currentSessionStatus = (String) session.get("session_status");
        if ("DRAFT".equals(currentSessionStatus) || "CANCELLED".equals(currentSessionStatus)) {
            throw new BusinessException(ErrorCode.CONFLICT, "草稿或已取消的场次不可更正授课记录");
        }

        String beforeTeachingStatus = (String) session.get("teaching_status");
        List<Map<String, Object>> existingRecords = jdbcTemplate.queryForList(
                "SELECT id, summary FROM teaching_record WHERE session_id = ? FOR UPDATE",
                sessionId
        );
        String beforeSummary = existingRecords.isEmpty() ? null : (String) existingRecords.get(0).get("summary");

        AuthUser operator = AuthContext.getOrNull();
        Long operatorId = operator != null ? operator.userId() : null;
        LocalDateTime now = LocalDateTime.now(storeConfigService.getStoreZone());
        Timestamp nowTs = Timestamp.valueOf(now);
        String trimmedReason = reason.trim();
        String finalSummary = summary != null ? (summary.isBlank() ? null : summary.trim()) : beforeSummary;

        if ("COMPLETED".equals(targetStatus)) {
            if (existingRecords.isEmpty()) {
                jdbcTemplate.update(
                        """
                        INSERT INTO teaching_record (session_id, coach_id, teaching_status, summary, recorded_by, recorded_at, updated_by)
                        VALUES (?, ?, 'COMPLETED', ?, ?, ?, ?)
                        """,
                        sessionId, session.get("coach_id"), finalSummary, operatorId, nowTs, operatorId
                );
            } else {
                jdbcTemplate.update(
                        "UPDATE teaching_record SET summary = ?, updated_by = ? WHERE session_id = ?",
                        finalSummary, operatorId, sessionId
                );
            }
            jdbcTemplate.update(
                    "UPDATE booking_session SET teaching_status = 'COMPLETED', session_status = 'FINISHED' WHERE id = ?",
                    sessionId
            );
        } else {
            jdbcTemplate.update("DELETE FROM teaching_record WHERE session_id = ?", sessionId);
            jdbcTemplate.update(
                    "UPDATE booking_session SET teaching_status = 'PENDING', session_status = 'PUBLISHED' WHERE id = ?",
                    sessionId
            );
            finalSummary = null;
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("title", session.get("title"));
        detail.put("beforeTeachingStatus", beforeTeachingStatus);
        detail.put("afterTeachingStatus", targetStatus);
        detail.put("beforeSummary", beforeSummary);
        detail.put("afterSummary", finalSummary);
        auditLogService.record(
                "ADMIN",
                "CORRECT_TEACHING",
                "BOOKING_SESSION",
                String.valueOf(sessionId),
                trimmedReason,
                detail
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sessionId", sessionId);
        result.put("title", session.get("title"));
        result.put("beforeTeachingStatus", beforeTeachingStatus);
        result.put("teachingStatus", targetStatus);
        result.put("sessionStatus", "COMPLETED".equals(targetStatus) ? "FINISHED" : "PUBLISHED");
        result.put("summary", finalSummary);
        result.put("reason", trimmedReason);
        result.put("updatedAt", now.toString());
        return result;
    }

    // ==================== 管理端：门店授课记录查询 ====================

    public Map<String, Object> listTeachingRecords(
            LocalDate date,
            Long coachId,
            String sessionType,
            String teachingStatus,
            int page,
            int size
    ) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        int offset = (safePage - 1) * safeSize;

        StringBuilder where = new StringBuilder(
                " WHERE bs.session_type IN ('GROUP_CLASS', 'PRIVATE_TRAINING') AND bs.session_status IN ('PUBLISHED', 'FINISHED') "
        );
        List<Object> params = new ArrayList<>();
        if (date != null) {
            where.append(" AND DATE(bs.start_time) = ? ");
            params.add(Date.valueOf(date));
        }
        if (coachId != null) {
            where.append(" AND bs.coach_id = ? ");
            params.add(coachId);
        }
        if (sessionType != null && !sessionType.isBlank()) {
            String v = sessionType.trim().toUpperCase();
            if (!TEACHING_TYPES.contains(v)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "授课记录筛选仅支持 GROUP_CLASS / PRIVATE_TRAINING");
            }
            where.append(" AND bs.session_type = ? ");
            params.add(v);
        }
        if (teachingStatus != null && !teachingStatus.isBlank()) {
            String v = teachingStatus.trim().toUpperCase();
            if (!TEACHING_STATUSES.contains(v)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "授课状态仅支持 PENDING / COMPLETED");
            }
            where.append(" AND bs.teaching_status = ? ");
            params.add(v);
        }

        Integer total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM booking_session bs " + where,
                Integer.class,
                params.toArray()
        );

        List<Object> queryParams = new ArrayList<>(params);
        queryParams.add(safeSize);
        queryParams.add(offset);

        List<Map<String, Object>> items = jdbcTemplate.query(
                """
                SELECT bs.id, bs.session_type, bs.title, bs.coach_id, c.name AS coach_name,
                       bs.venue_id, v.name AS venue_name, bs.start_time, bs.end_time,
                       bs.capacity, bs.booked_count, bs.session_status, bs.teaching_status,
                       tr.summary AS teaching_summary, tr.recorded_at AS teaching_recorded_at,
                       (SELECT COUNT(*) FROM reservation r WHERE r.session_id = bs.id AND r.status = 'ACTIVE' AND r.attendance_status = 'ATTENDED') AS attended_count,
                       (SELECT COUNT(*) FROM reservation r WHERE r.session_id = bs.id AND r.status = 'ACTIVE' AND r.attendance_status = 'ABSENT') AS absent_count,
                       (SELECT COUNT(*) FROM reservation r WHERE r.session_id = bs.id AND r.status = 'ACTIVE' AND r.attendance_status = 'UNRECORDED') AS unrecorded_count
                FROM booking_session bs
                LEFT JOIN coach_profile c ON c.id = bs.coach_id
                LEFT JOIN venue v ON v.id = bs.venue_id
                LEFT JOIN teaching_record tr ON tr.session_id = bs.id
                """ + where + " ORDER BY bs.start_time DESC, bs.id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("sessionId", rs.getLong("id"));
                    row.put("sessionType", rs.getString("session_type"));
                    row.put("title", rs.getString("title"));
                    row.put("coachId", rs.getObject("coach_id") != null ? rs.getLong("coach_id") : null);
                    row.put("coachName", rs.getString("coach_name"));
                    row.put("venueId", rs.getObject("venue_id") != null ? rs.getLong("venue_id") : null);
                    row.put("venueName", rs.getString("venue_name"));
                    row.put("startTime", rs.getTimestamp("start_time").toLocalDateTime().toString());
                    row.put("endTime", rs.getTimestamp("end_time").toLocalDateTime().toString());
                    row.put("capacity", rs.getInt("capacity"));
                    row.put("bookedCount", rs.getInt("booked_count"));
                    row.put("attendedCount", rs.getInt("attended_count"));
                    row.put("absentCount", rs.getInt("absent_count"));
                    row.put("unrecordedCount", rs.getInt("unrecorded_count"));
                    row.put("sessionStatus", rs.getString("session_status"));
                    row.put("teachingStatus", rs.getString("teaching_status"));
                    row.put("teachingSummary", rs.getString("teaching_summary"));
                    row.put("teachingRecordedAt", rs.getTimestamp("teaching_recorded_at") != null
                            ? rs.getTimestamp("teaching_recorded_at").toLocalDateTime().toString()
                            : null);
                    return row;
                },
                queryParams.toArray()
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("page", safePage);
        result.put("size", safeSize);
        result.put("total", total != null ? total : 0);
        result.put("items", items);
        return result;
    }
}
