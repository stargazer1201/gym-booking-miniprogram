package com.gymbooking.service;

import com.gymbooking.common.api.ErrorCode;
import com.gymbooking.common.exception.BusinessException;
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
public class CoachTeachingService {

    private static final Set<String> TEACHING_SESSION_TYPES = Set.of("GROUP_CLASS", "PRIVATE_TRAINING");
    private static final Set<String> COACH_ATTENDANCE_STATUSES = Set.of("ATTENDED", "ABSENT");

    private final JdbcTemplate jdbcTemplate;
    private final StoreConfigService storeConfigService;

    public CoachTeachingService(JdbcTemplate jdbcTemplate, StoreConfigService storeConfigService) {
        this.jdbcTemplate = jdbcTemplate;
        this.storeConfigService = storeConfigService;
    }

    // ==================== 教练端：本人课表 ====================

    public List<Map<String, Object>> listMySchedule(
            AuthUser current,
            LocalDate date,
            LocalDate startDate,
            LocalDate endDate,
            String sessionType
    ) {
        Long coachId = requireBoundCoachId(current);
        LocalDateTime now = LocalDateTime.now(storeConfigService.getStoreZone());

        StringBuilder where = new StringBuilder(
                " WHERE bs.coach_id = ? AND bs.session_type IN ('GROUP_CLASS', 'PRIVATE_TRAINING') AND bs.session_status IN ('PUBLISHED', 'FINISHED') "
        );
        List<Object> params = new ArrayList<>();
        params.add(coachId);

        if (date != null) {
            where.append(" AND DATE(bs.start_time) = ? ");
            params.add(Date.valueOf(date));
        } else {
            if (startDate != null) {
                where.append(" AND DATE(bs.start_time) >= ? ");
                params.add(Date.valueOf(startDate));
            }
            if (endDate != null) {
                where.append(" AND DATE(bs.start_time) <= ? ");
                params.add(Date.valueOf(endDate));
            }
        }
        if (sessionType != null && !sessionType.isBlank()) {
            String normalized = sessionType.trim().toUpperCase();
            if (!TEACHING_SESSION_TYPES.contains(normalized)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "课表筛选仅支持 GROUP_CLASS / PRIVATE_TRAINING");
            }
            where.append(" AND bs.session_type = ? ");
            params.add(normalized);
        }

        return jdbcTemplate.query(
                """
                SELECT bs.id, bs.session_type, bs.title, bs.venue_id, v.name AS venue_name,
                       bs.start_time, bs.end_time, bs.capacity, bs.booked_count,
                       bs.session_status, bs.teaching_status,
                       tr.summary AS teaching_summary, tr.recorded_at AS teaching_recorded_at,
                       (SELECT COUNT(*) FROM reservation r WHERE r.session_id = bs.id AND r.status = 'ACTIVE' AND r.attendance_status = 'ATTENDED') AS attended_count,
                       (SELECT COUNT(*) FROM reservation r WHERE r.session_id = bs.id AND r.status = 'ACTIVE' AND r.attendance_status = 'ABSENT') AS absent_count,
                       (SELECT COUNT(*) FROM reservation r WHERE r.session_id = bs.id AND r.status = 'ACTIVE' AND r.attendance_status = 'UNRECORDED') AS unrecorded_count
                FROM booking_session bs
                LEFT JOIN venue v ON v.id = bs.venue_id
                LEFT JOIN teaching_record tr ON tr.session_id = bs.id
                """ + where + " ORDER BY bs.start_time ASC, bs.id ASC",
                (rs, rowNum) -> mapCoachSessionRow(rs, now),
                params.toArray()
        );
    }

    // ==================== 教练端：受限学员名单（隐私最小化） ====================

    public Map<String, Object> getSessionMembers(AuthUser current, Long sessionId) {
        Long coachId = requireBoundCoachId(current);
        LocalDateTime now = LocalDateTime.now(storeConfigService.getStoreZone());

        List<Map<String, Object>> sessions = jdbcTemplate.query(
                """
                SELECT bs.id, bs.coach_id, bs.session_type, bs.title, bs.venue_id, v.name AS venue_name,
                       bs.start_time, bs.end_time, bs.capacity, bs.booked_count,
                       bs.session_status, bs.teaching_status,
                       tr.summary AS teaching_summary, tr.recorded_at AS teaching_recorded_at,
                       (SELECT COUNT(*) FROM reservation r WHERE r.session_id = bs.id AND r.status = 'ACTIVE' AND r.attendance_status = 'ATTENDED') AS attended_count,
                       (SELECT COUNT(*) FROM reservation r WHERE r.session_id = bs.id AND r.status = 'ACTIVE' AND r.attendance_status = 'ABSENT') AS absent_count,
                       (SELECT COUNT(*) FROM reservation r WHERE r.session_id = bs.id AND r.status = 'ACTIVE' AND r.attendance_status = 'UNRECORDED') AS unrecorded_count
                FROM booking_session bs
                LEFT JOIN venue v ON v.id = bs.venue_id
                LEFT JOIN teaching_record tr ON tr.session_id = bs.id
                WHERE bs.id = ? AND bs.session_type IN ('GROUP_CLASS', 'PRIVATE_TRAINING')
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = mapCoachSessionRow(rs, now);
                    row.put("coachId", rs.getObject("coach_id") != null ? rs.getLong("coach_id") : null);
                    return row;
                },
                sessionId
        );
        if (sessions.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "授课场次不存在");
        }
        Map<String, Object> session = sessions.get(0);
        if (!coachId.equals(session.get("coachId"))) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权查看其他教练负责场次的学员名单");
        }
        session.remove("coachId");

        // 隐私最小化：仅返回授课必需的姓名、编号、预约号与到课状态，不返回手机号、openid、会员有效期等
        List<Map<String, Object>> members = jdbcTemplate.query(
                """
                SELECT r.id AS reservation_id, r.reservation_no, m.member_no, m.name AS member_name,
                       r.attendance_status, r.attendance_updated_at, r.member_remark
                FROM reservation r
                INNER JOIN member_profile m ON m.id = r.member_id
                WHERE r.session_id = ? AND r.status = 'ACTIVE'
                ORDER BY r.id ASC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("reservationId", rs.getLong("reservation_id"));
                    m.put("reservationNo", rs.getString("reservation_no"));
                    m.put("memberNo", rs.getString("member_no"));
                    m.put("memberName", rs.getString("member_name"));
                    m.put("attendanceStatus", rs.getString("attendance_status"));
                    m.put("attendanceUpdatedAt", rs.getTimestamp("attendance_updated_at") != null
                            ? rs.getTimestamp("attendance_updated_at").toLocalDateTime().toString()
                            : null);
                    m.put("memberRemark", rs.getString("member_remark"));
                    return m;
                },
                sessionId
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("session", session);
        result.put("members", members);
        return result;
    }

    // ==================== 教练端：逐名到课登记 ====================

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> markAttendance(AuthUser current, Long reservationId, String attendanceStatus) {
        Long coachId = requireBoundCoachId(current);
        String targetStatus = attendanceStatus == null ? "" : attendanceStatus.trim().toUpperCase();
        if (!COACH_ATTENDANCE_STATUSES.contains(targetStatus)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "到课状态仅支持 ATTENDED（已到课）或 ABSENT（缺席）");
        }

        List<Map<String, Object>> rows = jdbcTemplate.query(
                """
                SELECT r.id, r.reservation_no, r.session_id, r.reservation_type, r.status AS reservation_status,
                       bs.coach_id, bs.session_status, bs.start_time, bs.end_time,
                       m.member_no, m.name AS member_name
                FROM reservation r
                INNER JOIN booking_session bs ON bs.id = r.session_id
                INNER JOIN member_profile m ON m.id = r.member_id
                WHERE r.id = ?
                FOR UPDATE
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("reservationNo", rs.getString("reservation_no"));
                    row.put("sessionId", rs.getLong("session_id"));
                    row.put("reservationType", rs.getString("reservation_type"));
                    row.put("reservationStatus", rs.getString("reservation_status"));
                    row.put("coachId", rs.getObject("coach_id") != null ? rs.getLong("coach_id") : null);
                    row.put("sessionStatus", rs.getString("session_status"));
                    row.put("startTime", rs.getTimestamp("start_time").toLocalDateTime());
                    row.put("memberNo", rs.getString("member_no"));
                    row.put("memberName", rs.getString("member_name"));
                    return row;
                },
                reservationId
        );
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "预约记录不存在");
        }
        Map<String, Object> target = rows.get(0);
        String resType = (String) target.get("reservationType");
        if (!TEACHING_SESSION_TYPES.contains(resType)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "场地自主训练无需教练登记到课");
        }
        if (!coachId.equals(target.get("coachId"))) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权登记其他教练负责课程的学员到课状态");
        }
        if (!"ACTIVE".equals(target.get("reservationStatus"))
                || (!"PUBLISHED".equals(target.get("sessionStatus")) && !"FINISHED".equals(target.get("sessionStatus")))) {
            throw new BusinessException(ErrorCode.CONFLICT, "预约或场次已取消/未发布，不可登记到课");
        }

        LocalDateTime now = LocalDateTime.now(storeConfigService.getStoreZone());
        LocalDateTime startTime = (LocalDateTime) target.get("startTime");
        if (now.isBefore(startTime)) {
            throw new BusinessException(ErrorCode.CONFLICT, "课程尚未开始，暂不可登记到课状态");
        }

        jdbcTemplate.update(
                """
                UPDATE reservation
                SET attendance_status = ?, attendance_updated_by = ?, attendance_updated_at = ?
                WHERE id = ?
                """,
                targetStatus, current.userId(), Timestamp.valueOf(now), reservationId
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("reservationId", reservationId);
        result.put("reservationNo", target.get("reservationNo"));
        result.put("sessionId", target.get("sessionId"));
        result.put("memberNo", target.get("memberNo"));
        result.put("memberName", target.get("memberName"));
        result.put("attendanceStatus", targetStatus);
        result.put("attendanceUpdatedAt", now.toString());
        return result;
    }

    // ==================== 教练端：授课完成登记 ====================

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> completeTeaching(AuthUser current, Long sessionId, String summary) {
        Long coachId = requireBoundCoachId(current);
        if (summary != null && summary.length() > 500) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "授课备注不能超过 500 字");
        }

        List<Map<String, Object>> rows = jdbcTemplate.query(
                """
                SELECT id, session_type, coach_id, title, start_time, end_time, session_status, teaching_status
                FROM booking_session
                WHERE id = ?
                FOR UPDATE
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("sessionType", rs.getString("session_type"));
                    row.put("coachId", rs.getObject("coach_id") != null ? rs.getLong("coach_id") : null);
                    row.put("title", rs.getString("title"));
                    row.put("startTime", rs.getTimestamp("start_time").toLocalDateTime());
                    row.put("endTime", rs.getTimestamp("end_time").toLocalDateTime());
                    row.put("sessionStatus", rs.getString("session_status"));
                    row.put("teachingStatus", rs.getString("teaching_status"));
                    return row;
                },
                sessionId
        );
        if (rows.isEmpty() || !TEACHING_SESSION_TYPES.contains(rows.get(0).get("sessionType"))) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "授课场次不存在");
        }
        Map<String, Object> session = rows.get(0);
        if (!coachId.equals(session.get("coachId"))) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "仅负责本场次的教练可登记授课完成");
        }
        String sessionStatus = (String) session.get("sessionStatus");
        String teachingStatus = (String) session.get("teachingStatus");
        if ("CANCELLED".equals(sessionStatus) || "DRAFT".equals(sessionStatus)) {
            throw new BusinessException(ErrorCode.CONFLICT, "草稿或已取消的场次不可登记授课完成");
        }
        if ("COMPLETED".equals(teachingStatus)) {
            throw new BusinessException(ErrorCode.CONFLICT, "该场次已完成授课登记，请勿重复提交");
        }

        LocalDateTime now = LocalDateTime.now(storeConfigService.getStoreZone());
        LocalDateTime endTime = (LocalDateTime) session.get("endTime");
        if (now.isBefore(endTime)) {
            throw new BusinessException(ErrorCode.CONFLICT, "课程尚未结束，不可提前登记授课完成");
        }

        String trimmedSummary = (summary != null && !summary.isBlank()) ? summary.trim() : null;
        Timestamp nowTs = Timestamp.valueOf(now);

        jdbcTemplate.update(
                """
                INSERT INTO teaching_record (session_id, coach_id, teaching_status, summary, recorded_by, recorded_at)
                VALUES (?, ?, 'COMPLETED', ?, ?, ?)
                """,
                sessionId, coachId, trimmedSummary, current.userId(), nowTs
        );
        jdbcTemplate.update(
                "UPDATE booking_session SET teaching_status = 'COMPLETED', session_status = 'FINISHED' WHERE id = ?",
                sessionId
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sessionId", sessionId);
        result.put("title", session.get("title"));
        result.put("sessionStatus", "FINISHED");
        result.put("teachingStatus", "COMPLETED");
        result.put("summary", trimmedSummary);
        result.put("recordedAt", now.toString());
        return result;
    }

    // ==================== 教练端：历史授课查询 ====================

    public Map<String, Object> listMyHistory(
            AuthUser current,
            LocalDate startDate,
            LocalDate endDate,
            String sessionType,
            int page,
            int size
    ) {
        Long coachId = requireBoundCoachId(current);
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        int offset = (safePage - 1) * safeSize;
        LocalDateTime now = LocalDateTime.now(storeConfigService.getStoreZone());

        StringBuilder where = new StringBuilder(
                """
                WHERE bs.coach_id = ? AND bs.session_type IN ('GROUP_CLASS', 'PRIVATE_TRAINING')
                  AND (bs.teaching_status = 'COMPLETED' OR bs.session_status = 'FINISHED'
                       OR (bs.session_status = 'PUBLISHED' AND bs.end_time <= ?))
                """
        );
        List<Object> params = new ArrayList<>();
        params.add(coachId);
        params.add(Timestamp.valueOf(now));

        if (startDate != null) {
            where.append(" AND DATE(bs.start_time) >= ? ");
            params.add(Date.valueOf(startDate));
        }
        if (endDate != null) {
            where.append(" AND DATE(bs.start_time) <= ? ");
            params.add(Date.valueOf(endDate));
        }
        if (sessionType != null && !sessionType.isBlank()) {
            String normalized = sessionType.trim().toUpperCase();
            if (!TEACHING_SESSION_TYPES.contains(normalized)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "历史授课筛选仅支持 GROUP_CLASS / PRIVATE_TRAINING");
            }
            where.append(" AND bs.session_type = ? ");
            params.add(normalized);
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
                SELECT bs.id, bs.session_type, bs.title, bs.venue_id, v.name AS venue_name,
                       bs.start_time, bs.end_time, bs.capacity, bs.booked_count,
                       bs.session_status, bs.teaching_status,
                       tr.summary AS teaching_summary, tr.recorded_at AS teaching_recorded_at,
                       (SELECT COUNT(*) FROM reservation r WHERE r.session_id = bs.id AND r.status = 'ACTIVE' AND r.attendance_status = 'ATTENDED') AS attended_count,
                       (SELECT COUNT(*) FROM reservation r WHERE r.session_id = bs.id AND r.status = 'ACTIVE' AND r.attendance_status = 'ABSENT') AS absent_count,
                       (SELECT COUNT(*) FROM reservation r WHERE r.session_id = bs.id AND r.status = 'ACTIVE' AND r.attendance_status = 'UNRECORDED') AS unrecorded_count
                FROM booking_session bs
                LEFT JOIN venue v ON v.id = bs.venue_id
                LEFT JOIN teaching_record tr ON tr.session_id = bs.id
                """ + where + " ORDER BY bs.start_time DESC, bs.id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapCoachSessionRow(rs, now),
                queryParams.toArray()
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("page", safePage);
        result.put("size", safeSize);
        result.put("total", total != null ? total : 0);
        result.put("items", items);
        return result;
    }

    // ==================== 会员端：本人授课与到课记录 ====================

    public Map<String, Object> listMemberTrainingRecords(
            AuthUser current,
            String reservationType,
            int page,
            int size
    ) {
        if (current == null || !current.hasRole("MEMBER") || current.memberProfileId() == null) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "仅已绑定会员档案的账号可查看本人授课记录");
        }
        Long memberId = current.memberProfileId();
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        int offset = (safePage - 1) * safeSize;

        // 仅查询授课类预约（场地自主训练不生成授课记录），严格按本人 memberId 隔离（团课仅见本人）
        StringBuilder where = new StringBuilder(
                " WHERE r.member_id = ? AND r.status = 'ACTIVE' AND r.reservation_type IN ('PRIVATE_TRAINING', 'GROUP_CLASS') "
        );
        List<Object> params = new ArrayList<>();
        params.add(memberId);

        if (reservationType != null && !reservationType.isBlank()) {
            String normalized = reservationType.trim().toUpperCase();
            if (!TEACHING_SESSION_TYPES.contains(normalized)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "授课记录筛选仅支持 PRIVATE_TRAINING / GROUP_CLASS");
            }
            where.append(" AND r.reservation_type = ? ");
            params.add(normalized);
        }

        Integer total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM reservation r" + where,
                Integer.class,
                params.toArray()
        );

        List<Object> queryParams = new ArrayList<>(params);
        queryParams.add(safeSize);
        queryParams.add(offset);

        List<Map<String, Object>> items = jdbcTemplate.query(
                """
                SELECT r.id AS reservation_id, r.reservation_no, r.session_id, r.reservation_type,
                       r.start_time, r.end_time, r.attendance_status, r.attendance_updated_at,
                       bs.title, bs.session_status, bs.teaching_status,
                       bs.coach_id, c.name AS coach_name,
                       bs.venue_id, v.name AS venue_name,
                       tr.summary AS teaching_summary, tr.recorded_at AS teaching_recorded_at
                FROM reservation r
                INNER JOIN booking_session bs ON bs.id = r.session_id
                LEFT JOIN coach_profile c ON c.id = bs.coach_id
                LEFT JOIN venue v ON v.id = bs.venue_id
                LEFT JOIN teaching_record tr ON tr.session_id = bs.id
                """ + where + " ORDER BY r.start_time DESC, r.id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("reservationId", rs.getLong("reservation_id"));
                    row.put("reservationNo", rs.getString("reservation_no"));
                    row.put("sessionId", rs.getLong("session_id"));
                    row.put("reservationType", rs.getString("reservation_type"));
                    row.put("title", rs.getString("title"));
                    row.put("coachId", rs.getObject("coach_id") != null ? rs.getLong("coach_id") : null);
                    row.put("coachName", rs.getString("coach_name"));
                    row.put("venueId", rs.getObject("venue_id") != null ? rs.getLong("venue_id") : null);
                    row.put("venueName", rs.getString("venue_name"));
                    row.put("startTime", rs.getTimestamp("start_time").toLocalDateTime().toString());
                    row.put("endTime", rs.getTimestamp("end_time").toLocalDateTime().toString());
                    row.put("attendanceStatus", rs.getString("attendance_status"));
                    row.put("attendanceUpdatedAt", rs.getTimestamp("attendance_updated_at") != null
                            ? rs.getTimestamp("attendance_updated_at").toLocalDateTime().toString()
                            : null);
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

    private Map<String, Object> mapCoachSessionRow(java.sql.ResultSet rs, LocalDateTime now) throws java.sql.SQLException {
        LocalDateTime start = rs.getTimestamp("start_time").toLocalDateTime();
        LocalDateTime end = rs.getTimestamp("end_time").toLocalDateTime();
        String sessionStatus = rs.getString("session_status");
        String teachingStatus = rs.getString("teaching_status");
        boolean activeSession = "PUBLISHED".equals(sessionStatus) || "FINISHED".equals(sessionStatus);

        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", rs.getLong("id"));
        row.put("sessionType", rs.getString("session_type"));
        row.put("title", rs.getString("title"));
        row.put("venueId", rs.getObject("venue_id") != null ? rs.getLong("venue_id") : null);
        row.put("venueName", rs.getString("venue_name"));
        row.put("startTime", start.toString());
        row.put("endTime", end.toString());
        row.put("capacity", rs.getInt("capacity"));
        row.put("bookedCount", rs.getInt("booked_count"));
        row.put("sessionStatus", sessionStatus);
        row.put("teachingStatus", teachingStatus);
        row.put("attendedCount", rs.getInt("attended_count"));
        row.put("absentCount", rs.getInt("absent_count"));
        row.put("unrecordedCount", rs.getInt("unrecorded_count"));
        row.put("canRecordAttendance", activeSession && !now.isBefore(start));
        row.put("canCompleteTeaching", activeSession && !"COMPLETED".equals(teachingStatus) && !now.isBefore(end));
        row.put("teachingSummary", rs.getString("teaching_summary"));
        row.put("teachingRecordedAt", rs.getTimestamp("teaching_recorded_at") != null
                ? rs.getTimestamp("teaching_recorded_at").toLocalDateTime().toString()
                : null);
        return row;
    }

    private Long requireBoundCoachId(AuthUser current) {
        if (current == null || !current.hasRole("COACH") || current.coachProfileId() == null) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "仅已绑定教练档案的账号可执行该操作");
        }
        return current.coachProfileId();
    }
}
