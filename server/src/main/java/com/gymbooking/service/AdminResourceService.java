package com.gymbooking.service;

import com.gymbooking.common.api.ErrorCode;
import com.gymbooking.common.exception.BusinessException;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminResourceService {

    private static final Set<String> MANAGED_MEMBER_STATUSES = Set.of("ACTIVE", "FROZEN", "DISABLED");
    private static final Set<String> RESOURCE_STATUSES = Set.of("ENABLED", "DISABLED");
    private static final DateTimeFormatter NO_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final JdbcTemplate jdbcTemplate;
    private final DictService dictService;
    private final StoreConfigService storeConfigService;
    private final AuditLogService auditLogService;

    public AdminResourceService(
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

    // ==================== 会员档案管理 ====================

    public Map<String, Object> listMembers(String keyword, String status, int page, int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        int offset = (safePage - 1) * safeSize;
        LocalDate today = todayStoreDate();

        StringBuilder where = new StringBuilder(" WHERE 1=1 ");
        List<Object> params = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim() + "%";
            where.append(" AND (m.member_no LIKE ? OR m.name LIKE ? OR m.phone LIKE ?) ");
            params.add(like);
            params.add(like);
            params.add(like);
        }
        if (status != null && !status.isBlank()) {
            String st = status.trim().toUpperCase();
            switch (st) {
                case "ACTIVE" -> {
                    where.append(" AND m.status = 'ACTIVE' AND m.valid_until >= ? ");
                    params.add(Date.valueOf(today));
                }
                case "EXPIRED" -> {
                    where.append(" AND m.status = 'ACTIVE' AND m.valid_until < ? ");
                    params.add(Date.valueOf(today));
                }
                case "FROZEN", "DISABLED" -> {
                    where.append(" AND m.status = ? ");
                    params.add(st);
                }
                default -> throw new BusinessException(ErrorCode.BAD_REQUEST, "无效的会员状态筛选：" + status);
            }
        }

        Integer total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM member_profile m" + where,
                Integer.class,
                params.toArray()
        );

        List<Object> queryParams = new ArrayList<>(params);
        queryParams.add(safeSize);
        queryParams.add(offset);

        List<Map<String, Object>> items = jdbcTemplate.query(
                """
                SELECT m.id, m.user_id, m.member_no, m.name, m.gender, m.phone, m.status, m.valid_until, m.remark, m.created_at
                FROM member_profile m
                """ + where + " ORDER BY m.id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapMemberRow(rs, today),
                queryParams.toArray()
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("page", safePage);
        result.put("size", safeSize);
        result.put("total", total != null ? total : 0);
        result.put("items", items);
        return result;
    }

    @Transactional
    public Map<String, Object> createMember(
            String memberNo,
            String name,
            String gender,
            String phone,
            String status,
            LocalDate validUntil,
            String remark
    ) {
        if (name == null || name.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "会员姓名不能为空");
        }
        if (validUntil == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "会员有效期截止日不能为空");
        }
        String finalStatus = normalizeManagedMemberStatus(status, "ACTIVE");
        String finalMemberNo = (memberNo != null && !memberNo.isBlank())
                ? memberNo.trim().toUpperCase()
                : "M" + todayStoreDate().format(NO_DATE_FMT) + ThreadLocalRandom.current().nextInt(1000, 9999);

        KeyHolder keyHolder = new GeneratedKeyHolder();
        try {
            jdbcTemplate.update(con -> {
                PreparedStatement ps = con.prepareStatement(
                        """
                        INSERT INTO member_profile (member_no, name, gender, phone, status, valid_until, remark)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """,
                        Statement.RETURN_GENERATED_KEYS
                );
                ps.setString(1, finalMemberNo);
                ps.setString(2, name.trim());
                ps.setString(3, gender);
                ps.setString(4, phone);
                ps.setString(5, finalStatus);
                ps.setDate(6, Date.valueOf(validUntil));
                ps.setString(7, remark);
                return ps;
            }, keyHolder);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.CONFLICT, "会员编号已存在：" + finalMemberNo);
        }

        Long id = keyHolder.getKey().longValue();
        auditLogService.record(
                "ADMIN",
                "UPDATE_MEMBER_STATUS",
                "MEMBER",
                String.valueOf(id),
                "新建会员档案",
                Map.of("memberNo", finalMemberNo, "status", finalStatus, "validUntil", validUntil.toString())
        );
        return getMemberById(id);
    }

    @Transactional
    public Map<String, Object> updateMember(
            Long id,
            String name,
            String gender,
            String phone,
            String status,
            LocalDate validUntil,
            String remark
    ) {
        Map<String, Object> existing = getMemberById(id);
        String finalName = (name != null && !name.isBlank()) ? name.trim() : (String) existing.get("name");
        String finalGender = gender != null ? gender : (String) existing.get("gender");
        String finalPhone = phone != null ? phone : (String) existing.get("phone");
        String finalStatus = (status != null && !status.isBlank())
                ? normalizeManagedMemberStatus(status, (String) existing.get("managedStatus"))
                : (String) existing.get("managedStatus");
        LocalDate finalValidUntil = validUntil != null ? validUntil : LocalDate.parse((String) existing.get("validUntil"));
        String finalRemark = remark != null ? remark : (String) existing.get("remark");

        jdbcTemplate.update(
                """
                UPDATE member_profile
                SET name = ?, gender = ?, phone = ?, status = ?, valid_until = ?, remark = ?
                WHERE id = ?
                """,
                finalName, finalGender, finalPhone, finalStatus, Date.valueOf(finalValidUntil), finalRemark, id
        );

        auditLogService.record(
                "ADMIN",
                "UPDATE_MEMBER_STATUS",
                "MEMBER",
                String.valueOf(id),
                "更新会员档案与资格状态",
                Map.of(
                        "managedStatus", finalStatus,
                        "validUntil", finalValidUntil.toString(),
                        "effectiveStatus", computeEffectiveMemberStatus(finalStatus, finalValidUntil, todayStoreDate())
                )
        );
        return getMemberById(id);
    }

    public Map<String, Object> getMemberById(Long id) {
        LocalDate today = todayStoreDate();
        List<Map<String, Object>> list = jdbcTemplate.query(
                """
                SELECT id, user_id, member_no, name, gender, phone, status, valid_until, remark, created_at
                FROM member_profile WHERE id = ?
                """,
                (rs, rowNum) -> mapMemberRow(rs, today),
                id
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "会员档案不存在");
        }
        return list.get(0);
    }

    public void assertMemberEligibleForBooking(Long memberId) {
        Map<String, Object> member = getMemberById(memberId);
        String effectiveStatus = (String) member.get("effectiveStatus");
        switch (effectiveStatus) {
            case "ACTIVE" -> {
            }
            case "EXPIRED" -> throw new BusinessException(ErrorCode.FORBIDDEN, "会员资格已过期（截止日：" + member.get("validUntil") + "），暂不可新建预约");
            case "FROZEN" -> throw new BusinessException(ErrorCode.FORBIDDEN, "会员资格已冻结，暂不可新建预约");
            default -> throw new BusinessException(ErrorCode.FORBIDDEN, "会员资格已停用，禁止新建预约");
        }
    }

    // ==================== 教练档案与可用时段 ====================

    public List<Map<String, Object>> listCoaches(String keyword, String status) {
        StringBuilder where = new StringBuilder(" WHERE 1=1 ");
        List<Object> params = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim() + "%";
            where.append(" AND (coach_no LIKE ? OR name LIKE ? OR specialty LIKE ?) ");
            params.add(like);
            params.add(like);
            params.add(like);
        }
        if (status != null && !status.isBlank()) {
            where.append(" AND status = ? ");
            params.add(normalizeResourceStatus(status, "ENABLED"));
        }
        return jdbcTemplate.query(
                """
                SELECT id, user_id, coach_no, name, phone, specialty, bio, avatar_url, status
                FROM coach_profile
                """ + where + " ORDER BY id ASC",
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("bound", rs.getObject("user_id") != null);
                    row.put("coachNo", rs.getString("coach_no"));
                    row.put("name", rs.getString("name"));
                    row.put("phone", rs.getString("phone"));
                    row.put("specialty", rs.getString("specialty"));
                    row.put("bio", rs.getString("bio"));
                    row.put("avatarUrl", rs.getString("avatar_url"));
                    row.put("status", rs.getString("status"));
                    return row;
                },
                params.toArray()
        );
    }

    @Transactional
    public Map<String, Object> createCoach(
            String coachNo,
            String name,
            String phone,
            String specialty,
            String bio,
            String avatarUrl,
            String status
    ) {
        if (name == null || name.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "教练姓名不能为空");
        }
        String finalStatus = normalizeResourceStatus(status, "ENABLED");
        String finalCoachNo = (coachNo != null && !coachNo.isBlank())
                ? coachNo.trim().toUpperCase()
                : "C" + todayStoreDate().format(NO_DATE_FMT) + ThreadLocalRandom.current().nextInt(100, 999);

        KeyHolder keyHolder = new GeneratedKeyHolder();
        try {
            jdbcTemplate.update(con -> {
                PreparedStatement ps = con.prepareStatement(
                        """
                        INSERT INTO coach_profile (coach_no, name, phone, specialty, bio, avatar_url, status)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """,
                        Statement.RETURN_GENERATED_KEYS
                );
                ps.setString(1, finalCoachNo);
                ps.setString(2, name.trim());
                ps.setString(3, phone);
                ps.setString(4, specialty);
                ps.setString(5, bio);
                ps.setString(6, avatarUrl);
                ps.setString(7, finalStatus);
                return ps;
            }, keyHolder);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.CONFLICT, "教练编号已存在：" + finalCoachNo);
        }
        return getCoachById(keyHolder.getKey().longValue());
    }

    @Transactional
    public Map<String, Object> updateCoach(
            Long id,
            String name,
            String phone,
            String specialty,
            String bio,
            String avatarUrl,
            String status
    ) {
        Map<String, Object> existing = getCoachById(id);
        String finalName = (name != null && !name.isBlank()) ? name.trim() : (String) existing.get("name");
        String finalPhone = phone != null ? phone : (String) existing.get("phone");
        String finalSpecialty = specialty != null ? specialty : (String) existing.get("specialty");
        String finalBio = bio != null ? bio : (String) existing.get("bio");
        String finalAvatar = avatarUrl != null ? avatarUrl : (String) existing.get("avatarUrl");
        String finalStatus = (status != null && !status.isBlank())
                ? normalizeResourceStatus(status, (String) existing.get("status"))
                : (String) existing.get("status");

        jdbcTemplate.update(
                "UPDATE coach_profile SET name = ?, phone = ?, specialty = ?, bio = ?, avatar_url = ?, status = ? WHERE id = ?",
                finalName, finalPhone, finalSpecialty, finalBio, finalAvatar, finalStatus, id
        );
        return getCoachById(id);
    }

    public List<Map<String, Object>> listCoachSlots(Long coachId, LocalDate slotDate) {
        StringBuilder where = new StringBuilder(" WHERE 1=1 ");
        List<Object> params = new ArrayList<>();
        if (coachId != null) {
            where.append(" AND s.coach_id = ? ");
            params.add(coachId);
        }
        if (slotDate != null) {
            where.append(" AND s.slot_date = ? ");
            params.add(Date.valueOf(slotDate));
        }
        return jdbcTemplate.query(
                """
                SELECT s.id, s.coach_id, c.name AS coach_name, s.slot_date, s.start_time, s.end_time,
                       s.venue_id, v.name AS venue_name, s.status
                FROM coach_available_slot s
                INNER JOIN coach_profile c ON c.id = s.coach_id
                LEFT JOIN venue v ON v.id = s.venue_id
                """ + where + " ORDER BY s.slot_date ASC, s.start_time ASC",
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("coachId", rs.getLong("coach_id"));
                    row.put("coachName", rs.getString("coach_name"));
                    row.put("slotDate", rs.getDate("slot_date").toLocalDate().toString());
                    row.put("startTime", rs.getTimestamp("start_time").toLocalDateTime().toString());
                    row.put("endTime", rs.getTimestamp("end_time").toLocalDateTime().toString());
                    row.put("venueId", rs.getObject("venue_id") != null ? rs.getLong("venue_id") : null);
                    row.put("venueName", rs.getString("venue_name"));
                    row.put("status", rs.getString("status"));
                    return row;
                },
                params.toArray()
        );
    }

    @Transactional
    public Map<String, Object> createCoachSlot(Long coachId, LocalDateTime startTime, LocalDateTime endTime, Long venueId) {
        validateSameDayInterval(startTime, endTime);
        getCoachById(coachId);
        if (venueId != null) {
            getVenueById(venueId);
        }

        // 左闭右开重叠检查：existing.start_time < newEnd AND existing.end_time > newStart
        Integer overlap = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM coach_available_slot
                WHERE coach_id = ? AND status = 'ENABLED' AND start_time < ? AND end_time > ?
                """,
                Integer.class,
                coachId, Timestamp.valueOf(endTime), Timestamp.valueOf(startTime)
        );
        if (overlap != null && overlap > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "该教练在此时段已存在重叠的可用排班");
        }

        LocalDate slotDate = startTime.toLocalDate();
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    """
                    INSERT INTO coach_available_slot (coach_id, slot_date, start_time, end_time, venue_id, status)
                    VALUES (?, ?, ?, ?, ?, 'ENABLED')
                    """,
                    Statement.RETURN_GENERATED_KEYS
            );
            ps.setLong(1, coachId);
            ps.setDate(2, Date.valueOf(slotDate));
            ps.setTimestamp(3, Timestamp.valueOf(startTime));
            ps.setTimestamp(4, Timestamp.valueOf(endTime));
            if (venueId == null) {
                ps.setNull(5, java.sql.Types.BIGINT);
            } else {
                ps.setLong(5, venueId);
            }
            return ps;
        }, keyHolder);

        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", keyHolder.getKey().longValue());
        row.put("coachId", coachId);
        row.put("slotDate", slotDate.toString());
        row.put("startTime", startTime.toString());
        row.put("endTime", endTime.toString());
        row.put("venueId", venueId);
        row.put("status", "ENABLED");
        return row;
    }

    @Transactional
    public void updateCoachSlotStatus(Long slotId, String status) {
        String finalStatus = normalizeResourceStatus(status, null);
        int updated = jdbcTemplate.update("UPDATE coach_available_slot SET status = ? WHERE id = ?", finalStatus, slotId);
        if (updated == 0) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "教练可用时段不存在");
        }
    }

    // ==================== 场地与开放时段 ====================

    public List<Map<String, Object>> listVenues(String venueType, String status) {
        StringBuilder where = new StringBuilder(" WHERE 1=1 ");
        List<Object> params = new ArrayList<>();
        if (venueType != null && !venueType.isBlank()) {
            where.append(" AND venue_type = ? ");
            params.add(venueType.trim().toUpperCase());
        }
        if (status != null && !status.isBlank()) {
            where.append(" AND status = ? ");
            params.add(normalizeResourceStatus(status, "ENABLED"));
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

    @Transactional
    public Map<String, Object> createVenue(
            String venueCode,
            String name,
            String venueType,
            String description,
            Integer capacity,
            String status
    ) {
        if (name == null || name.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "场地名称不能为空");
        }
        String typeCode = venueType == null ? "" : venueType.trim().toUpperCase();
        dictService.assertEnabledItemExists("venue_type", typeCode, "无效或已停用的场地类型：" + typeCode);
        int finalCapacity = capacity != null ? capacity : 1;
        if (finalCapacity < 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "场地容量至少为 1");
        }
        String finalStatus = normalizeResourceStatus(status, "ENABLED");
        String finalCode = (venueCode != null && !venueCode.isBlank())
                ? venueCode.trim().toUpperCase()
                : "V" + ThreadLocalRandom.current().nextInt(100, 999);

        KeyHolder keyHolder = new GeneratedKeyHolder();
        try {
            jdbcTemplate.update(con -> {
                PreparedStatement ps = con.prepareStatement(
                        """
                        INSERT INTO venue (venue_code, name, venue_type, description, capacity, status)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """,
                        Statement.RETURN_GENERATED_KEYS
                );
                ps.setString(1, finalCode);
                ps.setString(2, name.trim());
                ps.setString(3, typeCode);
                ps.setString(4, description);
                ps.setInt(5, finalCapacity);
                ps.setString(6, finalStatus);
                return ps;
            }, keyHolder);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.CONFLICT, "场地编码已存在：" + finalCode);
        }
        return getVenueById(keyHolder.getKey().longValue());
    }

    @Transactional
    public Map<String, Object> updateVenue(
            Long id,
            String name,
            String venueType,
            String description,
            Integer capacity,
            String status
    ) {
        Map<String, Object> existing = getVenueById(id);
        String finalName = (name != null && !name.isBlank()) ? name.trim() : (String) existing.get("name");
        String finalType = (venueType != null && !venueType.isBlank())
                ? venueType.trim().toUpperCase()
                : (String) existing.get("venueType");
        if (venueType != null && !venueType.isBlank()) {
            dictService.assertEnabledItemExists("venue_type", finalType, "无效或已停用的场地类型：" + finalType);
        }
        String finalDesc = description != null ? description : (String) existing.get("description");
        int finalCapacity = capacity != null ? capacity : (Integer) existing.get("capacity");
        if (finalCapacity < 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "场地容量至少为 1");
        }
        String finalStatus = (status != null && !status.isBlank())
                ? normalizeResourceStatus(status, (String) existing.get("status"))
                : (String) existing.get("status");

        jdbcTemplate.update(
                "UPDATE venue SET name = ?, venue_type = ?, description = ?, capacity = ?, status = ? WHERE id = ?",
                finalName, finalType, finalDesc, finalCapacity, finalStatus, id
        );

        Map<String, Object> updated = getVenueById(id);
        if ("DISABLED".equals(finalStatus)) {
            Integer upcomingCount = jdbcTemplate.queryForObject(
                    """
                    SELECT COUNT(*) FROM booking_session
                    WHERE venue_id = ? AND session_status = 'PUBLISHED' AND start_time > ?
                    """,
                    Integer.class,
                    id, Timestamp.valueOf(LocalDateTime.now(storeConfigService.getStoreZone()))
            );
            updated.put("activeUpcomingSessionCount", upcomingCount != null ? upcomingCount : 0);
        }
        return updated;
    }

    public List<Map<String, Object>> listVenueSlots(Long venueId, LocalDate slotDate) {
        StringBuilder where = new StringBuilder(" WHERE 1=1 ");
        List<Object> params = new ArrayList<>();
        if (venueId != null) {
            where.append(" AND s.venue_id = ? ");
            params.add(venueId);
        }
        if (slotDate != null) {
            where.append(" AND s.slot_date = ? ");
            params.add(Date.valueOf(slotDate));
        }
        return jdbcTemplate.query(
                """
                SELECT s.id, s.venue_id, v.name AS venue_name, s.slot_date, s.start_time, s.end_time, s.status
                FROM venue_open_slot s
                INNER JOIN venue v ON v.id = s.venue_id
                """ + where + " ORDER BY s.slot_date ASC, s.start_time ASC",
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("venueId", rs.getLong("venue_id"));
                    row.put("venueName", rs.getString("venue_name"));
                    row.put("slotDate", rs.getDate("slot_date").toLocalDate().toString());
                    row.put("startTime", rs.getTimestamp("start_time").toLocalDateTime().toString());
                    row.put("endTime", rs.getTimestamp("end_time").toLocalDateTime().toString());
                    row.put("status", rs.getString("status"));
                    return row;
                },
                params.toArray()
        );
    }

    @Transactional
    public Map<String, Object> createVenueSlot(Long venueId, LocalDateTime startTime, LocalDateTime endTime) {
        validateSameDayInterval(startTime, endTime);
        getVenueById(venueId);

        Integer overlap = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM venue_open_slot
                WHERE venue_id = ? AND status = 'ENABLED' AND start_time < ? AND end_time > ?
                """,
                Integer.class,
                venueId, Timestamp.valueOf(endTime), Timestamp.valueOf(startTime)
        );
        if (overlap != null && overlap > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "该场地在此时段已存在重叠的开放时段");
        }

        LocalDate slotDate = startTime.toLocalDate();
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    """
                    INSERT INTO venue_open_slot (venue_id, slot_date, start_time, end_time, status)
                    VALUES (?, ?, ?, ?, 'ENABLED')
                    """,
                    Statement.RETURN_GENERATED_KEYS
            );
            ps.setLong(1, venueId);
            ps.setDate(2, Date.valueOf(slotDate));
            ps.setTimestamp(3, Timestamp.valueOf(startTime));
            ps.setTimestamp(4, Timestamp.valueOf(endTime));
            return ps;
        }, keyHolder);

        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", keyHolder.getKey().longValue());
        row.put("venueId", venueId);
        row.put("slotDate", slotDate.toString());
        row.put("startTime", startTime.toString());
        row.put("endTime", endTime.toString());
        row.put("status", "ENABLED");
        return row;
    }

    @Transactional
    public void updateVenueSlotStatus(Long slotId, String status) {
        String finalStatus = normalizeResourceStatus(status, null);
        int updated = jdbcTemplate.update("UPDATE venue_open_slot SET status = ? WHERE id = ?", finalStatus, slotId);
        if (updated == 0) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "场地开放时段不存在");
        }
    }

    // ==================== 内部工具方法 ====================

    private Map<String, Object> getCoachById(Long id) {
        List<Map<String, Object>> list = jdbcTemplate.query(
                "SELECT id, user_id, coach_no, name, phone, specialty, bio, avatar_url, status FROM coach_profile WHERE id = ?",
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("bound", rs.getObject("user_id") != null);
                    row.put("coachNo", rs.getString("coach_no"));
                    row.put("name", rs.getString("name"));
                    row.put("phone", rs.getString("phone"));
                    row.put("specialty", rs.getString("specialty"));
                    row.put("bio", rs.getString("bio"));
                    row.put("avatarUrl", rs.getString("avatar_url"));
                    row.put("status", rs.getString("status"));
                    return row;
                },
                id
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "教练档案不存在");
        }
        return list.get(0);
    }

    private Map<String, Object> getVenueById(Long id) {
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
                id
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "场地不存在");
        }
        return list.get(0);
    }

    private Map<String, Object> mapMemberRow(java.sql.ResultSet rs, LocalDate today) throws java.sql.SQLException {
        String managedStatus = rs.getString("status");
        LocalDate validUntil = rs.getDate("valid_until").toLocalDate();
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", rs.getLong("id"));
        row.put("bound", rs.getObject("user_id") != null);
        row.put("memberNo", rs.getString("member_no"));
        row.put("name", rs.getString("name"));
        row.put("gender", rs.getString("gender"));
        row.put("phone", rs.getString("phone"));
        row.put("managedStatus", managedStatus);
        row.put("effectiveStatus", computeEffectiveMemberStatus(managedStatus, validUntil, today));
        row.put("validUntil", validUntil.toString());
        row.put("remark", rs.getString("remark"));
        return row;
    }

    private String computeEffectiveMemberStatus(String managedStatus, LocalDate validUntil, LocalDate today) {
        if ("ACTIVE".equals(managedStatus) && validUntil.isBefore(today)) {
            return "EXPIRED";
        }
        return managedStatus;
    }

    private String normalizeManagedMemberStatus(String raw, String fallback) {
        String value = (raw == null || raw.isBlank()) ? fallback : raw.trim().toUpperCase();
        if ("EXPIRED".equals(value)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "已过期状态由系统按有效期截止日自动判定，请通过调整 validUntil 维护");
        }
        if (value == null || !MANAGED_MEMBER_STATUSES.contains(value)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "会员管理状态仅支持 ACTIVE / FROZEN / DISABLED");
        }
        return value;
    }

    private String normalizeResourceStatus(String raw, String fallback) {
        String value = (raw == null || raw.isBlank()) ? fallback : raw.trim().toUpperCase();
        if (value == null || !RESOURCE_STATUSES.contains(value)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "资源状态仅支持 ENABLED / DISABLED");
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
            throw new BusinessException(ErrorCode.BAD_REQUEST, "单条排班或开放时段不支持跨日设置");
        }
    }

    private LocalDate todayStoreDate() {
        return LocalDate.now(storeConfigService.getStoreZone());
    }
}
