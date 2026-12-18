package com.gymbooking.service;

import com.gymbooking.common.api.ErrorCode;
import com.gymbooking.common.exception.BusinessException;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class PublicCatalogService {

    private final JdbcTemplate jdbcTemplate;
    private final StoreConfigService storeConfigService;

    public PublicCatalogService(JdbcTemplate jdbcTemplate, StoreConfigService storeConfigService) {
        this.jdbcTemplate = jdbcTemplate;
        this.storeConfigService = storeConfigService;
    }

    public List<Map<String, Object>> listPublicVenues(String venueType) {
        StringBuilder where = new StringBuilder(" WHERE status = 'ENABLED' ");
        List<Object> params = new ArrayList<>();
        if (venueType != null && !venueType.isBlank()) {
            where.append(" AND venue_type = ? ");
            params.add(venueType.trim().toUpperCase());
        }
        return jdbcTemplate.query(
                "SELECT id, venue_code, name, venue_type, description, capacity, status FROM venue" + where + " ORDER BY id ASC",
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("venueCode", rs.getString("venue_code"));
                    row.put("name", rs.getString("name"));
                    row.put("venueType", rs.getString("venue_type"));
                    row.put("description", rs.getString("description"));
                    row.put("capacity", rs.getInt("capacity"));
                    row.put("status", rs.getString("status"));
                    return row;
                },
                params.toArray()
        );
    }

    public Map<String, Object> getVenueSlots(Long venueId, LocalDate date) {
        Map<String, Object> venue = findPublicVenue(venueId);
        LocalDateTime now = LocalDateTime.now(storeConfigService.getStoreZone());
        LocalDate targetDate = date != null ? date : now.toLocalDate();
        int stepMinutes = storeConfigService.getSlotDurationMinutes();
        int maxAdvanceDays = storeConfigService.getMaxAdvanceDays();
        int bookingCutoff = storeConfigService.getBookingCutoffMinutes();

        List<TimeRange> openRanges = jdbcTemplate.query(
                """
                SELECT start_time, end_time FROM venue_open_slot
                WHERE venue_id = ? AND slot_date = ? AND status = 'ENABLED'
                ORDER BY start_time ASC
                """,
                (rs, rowNum) -> new TimeRange(
                        rs.getTimestamp("start_time").toLocalDateTime(),
                        rs.getTimestamp("end_time").toLocalDateTime()
                ),
                venueId, Date.valueOf(targetDate)
        );

        List<TimeRange> occupancies = queryActiveOccupancies("VENUE", venueId, targetDate);
        boolean venueEnabled = "ENABLED".equals(venue.get("status"));
        List<Map<String, Object>> slots = new ArrayList<>();

        for (TimeRange range : openRanges) {
            LocalDateTime cursor = range.start();
            while (!cursor.plusMinutes(stepMinutes).isAfter(range.end())) {
                LocalDateTime slotEnd = cursor.plusMinutes(stepMinutes);
                boolean occupied = overlapsAny(cursor, slotEnd, occupancies);
                String reason = evaluateSlotReason(venueEnabled, "场地已停用", occupied, targetDate, cursor, now, maxAdvanceDays, bookingCutoff);

                Map<String, Object> slot = new LinkedHashMap<>();
                slot.put("startTime", cursor.toString());
                slot.put("endTime", slotEnd.toString());
                slot.put("occupied", occupied);
                slot.put("available", reason == null);
                slot.put("unavailableReason", reason);
                slots.add(slot);
                cursor = slotEnd;
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("venue", venue);
        result.put("slotDate", targetDate.toString());
        result.put("slotDurationMinutes", stepMinutes);
        result.put("slots", slots);
        return result;
    }

    public List<Map<String, Object>> listPublicCoaches(String keyword) {
        StringBuilder where = new StringBuilder(" WHERE status = 'ENABLED' ");
        List<Object> params = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim() + "%";
            where.append(" AND (name LIKE ? OR specialty LIKE ?) ");
            params.add(like);
            params.add(like);
        }
        return jdbcTemplate.query(
                "SELECT id, coach_no, name, specialty, bio, avatar_url, status FROM coach_profile" + where + " ORDER BY id ASC",
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("coachNo", rs.getString("coach_no"));
                    row.put("name", rs.getString("name"));
                    row.put("specialty", rs.getString("specialty"));
                    row.put("bio", rs.getString("bio"));
                    row.put("avatarUrl", rs.getString("avatar_url"));
                    row.put("status", rs.getString("status"));
                    return row;
                },
                params.toArray()
        );
    }

    public Map<String, Object> getCoachSlots(Long coachId, LocalDate date) {
        Map<String, Object> coach = findPublicCoach(coachId);
        LocalDateTime now = LocalDateTime.now(storeConfigService.getStoreZone());
        LocalDate targetDate = date != null ? date : now.toLocalDate();
        int stepMinutes = storeConfigService.getSlotDurationMinutes();
        int maxAdvanceDays = storeConfigService.getMaxAdvanceDays();
        int bookingCutoff = storeConfigService.getBookingCutoffMinutes();

        List<CoachSlotRange> availRanges = jdbcTemplate.query(
                """
                SELECT s.start_time, s.end_time, s.venue_id, v.name AS venue_name, v.status AS venue_status
                FROM coach_available_slot s
                LEFT JOIN venue v ON v.id = s.venue_id
                WHERE s.coach_id = ? AND s.slot_date = ? AND s.status = 'ENABLED'
                ORDER BY s.start_time ASC
                """,
                (rs, rowNum) -> new CoachSlotRange(
                        rs.getTimestamp("start_time").toLocalDateTime(),
                        rs.getTimestamp("end_time").toLocalDateTime(),
                        rs.getObject("venue_id") != null ? rs.getLong("venue_id") : null,
                        rs.getString("venue_name"),
                        rs.getString("venue_status")
                ),
                coachId, Date.valueOf(targetDate)
        );

        List<TimeRange> coachOccupancies = queryActiveOccupancies("COACH", coachId, targetDate);
        Map<Long, List<TimeRange>> venueOccCache = new LinkedHashMap<>();
        boolean coachEnabled = "ENABLED".equals(coach.get("status"));
        List<Map<String, Object>> slots = new ArrayList<>();

        for (CoachSlotRange range : availRanges) {
            List<TimeRange> venueOccupancies = List.of();
            if (range.venueId() != null) {
                venueOccupancies = venueOccCache.computeIfAbsent(
                        range.venueId(), vid -> queryActiveOccupancies("VENUE", vid, targetDate)
                );
            }
            LocalDateTime cursor = range.start();
            while (!cursor.plusMinutes(stepMinutes).isAfter(range.end())) {
                LocalDateTime slotEnd = cursor.plusMinutes(stepMinutes);
                boolean coachOccupied = overlapsAny(cursor, slotEnd, coachOccupancies);
                boolean venueOccupied = range.venueId() != null && overlapsAny(cursor, slotEnd, venueOccupancies);
                boolean occupied = coachOccupied || venueOccupied;

                String reason;
                if (!coachEnabled) {
                    reason = "教练已停用";
                } else if (range.venueId() != null && !"ENABLED".equals(range.venueStatus())) {
                    reason = "关联场地已停用";
                } else {
                    reason = evaluateSlotReason(true, null, occupied, targetDate, cursor, now, maxAdvanceDays, bookingCutoff);
                }

                Map<String, Object> slot = new LinkedHashMap<>();
                slot.put("startTime", cursor.toString());
                slot.put("endTime", slotEnd.toString());
                slot.put("venueId", range.venueId());
                slot.put("venueName", range.venueName());
                slot.put("occupied", occupied);
                slot.put("available", reason == null);
                slot.put("unavailableReason", reason);
                slots.add(slot);
                cursor = slotEnd;
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("coach", coach);
        result.put("slotDate", targetDate.toString());
        result.put("slotDurationMinutes", stepMinutes);
        result.put("slots", slots);
        return result;
    }

    public List<Map<String, Object>> listPublishedGroupClasses(LocalDate date, String categoryCode, Long coachId) {
        LocalDateTime now = LocalDateTime.now(storeConfigService.getStoreZone());
        int maxAdvanceDays = storeConfigService.getMaxAdvanceDays();
        int bookingCutoff = storeConfigService.getBookingCutoffMinutes();

        StringBuilder where = new StringBuilder(" WHERE bs.session_type = 'GROUP_CLASS' AND bs.session_status = 'PUBLISHED' ");
        List<Object> params = new ArrayList<>();
        if (date != null) {
            where.append(" AND DATE(bs.start_time) = ? ");
            params.add(Date.valueOf(date));
        }
        if (categoryCode != null && !categoryCode.isBlank()) {
            where.append(" AND ct.category_code = ? ");
            params.add(categoryCode.trim().toUpperCase());
        }
        if (coachId != null) {
            where.append(" AND bs.coach_id = ? ");
            params.add(coachId);
        }

        return jdbcTemplate.query(
                """
                SELECT bs.id, bs.course_template_id, ct.category_code, ct.description AS course_description,
                       bs.title, bs.coach_id, c.name AS coach_name, c.specialty AS coach_specialty, c.status AS coach_status,
                       bs.venue_id, v.name AS venue_name, v.status AS venue_status,
                       bs.start_time, bs.end_time, bs.capacity, bs.booked_count,
                       bs.session_status, bs.teaching_status
                FROM booking_session bs
                LEFT JOIN course_template ct ON ct.id = bs.course_template_id
                LEFT JOIN coach_profile c ON c.id = bs.coach_id
                LEFT JOIN venue v ON v.id = bs.venue_id
                """ + where + " ORDER BY bs.start_time ASC, bs.id ASC",
                (rs, rowNum) -> mapPublishedClassRow(rs, now, maxAdvanceDays, bookingCutoff),
                params.toArray()
        );
    }

    public Map<String, Object> getPublishedGroupClassDetail(Long sessionId) {
        LocalDateTime now = LocalDateTime.now(storeConfigService.getStoreZone());
        int maxAdvanceDays = storeConfigService.getMaxAdvanceDays();
        int bookingCutoff = storeConfigService.getBookingCutoffMinutes();
        int cancelCutoff = storeConfigService.getCancelCutoffMinutes();

        List<Map<String, Object>> list = jdbcTemplate.query(
                """
                SELECT bs.id, bs.course_template_id, ct.category_code, ct.description AS course_description,
                       bs.title, bs.coach_id, c.name AS coach_name, c.specialty AS coach_specialty, c.status AS coach_status,
                       bs.venue_id, v.name AS venue_name, v.status AS venue_status,
                       bs.start_time, bs.end_time, bs.capacity, bs.booked_count,
                       bs.session_status, bs.teaching_status
                FROM booking_session bs
                LEFT JOIN course_template ct ON ct.id = bs.course_template_id
                LEFT JOIN coach_profile c ON c.id = bs.coach_id
                LEFT JOIN venue v ON v.id = bs.venue_id
                WHERE bs.id = ? AND bs.session_type = 'GROUP_CLASS' AND bs.session_status = 'PUBLISHED'
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = mapPublishedClassRow(rs, now, maxAdvanceDays, bookingCutoff);
                    LocalDateTime start = rs.getTimestamp("start_time").toLocalDateTime();
                    row.put("bookingCutoffMinutes", bookingCutoff);
                    row.put("cancelCutoffMinutes", cancelCutoff);
                    row.put("cancelDeadline", start.minusMinutes(cancelCutoff).toString());
                    return row;
                },
                sessionId
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "已发布的团课场次不存在");
        }
        return list.get(0);
    }

    private Map<String, Object> mapPublishedClassRow(
            java.sql.ResultSet rs,
            LocalDateTime now,
            int maxAdvanceDays,
            int bookingCutoff
    ) throws java.sql.SQLException {
        int capacity = rs.getInt("capacity");
        int bookedCount = rs.getInt("booked_count");
        int remaining = Math.max(0, capacity - bookedCount);
        LocalDateTime start = rs.getTimestamp("start_time").toLocalDateTime();
        LocalDateTime end = rs.getTimestamp("end_time").toLocalDateTime();

        String reason = null;
        if (!"ENABLED".equals(rs.getString("coach_status"))) {
            reason = "授课教练已停用";
        } else if (!"ENABLED".equals(rs.getString("venue_status"))) {
            reason = "授课场地已停用";
        } else if (remaining <= 0) {
            reason = "课程名额已满";
        } else {
            reason = evaluateSlotReason(true, null, false, start.toLocalDate(), start, now, maxAdvanceDays, bookingCutoff);
        }

        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", rs.getLong("id"));
        row.put("courseTemplateId", rs.getObject("course_template_id") != null ? rs.getLong("course_template_id") : null);
        row.put("categoryCode", rs.getString("category_code"));
        row.put("description", rs.getString("course_description"));
        row.put("title", rs.getString("title"));
        row.put("coachId", rs.getObject("coach_id") != null ? rs.getLong("coach_id") : null);
        row.put("coachName", rs.getString("coach_name"));
        row.put("coachSpecialty", rs.getString("coach_specialty"));
        row.put("venueId", rs.getObject("venue_id") != null ? rs.getLong("venue_id") : null);
        row.put("venueName", rs.getString("venue_name"));
        row.put("startTime", start.toString());
        row.put("endTime", end.toString());
        row.put("capacity", capacity);
        row.put("bookedCount", bookedCount);
        row.put("remainingSeats", remaining);
        row.put("full", remaining == 0);
        row.put("sessionStatus", rs.getString("session_status"));
        row.put("teachingStatus", rs.getString("teaching_status"));
        row.put("bookable", reason == null);
        row.put("unavailableReason", reason);
        return row;
    }

    private Map<String, Object> findPublicVenue(Long venueId) {
        List<Map<String, Object>> list = jdbcTemplate.query(
                "SELECT id, venue_code, name, venue_type, description, capacity, status FROM venue WHERE id = ?",
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("venueCode", rs.getString("venue_code"));
                    row.put("name", rs.getString("name"));
                    row.put("venueType", rs.getString("venue_type"));
                    row.put("description", rs.getString("description"));
                    row.put("capacity", rs.getInt("capacity"));
                    row.put("status", rs.getString("status"));
                    return row;
                },
                venueId
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "场地不存在");
        }
        return list.get(0);
    }

    private Map<String, Object> findPublicCoach(Long coachId) {
        List<Map<String, Object>> list = jdbcTemplate.query(
                "SELECT id, coach_no, name, specialty, bio, avatar_url, status FROM coach_profile WHERE id = ?",
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("coachNo", rs.getString("coach_no"));
                    row.put("name", rs.getString("name"));
                    row.put("specialty", rs.getString("specialty"));
                    row.put("bio", rs.getString("bio"));
                    row.put("avatarUrl", rs.getString("avatar_url"));
                    row.put("status", rs.getString("status"));
                    return row;
                },
                coachId
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "教练不存在");
        }
        return list.get(0);
    }

    private List<TimeRange> queryActiveOccupancies(String resourceType, Long resourceId, LocalDate date) {
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime dayEnd = date.plusDays(1).atStartOfDay();
        return jdbcTemplate.query(
                """
                SELECT start_time, end_time FROM resource_occupancy
                WHERE resource_type = ? AND resource_id = ? AND status = 'ACTIVE'
                  AND start_time < ? AND end_time > ?
                """,
                (rs, rowNum) -> new TimeRange(
                        rs.getTimestamp("start_time").toLocalDateTime(),
                        rs.getTimestamp("end_time").toLocalDateTime()
                ),
                resourceType, resourceId, Timestamp.valueOf(dayEnd), Timestamp.valueOf(dayStart)
        );
    }

    private boolean overlapsAny(LocalDateTime start, LocalDateTime end, List<TimeRange> ranges) {
        for (TimeRange r : ranges) {
            if (r.start().isBefore(end) && r.end().isAfter(start)) {
                return true;
            }
        }
        return false;
    }

    private String evaluateSlotReason(
            boolean resourceEnabled,
            String disabledReason,
            boolean occupied,
            LocalDate slotDate,
            LocalDateTime slotStart,
            LocalDateTime now,
            int maxAdvanceDays,
            int bookingCutoff
    ) {
        if (!resourceEnabled) {
            return disabledReason;
        }
        if (occupied) {
            return "该时段已被占用";
        }
        LocalDate today = now.toLocalDate();
        if (slotDate.isBefore(today)) {
            return "日期已过期";
        }
        if (slotDate.isAfter(today.plusDays(maxAdvanceDays))) {
            return "超出最多提前 " + maxAdvanceDays + " 天预约范围";
        }
        if (now.plusMinutes(bookingCutoff).isAfter(slotStart)) {
            return "已过停止报名截止时间";
        }
        return null;
    }

    private record TimeRange(LocalDateTime start, LocalDateTime end) {
    }

    private record CoachSlotRange(
            LocalDateTime start,
            LocalDateTime end,
            Long venueId,
            String venueName,
            String venueStatus
    ) {
    }
}
