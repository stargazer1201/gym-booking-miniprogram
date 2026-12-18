package com.gymbooking.service;

import com.gymbooking.common.api.ErrorCode;
import com.gymbooking.common.exception.BusinessException;
import com.gymbooking.security.AuthUser;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReservationService {

    private static final String OP_CREATE_RESERVATION = "CREATE_RESERVATION";
    private static final Set<String> RESERVATION_TYPES = Set.of("VENUE_BOOKING", "PRIVATE_TRAINING", "GROUP_CLASS");
    private static final DateTimeFormatter RES_NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final AtomicInteger RES_SEQ = new AtomicInteger(0);

    private final JdbcTemplate jdbcTemplate;
    private final StoreConfigService storeConfigService;
    private final DictService dictService;

    public ReservationService(
            JdbcTemplate jdbcTemplate,
            StoreConfigService storeConfigService,
            DictService dictService
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.storeConfigService = storeConfigService;
        this.dictService = dictService;
    }

    // ==================== 统一提交预约 ====================

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> createReservation(
            AuthUser current,
            String reservationType,
            String idempotencyKey,
            Long sessionId,
            Long coachId,
            Long venueId,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String memberRemark
    ) {
        Long memberId = requireBoundMemberId(current);
        String type = normalizeReservationType(reservationType);
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.trim().length() > 128) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "幂等请求标识不能为空且长度不能超过 128");
        }
        String trimmedKey = idempotencyKey.trim();
        String requestHash = computeRequestHash(type, sessionId, coachId, venueId, startTime, endTime);

        // 锁序第 1 步：锁定会员档案行，串行化同一会员的并发提交与幂等重试
        MemberLockState memberState = lockMemberProfile(memberId);

        // 在会员锁内检查幂等记录（同键同参返回原结果，同键不同参拒绝）
        Map<String, Object> replayed = checkIdempotency(current.userId(), trimmedKey, requestHash, memberId);
        if (replayed != null) {
            replayed.put("idempotentReplay", true);
            return replayed;
        }

        // 实时校验会员资格（含按门店时区 valid_until 自动过期判定）
        LocalDateTime now = LocalDateTime.now(storeConfigService.getStoreZone());
        assertMemberEligible(memberState, now.toLocalDate());

        Long reservationId = switch (type) {
            case "GROUP_CLASS" -> bookGroupClass(current, memberId, sessionId, memberRemark, now);
            case "PRIVATE_TRAINING" -> bookPrivateTraining(current, memberId, coachId, venueId, startTime, endTime, memberRemark, now);
            case "VENUE_BOOKING" -> bookVenue(current, memberId, venueId, startTime, endTime, memberRemark, now);
            default -> throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的预约类型");
        };

        jdbcTemplate.update(
                """
                INSERT INTO idempotency_record (user_id, operation, idempotency_key, request_hash, result_id)
                VALUES (?, ?, ?, ?, ?)
                """,
                current.userId(), OP_CREATE_RESERVATION, trimmedKey, requestHash, reservationId
        );

        Map<String, Object> detail = getReservationDetailForMember(current, reservationId);
        detail.put("idempotentReplay", false);
        return detail;
    }

    // ==================== 本人预约查询与详情 ====================

    public Map<String, Object> listMyReservations(
            AuthUser current,
            String tab,
            String reservationType,
            int page,
            int size
    ) {
        Long memberId = requireBoundMemberId(current);
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        int offset = (safePage - 1) * safeSize;
        LocalDateTime now = LocalDateTime.now(storeConfigService.getStoreZone());
        int cancelCutoff = storeConfigService.getCancelCutoffMinutes();

        StringBuilder where = new StringBuilder(" WHERE r.member_id = ? ");
        List<Object> params = new ArrayList<>();
        params.add(memberId);

        if (reservationType != null && !reservationType.isBlank()) {
            where.append(" AND r.reservation_type = ? ");
            params.add(normalizeReservationType(reservationType));
        }

        if (tab != null && !tab.isBlank() && !"ALL".equalsIgnoreCase(tab.trim())) {
            String normalizedTab = tab.trim().toUpperCase();
            switch (normalizedTab) {
                case "UPCOMING" -> {
                    where.append(" AND r.status = 'ACTIVE' AND bs.session_status = 'PUBLISHED' AND bs.teaching_status = 'PENDING' AND r.end_time > ? ");
                    params.add(Timestamp.valueOf(now));
                }
                case "ENDED" -> {
                    where.append(" AND r.status = 'ACTIVE' AND (bs.session_status = 'FINISHED' OR bs.teaching_status = 'COMPLETED' OR r.end_time <= ?) ");
                    params.add(Timestamp.valueOf(now));
                }
                case "CANCELLED" -> where.append(" AND r.status = 'CANCELLED' ");
                default -> throw new BusinessException(ErrorCode.BAD_REQUEST, "无效的预约筛选标签：" + tab);
            }
        }

        Integer total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM reservation r INNER JOIN booking_session bs ON bs.id = r.session_id" + where,
                Integer.class,
                params.toArray()
        );

        List<Object> queryParams = new ArrayList<>(params);
        queryParams.add(safeSize);
        queryParams.add(offset);

        List<Map<String, Object>> items = jdbcTemplate.query(
                baseReservationSelectSql() + where + " ORDER BY r.start_time DESC, r.id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapReservationRow(rs, now, cancelCutoff),
                queryParams.toArray()
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("page", safePage);
        result.put("size", safeSize);
        result.put("total", total != null ? total : 0);
        result.put("items", items);
        return result;
    }

    public Map<String, Object> getReservationDetailForMember(AuthUser current, Long reservationId) {
        Long memberId = requireBoundMemberId(current);
        LocalDateTime now = LocalDateTime.now(storeConfigService.getStoreZone());
        int cancelCutoff = storeConfigService.getCancelCutoffMinutes();

        List<Map<String, Object>> list = jdbcTemplate.query(
                baseReservationSelectSql() + " WHERE r.id = ?",
                (rs, rowNum) -> mapReservationRow(rs, now, cancelCutoff),
                reservationId
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "预约记录不存在");
        }
        Map<String, Object> row = list.get(0);
        if (!memberId.equals(row.get("memberId"))) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权查看其他会员的预约记录");
        }
        return row;
    }

    // ==================== 会员自助取消 ====================

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> cancelMyReservation(
            AuthUser current,
            Long reservationId,
            String reasonCode,
            String reason
    ) {
        Long memberId = requireBoundMemberId(current);
        String normalizedReasonCode = null;
        if (reasonCode != null && !reasonCode.isBlank()) {
            normalizedReasonCode = reasonCode.trim().toUpperCase();
            dictService.assertEnabledItemExists("cancel_reason_type", normalizedReasonCode, "无效的取消原因分类：" + normalizedReasonCode);
        }

        // 先快照查询目标预约归属与关联资源，用于确定锁对象
        ReservationSnapshot snap = findReservationSnapshot(reservationId);
        if (!memberId.equals(snap.memberId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权取消其他会员的预约记录");
        }

        // 严格按固定锁序加锁：member_profile -> coach_profile -> venue -> booking_session
        lockMemberProfile(snap.memberId());
        if (snap.coachId() != null) {
            lockCoachProfile(snap.coachId());
        }
        if (snap.venueId() != null) {
            lockVenue(snap.venueId());
        }
        SessionLockState sessionState = lockBookingSession(snap.sessionId());
        ReservationLockState resState = lockReservationRow(reservationId);

        // 重复取消幂等：直接返回已取消状态，绝不重复释放名额或占用
        if ("CANCELLED".equals(resState.status())) {
            Map<String, Object> detail = getReservationDetailForMember(current, reservationId);
            detail.put("alreadyCancelled", true);
            return detail;
        }

        // 已到课/缺席、已完成授课或场次已结束禁止普通取消
        if (!"UNRECORDED".equals(resState.attendanceStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT, "该预约已登记到课状态，不可自助取消");
        }
        if ("FINISHED".equals(sessionState.sessionStatus()) || "COMPLETED".equals(sessionState.teachingStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT, "课程已结束或已完成授课，不可自助取消");
        }

        // 校验自助取消截止时间
        LocalDateTime now = LocalDateTime.now(storeConfigService.getStoreZone());
        int cancelCutoff = storeConfigService.getCancelCutoffMinutes();
        if (now.plusMinutes(cancelCutoff).isAfter(resState.startTime())) {
            throw new BusinessException(
                    ErrorCode.CONFLICT,
                    "已过自助取消截止时间（距开始不足 " + cancelCutoff + " 分钟不可自助取消）"
            );
        }

        String finalReason = (reason != null && !reason.isBlank()) ? reason.trim() : "会员自助取消";
        Timestamp nowTs = Timestamp.valueOf(now);

        jdbcTemplate.update(
                """
                UPDATE reservation
                SET status = 'CANCELLED', active_unique_key = NULL,
                    cancel_reason_code = ?, cancel_reason = ?, cancelled_by = ?, cancelled_at = ?
                WHERE id = ? AND status = 'ACTIVE'
                """,
                normalizedReasonCode, finalReason, current.userId(), nowTs, reservationId
        );

        if ("GROUP_CLASS".equals(resState.reservationType())) {
            // 团课取消仅释放 1 个名额，保留课程本身对教练与场地的占用
            jdbcTemplate.update(
                    "UPDATE booking_session SET booked_count = GREATEST(0, booked_count - 1) WHERE id = ?",
                    snap.sessionId()
            );
        } else {
            // 场地与一对一取消同步释放资源占用并取消该场次
            jdbcTemplate.update(
                    "UPDATE resource_occupancy SET status = 'RELEASED' WHERE session_id = ? AND status = 'ACTIVE'",
                    snap.sessionId()
            );
            jdbcTemplate.update(
                    """
                    UPDATE booking_session
                    SET session_status = 'CANCELLED', booked_count = 0,
                        cancel_reason = ?, cancelled_by = ?, cancelled_at = ?
                    WHERE id = ?
                    """,
                    finalReason, current.userId(), nowTs, snap.sessionId()
            );
        }

        Map<String, Object> detail = getReservationDetailForMember(current, reservationId);
        detail.put("alreadyCancelled", false);
        return detail;
    }

    // ==================== 三类预约核心写逻辑 ====================

    private Long bookGroupClass(
            AuthUser current,
            Long memberId,
            Long sessionId,
            String memberRemark,
            LocalDateTime now
    ) {
        if (sessionId == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "团课预约必须指定场次 ID");
        }
        SessionSnapshot snap = findGroupSessionSnapshot(sessionId);

        // 锁序第 2~4 步：coach_profile -> venue -> booking_session
        ResourceLockState coachState = snap.coachId() != null ? lockCoachProfile(snap.coachId()) : null;
        ResourceLockState venueState = snap.venueId() != null ? lockVenue(snap.venueId()) : null;
        SessionLockState sessionState = lockBookingSession(sessionId);

        if (!"GROUP_CLASS".equals(sessionState.sessionType())) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "目标团课场次不存在");
        }
        if (!"PUBLISHED".equals(sessionState.sessionStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT, "该团课场次当前状态不可报名：" + sessionState.sessionStatus());
        }
        if (coachState != null && !"ENABLED".equals(coachState.status())) {
            throw new BusinessException(ErrorCode.CONFLICT, "授课教练当前已停用，暂不可报名该团课");
        }
        if (venueState != null && !"ENABLED".equals(venueState.status())) {
            throw new BusinessException(ErrorCode.CONFLICT, "授课场地当前已停用，暂不可报名该团课");
        }

        validateBookingWindow(sessionState.startTime(), now);

        // 校验同一会员是否已有效报名本场次
        Integer alreadyBooked = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM reservation WHERE member_id = ? AND session_id = ? AND status = 'ACTIVE'",
                Integer.class,
                memberId, sessionId
        );
        if (alreadyBooked != null && alreadyBooked > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "您已报名该场团课，请勿重复报名");
        }

        // 校验会员跨三类自身时间重叠
        assertNoMemberTimeOverlap(memberId, sessionState.startTime(), sessionState.endTime());

        // 校验场次剩余名额
        if (sessionState.bookedCount() >= sessionState.capacity()) {
            throw new BusinessException(ErrorCode.CONFLICT, "该团课名额已满，请选择其他场次");
        }

        int updated = jdbcTemplate.update(
                "UPDATE booking_session SET booked_count = booked_count + 1 WHERE id = ? AND booked_count < capacity",
                sessionId
        );
        if (updated == 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "该团课名额已满，请选择其他场次");
        }

        return insertReservation(
                sessionId, memberId, "GROUP_CLASS",
                sessionState.startTime(), sessionState.endTime(), memberRemark
        );
    }

    private Long bookPrivateTraining(
            AuthUser current,
            Long memberId,
            Long coachId,
            Long requestedVenueId,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String memberRemark,
            LocalDateTime now
    ) {
        if (coachId == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "教练一对一预约必须指定教练 ID");
        }
        validateSameDayInterval(startTime, endTime);
        validateBookingWindow(startTime, now);

        // 锁序第 2 步：coach_profile
        ResourceLockState coachState = lockCoachProfile(coachId);
        if (!"ENABLED".equals(coachState.status())) {
            throw new BusinessException(ErrorCode.CONFLICT, "该教练当前已停用，暂不可预约");
        }

        Timestamp startTs = Timestamp.valueOf(startTime);
        Timestamp endTs = Timestamp.valueOf(endTime);

        // 校验是否在教练已启用可用排班范围内，并解析关联场地
        List<Map<String, Object>> availSlots = jdbcTemplate.queryForList(
                """
                SELECT id, venue_id FROM coach_available_slot
                WHERE coach_id = ? AND status = 'ENABLED' AND start_time <= ? AND end_time >= ?
                ORDER BY id ASC LIMIT 1
                """,
                coachId, startTs, endTs
        );
        if (availSlots.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "所选时段不在该教练已启用的可约排班范围内");
        }
        Object slotVenueObj = availSlots.get(0).get("venue_id");
        Long slotVenueId = slotVenueObj != null ? ((Number) slotVenueObj).longValue() : null;
        if (slotVenueId != null && requestedVenueId != null && !slotVenueId.equals(requestedVenueId)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该排班已绑定指定场地，不能更改为其他场地");
        }
        Long finalVenueId = slotVenueId != null ? slotVenueId : requestedVenueId;

        // 锁序第 3 步：venue（若绑定场地）
        if (finalVenueId != null) {
            ResourceLockState venueState = lockVenue(finalVenueId);
            if (!"ENABLED".equals(venueState.status())) {
                throw new BusinessException(ErrorCode.CONFLICT, "关联场地当前已停用，暂不可预约");
            }
            Integer venueOpen = jdbcTemplate.queryForObject(
                    """
                    SELECT COUNT(*) FROM venue_open_slot
                    WHERE venue_id = ? AND status = 'ENABLED' AND start_time <= ? AND end_time >= ?
                    """,
                    Integer.class,
                    finalVenueId, startTs, endTs
            );
            if (venueOpen == null || venueOpen == 0) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "所选时段不在关联场地的开放时段范围内");
            }
        }

        // 跨三类统一冲突检查：会员自身 + 教练资源 + （可选）场地资源
        assertNoMemberTimeOverlap(memberId, startTime, endTime);
        assertNoResourceOccupancyConflict("COACH", coachId, startTime, endTime, "教练在该时段已有其他团课或一对一安排，存在时间冲突");
        if (finalVenueId != null) {
            assertNoResourceOccupancyConflict("VENUE", finalVenueId, startTime, endTime, "关联场地在该时段已被占用，存在时间冲突");
        }

        String title = coachState.name() + " 私教一对一";
        Long sessionId = insertBookingSession(
                "PRIVATE_TRAINING", title, coachId, finalVenueId, startTime, endTime, current.userId()
        );
        insertResourceOccupancy(sessionId, "COACH", coachId, startTime, endTime);
        if (finalVenueId != null) {
            insertResourceOccupancy(sessionId, "VENUE", finalVenueId, startTime, endTime);
        }

        return insertReservation(sessionId, memberId, "PRIVATE_TRAINING", startTime, endTime, memberRemark);
    }

    private Long bookVenue(
            AuthUser current,
            Long memberId,
            Long venueId,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String memberRemark,
            LocalDateTime now
    ) {
        if (venueId == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "场地预约必须指定场地 ID");
        }
        validateSameDayInterval(startTime, endTime);
        validateBookingWindow(startTime, now);

        // 锁序第 3 步：venue（场地预约无教练）
        ResourceLockState venueState = lockVenue(venueId);
        if (!"ENABLED".equals(venueState.status())) {
            throw new BusinessException(ErrorCode.CONFLICT, "该场地当前已停用，暂不可预约");
        }

        Timestamp startTs = Timestamp.valueOf(startTime);
        Timestamp endTs = Timestamp.valueOf(endTime);

        Integer venueOpen = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM venue_open_slot
                WHERE venue_id = ? AND status = 'ENABLED' AND start_time <= ? AND end_time >= ?
                """,
                Integer.class,
                venueId, startTs, endTs
        );
        if (venueOpen == null || venueOpen == 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "所选时段不在该场地已启用的开放时段范围内");
        }

        // 跨三类统一冲突检查：会员自身 + 场地占用
        assertNoMemberTimeOverlap(memberId, startTime, endTime);
        assertNoResourceOccupancyConflict("VENUE", venueId, startTime, endTime, "该场地在此时段已被占用，存在时间冲突");

        String title = venueState.name() + " 自主训练";
        Long sessionId = insertBookingSession(
                "VENUE_BOOKING", title, null, venueId, startTime, endTime, current.userId()
        );
        insertResourceOccupancy(sessionId, "VENUE", venueId, startTime, endTime);

        return insertReservation(sessionId, memberId, "VENUE_BOOKING", startTime, endTime, memberRemark);
    }

    // ==================== 锁、冲突与校验辅助 ====================

    private MemberLockState lockMemberProfile(Long memberId) {
        List<MemberLockState> list = jdbcTemplate.query(
                "SELECT id, status, valid_until FROM member_profile WHERE id = ? FOR UPDATE",
                (rs, rowNum) -> new MemberLockState(
                        rs.getLong("id"),
                        rs.getString("status"),
                        rs.getDate("valid_until").toLocalDate()
                ),
                memberId
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "会员档案不存在");
        }
        return list.get(0);
    }

    private ResourceLockState lockCoachProfile(Long coachId) {
        List<ResourceLockState> list = jdbcTemplate.query(
                "SELECT id, name, status FROM coach_profile WHERE id = ? FOR UPDATE",
                (rs, rowNum) -> new ResourceLockState(rs.getLong("id"), rs.getString("name"), rs.getString("status")),
                coachId
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "教练档案不存在");
        }
        return list.get(0);
    }

    private ResourceLockState lockVenue(Long venueId) {
        List<ResourceLockState> list = jdbcTemplate.query(
                "SELECT id, name, status FROM venue WHERE id = ? FOR UPDATE",
                (rs, rowNum) -> new ResourceLockState(rs.getLong("id"), rs.getString("name"), rs.getString("status")),
                venueId
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "场地不存在");
        }
        return list.get(0);
    }

    private SessionLockState lockBookingSession(Long sessionId) {
        List<SessionLockState> list = jdbcTemplate.query(
                """
                SELECT id, session_type, coach_id, venue_id, start_time, end_time,
                       capacity, booked_count, session_status, teaching_status
                FROM booking_session WHERE id = ? FOR UPDATE
                """,
                (rs, rowNum) -> new SessionLockState(
                        rs.getLong("id"),
                        rs.getString("session_type"),
                        rs.getObject("coach_id") != null ? rs.getLong("coach_id") : null,
                        rs.getObject("venue_id") != null ? rs.getLong("venue_id") : null,
                        rs.getTimestamp("start_time").toLocalDateTime(),
                        rs.getTimestamp("end_time").toLocalDateTime(),
                        rs.getInt("capacity"),
                        rs.getInt("booked_count"),
                        rs.getString("session_status"),
                        rs.getString("teaching_status")
                ),
                sessionId
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "预约场次不存在");
        }
        return list.get(0);
    }

    private ReservationLockState lockReservationRow(Long reservationId) {
        List<ReservationLockState> list = jdbcTemplate.query(
                """
                SELECT id, session_id, member_id, reservation_type, start_time, end_time, status, attendance_status
                FROM reservation WHERE id = ? FOR UPDATE
                """,
                (rs, rowNum) -> new ReservationLockState(
                        rs.getLong("id"),
                        rs.getLong("session_id"),
                        rs.getLong("member_id"),
                        rs.getString("reservation_type"),
                        rs.getTimestamp("start_time").toLocalDateTime(),
                        rs.getTimestamp("end_time").toLocalDateTime(),
                        rs.getString("status"),
                        rs.getString("attendance_status")
                ),
                reservationId
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "预约记录不存在");
        }
        return list.get(0);
    }

    private SessionSnapshot findGroupSessionSnapshot(Long sessionId) {
        List<SessionSnapshot> list = jdbcTemplate.query(
                "SELECT id, session_type, coach_id, venue_id FROM booking_session WHERE id = ?",
                (rs, rowNum) -> new SessionSnapshot(
                        rs.getLong("id"),
                        rs.getString("session_type"),
                        rs.getObject("coach_id") != null ? rs.getLong("coach_id") : null,
                        rs.getObject("venue_id") != null ? rs.getLong("venue_id") : null
                ),
                sessionId
        );
        if (list.isEmpty() || !"GROUP_CLASS".equals(list.get(0).sessionType())) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "团课场次不存在");
        }
        return list.get(0);
    }

    private ReservationSnapshot findReservationSnapshot(Long reservationId) {
        List<ReservationSnapshot> list = jdbcTemplate.query(
                """
                SELECT r.id, r.member_id, r.session_id, bs.coach_id, bs.venue_id
                FROM reservation r
                INNER JOIN booking_session bs ON bs.id = r.session_id
                WHERE r.id = ?
                """,
                (rs, rowNum) -> new ReservationSnapshot(
                        rs.getLong("id"),
                        rs.getLong("member_id"),
                        rs.getLong("session_id"),
                        rs.getObject("coach_id") != null ? rs.getLong("coach_id") : null,
                        rs.getObject("venue_id") != null ? rs.getLong("venue_id") : null
                ),
                reservationId
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "预约记录不存在");
        }
        return list.get(0);
    }

    private Map<String, Object> checkIdempotency(Long userId, String key, String requestHash, Long memberId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                """
                SELECT request_hash, result_id FROM idempotency_record
                WHERE user_id = ? AND operation = ? AND idempotency_key = ?
                """,
                userId, OP_CREATE_RESERVATION, key
        );
        if (rows.isEmpty()) {
            return null;
        }
        String savedHash = (String) rows.get(0).get("request_hash");
        if (!requestHash.equals(savedHash)) {
            throw new BusinessException(ErrorCode.CONFLICT, "幂等请求标识已被不同预约参数使用，请勿复用");
        }
        Object resultIdObj = rows.get(0).get("result_id");
        if (resultIdObj == null) {
            throw new BusinessException(ErrorCode.CONFLICT, "原请求正在处理中，请稍后查询结果");
        }
        Long resId = ((Number) resultIdObj).longValue();
        LocalDateTime now = LocalDateTime.now(storeConfigService.getStoreZone());
        int cancelCutoff = storeConfigService.getCancelCutoffMinutes();
        List<Map<String, Object>> list = jdbcTemplate.query(
                baseReservationSelectSql() + " WHERE r.id = ? AND r.member_id = ?",
                (rs, rowNum) -> mapReservationRow(rs, now, cancelCutoff),
                resId, memberId
        );
        if (list.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "原幂等预约记录不存在");
        }
        return list.get(0);
    }

    private void assertMemberEligible(MemberLockState memberState, LocalDate today) {
        String effective = ("ACTIVE".equals(memberState.status()) && memberState.validUntil().isBefore(today))
                ? "EXPIRED"
                : memberState.status();
        switch (effective) {
            case "ACTIVE" -> {
            }
            case "EXPIRED" -> throw new BusinessException(ErrorCode.FORBIDDEN, "会员资格已过期（截止日：" + memberState.validUntil() + "），暂不可新建预约");
            case "FROZEN" -> throw new BusinessException(ErrorCode.FORBIDDEN, "会员资格已冻结，暂不可新建预约");
            default -> throw new BusinessException(ErrorCode.FORBIDDEN, "会员资格已停用，禁止新建预约");
        }
    }

    private void validateBookingWindow(LocalDateTime startTime, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        int maxAdvanceDays = storeConfigService.getMaxAdvanceDays();
        int bookingCutoff = storeConfigService.getBookingCutoffMinutes();

        if (startTime.toLocalDate().isBefore(today)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "不能预约已过去的日期");
        }
        if (startTime.toLocalDate().isAfter(today.plusDays(maxAdvanceDays))) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "超出可提前预约天数限制（最多提前 " + maxAdvanceDays + " 天）");
        }
        if (now.plusMinutes(bookingCutoff).isAfter(startTime)) {
            throw new BusinessException(ErrorCode.CONFLICT, "已过停止报名截止时间（距开始不足 " + bookingCutoff + " 分钟）");
        }
    }

    private void assertNoMemberTimeOverlap(Long memberId, LocalDateTime startTime, LocalDateTime endTime) {
        Integer overlap = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM reservation
                WHERE member_id = ? AND status = 'ACTIVE'
                  AND start_time < ? AND end_time > ?
                """,
                Integer.class,
                memberId, Timestamp.valueOf(endTime), Timestamp.valueOf(startTime)
        );
        if (overlap != null && overlap > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "您在该时段已有其他有效预约，不能重叠预约");
        }
    }

    private void assertNoResourceOccupancyConflict(
            String resourceType,
            Long resourceId,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String message
    ) {
        Integer overlap = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM resource_occupancy
                WHERE resource_type = ? AND resource_id = ? AND status = 'ACTIVE'
                  AND start_time < ? AND end_time > ?
                """,
                Integer.class,
                resourceType, resourceId, Timestamp.valueOf(endTime), Timestamp.valueOf(startTime)
        );
        if (overlap != null && overlap > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, message);
        }
    }

    private Long insertBookingSession(
            String sessionType,
            String title,
            Long coachId,
            Long venueId,
            LocalDateTime startTime,
            LocalDateTime endTime,
            Long createdBy
    ) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    """
                    INSERT INTO booking_session (
                        session_type, title, coach_id, venue_id,
                        start_time, end_time, capacity, booked_count,
                        session_status, teaching_status, created_by
                    ) VALUES (?, ?, ?, ?, ?, ?, 1, 1, 'PUBLISHED', 'PENDING', ?)
                    """,
                    Statement.RETURN_GENERATED_KEYS
            );
            ps.setString(1, sessionType);
            ps.setString(2, title);
            if (coachId == null) {
                ps.setNull(3, java.sql.Types.BIGINT);
            } else {
                ps.setLong(3, coachId);
            }
            if (venueId == null) {
                ps.setNull(4, java.sql.Types.BIGINT);
            } else {
                ps.setLong(4, venueId);
            }
            ps.setTimestamp(5, Timestamp.valueOf(startTime));
            ps.setTimestamp(6, Timestamp.valueOf(endTime));
            if (createdBy == null) {
                ps.setNull(7, java.sql.Types.BIGINT);
            } else {
                ps.setLong(7, createdBy);
            }
            return ps;
        }, keyHolder);
        return keyHolder.getKey().longValue();
    }

    private void insertResourceOccupancy(
            Long sessionId,
            String resourceType,
            Long resourceId,
            LocalDateTime startTime,
            LocalDateTime endTime
    ) {
        jdbcTemplate.update(
                """
                INSERT INTO resource_occupancy (session_id, resource_type, resource_id, start_time, end_time, status)
                VALUES (?, ?, ?, ?, ?, 'ACTIVE')
                """,
                sessionId, resourceType, resourceId, Timestamp.valueOf(startTime), Timestamp.valueOf(endTime)
        );
    }

    private Long insertReservation(
            Long sessionId,
            Long memberId,
            String reservationType,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String memberRemark
    ) {
        String reservationNo = generateReservationNo();
        String activeUniqueKey = memberId + "_" + sessionId;
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    """
                    INSERT INTO reservation (
                        reservation_no, session_id, member_id, reservation_type,
                        start_time, end_time, status, active_unique_key,
                        attendance_status, member_remark
                    ) VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE', ?, 'UNRECORDED', ?)
                    """,
                    Statement.RETURN_GENERATED_KEYS
            );
            ps.setString(1, reservationNo);
            ps.setLong(2, sessionId);
            ps.setLong(3, memberId);
            ps.setString(4, reservationType);
            ps.setTimestamp(5, Timestamp.valueOf(startTime));
            ps.setTimestamp(6, Timestamp.valueOf(endTime));
            ps.setString(7, activeUniqueKey);
            ps.setString(8, memberRemark);
            return ps;
        }, keyHolder);
        return keyHolder.getKey().longValue();
    }

    private String baseReservationSelectSql() {
        return """
                SELECT r.id, r.reservation_no, r.session_id, r.member_id, r.reservation_type,
                       r.start_time, r.end_time, r.status, r.attendance_status, r.member_remark,
                       r.cancel_reason_code, r.cancel_reason, r.cancelled_at, r.created_at,
                       bs.title AS session_title, bs.session_status, bs.teaching_status,
                       bs.capacity, bs.booked_count,
                       bs.coach_id, c.name AS coach_name,
                       bs.venue_id, v.name AS venue_name
                FROM reservation r
                INNER JOIN booking_session bs ON bs.id = r.session_id
                LEFT JOIN coach_profile c ON c.id = bs.coach_id
                LEFT JOIN venue v ON v.id = bs.venue_id
                """;
    }

    private Map<String, Object> mapReservationRow(ResultSet rs, LocalDateTime now, int cancelCutoff) throws SQLException {
        LocalDateTime start = rs.getTimestamp("start_time").toLocalDateTime();
        LocalDateTime end = rs.getTimestamp("end_time").toLocalDateTime();
        String status = rs.getString("status");
        String sessionStatus = rs.getString("session_status");
        String teachingStatus = rs.getString("teaching_status");
        String attendanceStatus = rs.getString("attendance_status");

        boolean cancellable = "ACTIVE".equals(status)
                && "PUBLISHED".equals(sessionStatus)
                && "PENDING".equals(teachingStatus)
                && "UNRECORDED".equals(attendanceStatus)
                && !now.plusMinutes(cancelCutoff).isAfter(start);

        String displayStage;
        if ("CANCELLED".equals(status)) {
            displayStage = "CANCELLED";
        } else if ("FINISHED".equals(sessionStatus) || "COMPLETED".equals(teachingStatus) || !end.isAfter(now)) {
            displayStage = "ENDED";
        } else {
            displayStage = "UPCOMING";
        }

        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", rs.getLong("id"));
        row.put("reservationNo", rs.getString("reservation_no"));
        row.put("sessionId", rs.getLong("session_id"));
        row.put("memberId", rs.getLong("member_id"));
        row.put("reservationType", rs.getString("reservation_type"));
        row.put("title", rs.getString("session_title"));
        row.put("coachId", rs.getObject("coach_id") != null ? rs.getLong("coach_id") : null);
        row.put("coachName", rs.getString("coach_name"));
        row.put("venueId", rs.getObject("venue_id") != null ? rs.getLong("venue_id") : null);
        row.put("venueName", rs.getString("venue_name"));
        row.put("startTime", start.toString());
        row.put("endTime", end.toString());
        row.put("status", status);
        row.put("displayStage", displayStage);
        row.put("sessionStatus", sessionStatus);
        row.put("teachingStatus", teachingStatus);
        row.put("attendanceStatus", attendanceStatus);
        row.put("capacity", rs.getInt("capacity"));
        row.put("bookedCount", rs.getInt("booked_count"));
        row.put("memberRemark", rs.getString("member_remark"));
        row.put("cancelReasonCode", rs.getString("cancel_reason_code"));
        row.put("cancelReason", rs.getString("cancel_reason"));
        row.put("cancelledAt", rs.getTimestamp("cancelled_at") != null ? rs.getTimestamp("cancelled_at").toLocalDateTime().toString() : null);
        row.put("cancelDeadline", start.minusMinutes(cancelCutoff).toString());
        row.put("cancellable", cancellable);
        row.put("createdAt", rs.getTimestamp("created_at").toLocalDateTime().toString());
        return row;
    }

    private Long requireBoundMemberId(AuthUser current) {
        if (current == null || !current.hasRole("MEMBER") || current.memberProfileId() == null) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "仅已绑定会员档案的账号可执行该操作");
        }
        return current.memberProfileId();
    }

    private String normalizeReservationType(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "预约类型不能为空");
        }
        String value = raw.trim().toUpperCase();
        if (!RESERVATION_TYPES.contains(value)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "无效的预约类型：" + raw);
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
            throw new BusinessException(ErrorCode.BAD_REQUEST, "单次预约不支持跨日时段");
        }
    }

    private String computeRequestHash(
            String type,
            Long sessionId,
            Long coachId,
            Long venueId,
            LocalDateTime startTime,
            LocalDateTime endTime
    ) {
        String canonical = String.join("|",
                type,
                String.valueOf(sessionId),
                String.valueOf(coachId),
                String.valueOf(venueId),
                String.valueOf(startTime),
                String.valueOf(endTime)
        );
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    private String generateReservationNo() {
        LocalDateTime now = LocalDateTime.now(storeConfigService.getStoreZone());
        int seq = Math.floorMod(RES_SEQ.incrementAndGet(), 10000);
        int rand = ThreadLocalRandom.current().nextInt(100, 999);
        return "R" + now.format(RES_NO_FMT) + String.format("%04d", seq) + rand;
    }

    private record MemberLockState(Long id, String status, LocalDate validUntil) {
    }

    private record ResourceLockState(Long id, String name, String status) {
    }

    private record SessionSnapshot(Long id, String sessionType, Long coachId, Long venueId) {
    }

    private record SessionLockState(
            Long id,
            String sessionType,
            Long coachId,
            Long venueId,
            LocalDateTime startTime,
            LocalDateTime endTime,
            int capacity,
            int bookedCount,
            String sessionStatus,
            String teachingStatus
    ) {
    }

    private record ReservationSnapshot(Long id, Long memberId, Long sessionId, Long coachId, Long venueId) {
    }

    private record ReservationLockState(
            Long id,
            Long sessionId,
            Long memberId,
            String reservationType,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String status,
            String attendanceStatus
    ) {
    }
}
