package com.gymbooking.acceptance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 交接文档第 10 节 A01–A19 真实 MySQL 自动化验收测试套件（含多线程并发、权限隔离与事务回滚验证）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@TestMethodOrder(MethodOrderer.MethodName.class)
class AcceptanceA01ToA19IntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String adminToken;
    private String coach1Token;
    private String coach2Token;
    private String member1Token;
    private String member2Token;
    private String member3Token;

    @BeforeEach
    void setUp() throws Exception {
        adminToken = login("dev_admin_001");
        coach1Token = login("dev_coach_001");
        coach2Token = login("dev_coach_002");
        member1Token = login("dev_member_001");
        member2Token = login("dev_member_002");
        member3Token = login("dev_member_003");
    }

    @Test
    void a01_a04_a12_validBookingMultiMemberGroupClassAndAdjacentSlotsShouldSucceed() throws Exception {
        TestEnv env = createIsolatedEnv(LocalDate.now().plusDays(4));
        try {
            // A01: 三类有效预约成功并核对数据库
            long groupSessionId = publishGroupClass(env, 19, 0, 20, 0, 10);

            JsonNode grpM1 = bookSuccess(member1Token, Map.of(
                    "reservationType", "GROUP_CLASS",
                    "sessionId", groupSessionId,
                    "idempotencyKey", "a01-grp1-" + env.tag
            ));
            env.resIds.add(grpM1.path("id").asLong());

            // A04: 团课容量 10，第二位会员报名必须成功，且资源占用仍为 2 条（不因教练已有一人被拒）
            JsonNode grpM2 = bookSuccess(member2Token, Map.of(
                    "reservationType", "GROUP_CLASS",
                    "sessionId", groupSessionId,
                    "idempotencyKey", "a04-grp2-" + env.tag
            ));
            env.resIds.add(grpM2.path("id").asLong());

            assertThat(queryInt("SELECT booked_count FROM booking_session WHERE id = ?", groupSessionId)).isEqualTo(2);
            assertThat(queryInt("SELECT COUNT(*) FROM reservation WHERE session_id = ? AND status = 'ACTIVE'", groupSessionId)).isEqualTo(2);
            assertThat(queryInt("SELECT COUNT(*) FROM resource_occupancy WHERE session_id = ? AND status = 'ACTIVE'", groupSessionId)).isEqualTo(2);

            // A12: 19:00-20:00 后安排 20:00-21:00，同一会员/同一教练/同一场地相邻时段均允许
            JsonNode adjPt = bookSuccess(member1Token, Map.of(
                    "reservationType", "PRIVATE_TRAINING",
                    "coachId", env.coachId,
                    "startTime", env.date.atTime(20, 0).toString(),
                    "endTime", env.date.atTime(21, 0).toString(),
                    "idempotencyKey", "a12-pt-" + env.tag
            ));
            env.resIds.add(adjPt.path("id").asLong());
            env.sessionIds.add(adjPt.path("sessionId").asLong());

            JsonNode adjVenue = bookSuccess(member2Token, Map.of(
                    "reservationType", "VENUE_BOOKING",
                    "venueId", env.venueId,
                    "startTime", env.date.atTime(20, 0).toString(),
                    "endTime", env.date.atTime(21, 0).toString(),
                    "idempotencyKey", "a12-venue-" + env.tag
            ));
            env.resIds.add(adjVenue.path("id").asLong());
            env.sessionIds.add(adjVenue.path("sessionId").asLong());

            assertThat(queryInt("SELECT COUNT(*) FROM resource_occupancy WHERE session_id = ? AND status = 'ACTIVE'", adjPt.path("sessionId").asLong())).isEqualTo(1);
            assertThat(queryInt("SELECT COUNT(*) FROM resource_occupancy WHERE session_id = ? AND status = 'ACTIVE'", adjVenue.path("sessionId").asLong())).isEqualTo(1);
        } finally {
            cleanupEnv(env);
        }
    }

    @Test
    void a02_a03_crossTypeCoachAndVenueOverlapShouldBeRejected() throws Exception {
        TestEnv env = createIsolatedEnv(LocalDate.now().plusDays(4));
        try {
            // A02: 教练已有一对一 (14:00-15:00)，再约重叠一对一 (14:30-15:30) 或发布重叠团课均被拒绝
            JsonNode pt = bookSuccess(member1Token, Map.of(
                    "reservationType", "PRIVATE_TRAINING",
                    "coachId", env.coachId,
                    "startTime", env.date.atTime(14, 0).toString(),
                    "endTime", env.date.atTime(15, 0).toString(),
                    "idempotencyKey", "a02-pt-" + env.tag
            ));
            env.resIds.add(pt.path("id").asLong());
            env.sessionIds.add(pt.path("sessionId").asLong());

            mockMvc.perform(post("/api/reservations")
                            .header("Authorization", "Bearer " + member2Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reservationType", "PRIVATE_TRAINING",
                                    "coachId", env.coachId,
                                    "startTime", env.date.atTime(14, 30).toString(),
                                    "endTime", env.date.atTime(15, 30).toString(),
                                    "idempotencyKey", "a02-pt-conflict-" + env.tag
                            ))))
                    .andExpect(status().isConflict());

            long draftConflictId = adminPostAndExtractId("/api/admin/class-sessions", Map.of(
                    "courseTemplateId", env.templateId,
                    "coachId", env.coachId,
                    "venueId", env.venueId,
                    "startTime", env.date.atTime(14, 30).toString(),
                    "endTime", env.date.atTime(15, 30).toString(),
                    "capacity", 8,
                    "publishImmediately", false
            ));
            env.sessionIds.add(draftConflictId);

            mockMvc.perform(post("/api/admin/class-sessions/" + draftConflictId + "/publish")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isConflict());

            // A03: 教练已有团课 (16:00-17:00) 且尚无人报名 (booked_count=0)，预约重叠一对一必须拒绝
            long emptyGroupId = publishGroupClass(env, 16, 0, 17, 0, 8);
            assertThat(queryInt("SELECT booked_count FROM booking_session WHERE id = ?", emptyGroupId)).isZero();

            mockMvc.perform(post("/api/reservations")
                            .header("Authorization", "Bearer " + member2Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reservationType", "PRIVATE_TRAINING",
                                    "coachId", env.coachId,
                                    "startTime", env.date.atTime(16, 0).toString(),
                                    "endTime", env.date.atTime(17, 0).toString(),
                                    "idempotencyKey", "a03-pt-vs-empty-grp-" + env.tag
                            ))))
                    .andExpect(status().isConflict());
        } finally {
            cleanupEnv(env);
        }
    }

    @Test
    void a05_concurrentBookingLastGroupClassSeatShouldNeverOversell() throws Exception {
        TestEnv env = createIsolatedEnv(LocalDate.now().plusDays(4));
        try {
            // 容量 2，先由会员 3 占去 1 席，剩余 1 名额，会员 1 与会员 2 真实多线程并发抢最后 1 席
            long groupSessionId = publishGroupClass(env, 15, 0, 16, 0, 2);
            JsonNode first = bookSuccess(member3Token, Map.of(
                    "reservationType", "GROUP_CLASS",
                    "sessionId", groupSessionId,
                    "idempotencyKey", "a05-first-" + env.tag
            ));
            env.resIds.add(first.path("id").asLong());

            List<Integer> statuses = runConcurrently(List.of(
                    () -> postReservationStatus(member1Token, Map.of(
                            "reservationType", "GROUP_CLASS",
                            "sessionId", groupSessionId,
                            "idempotencyKey", "a05-race-m1-" + env.tag
                    ), env.resIds, env.sessionIds),
                    () -> postReservationStatus(member2Token, Map.of(
                            "reservationType", "GROUP_CLASS",
                            "sessionId", groupSessionId,
                            "idempotencyKey", "a05-race-m2-" + env.tag
                    ), env.resIds, env.sessionIds)
            ));

            long okCount = statuses.stream().filter(s -> s == 200).count();
            long conflictCount = statuses.stream().filter(s -> s == 409).count();
            assertThat(okCount).isEqualTo(1);
            assertThat(conflictCount).isEqualTo(1);

            // 验证数据库最终一致性：严禁超卖
            assertThat(queryInt("SELECT booked_count FROM booking_session WHERE id = ?", groupSessionId)).isEqualTo(2);
            assertThat(queryInt("SELECT COUNT(*) FROM reservation WHERE session_id = ? AND status = 'ACTIVE'", groupSessionId)).isEqualTo(2);
        } finally {
            cleanupEnv(env);
        }
    }

    @Test
    void a06_concurrentBookingSameCoachAndExclusiveVenueShouldAllowOnlyOne() throws Exception {
        TestEnv env = createIsolatedEnv(LocalDate.now().plusDays(4));
        try {
            // 1) 三位会员多线程并发抢同一教练重叠一对一（10:00-11:00 vs 10:30-11:30 vs 10:00-11:00）
            List<Integer> coachRace = runConcurrently(List.of(
                    () -> postReservationStatus(member1Token, Map.of(
                            "reservationType", "PRIVATE_TRAINING",
                            "coachId", env.coachId,
                            "startTime", env.date.atTime(10, 0).toString(),
                            "endTime", env.date.atTime(11, 0).toString(),
                            "idempotencyKey", "a06-c-m1-" + env.tag
                    ), env.resIds, env.sessionIds),
                    () -> postReservationStatus(member2Token, Map.of(
                            "reservationType", "PRIVATE_TRAINING",
                            "coachId", env.coachId,
                            "startTime", env.date.atTime(10, 30).toString(),
                            "endTime", env.date.atTime(11, 30).toString(),
                            "idempotencyKey", "a06-c-m2-" + env.tag
                    ), env.resIds, env.sessionIds),
                    () -> postReservationStatus(member3Token, Map.of(
                            "reservationType", "PRIVATE_TRAINING",
                            "coachId", env.coachId,
                            "startTime", env.date.atTime(10, 0).toString(),
                            "endTime", env.date.atTime(11, 0).toString(),
                            "idempotencyKey", "a06-c-m3-" + env.tag
                    ), env.resIds, env.sessionIds)
            ));
            assertThat(coachRace.stream().filter(s -> s == 200).count()).isEqualTo(1);
            assertThat(coachRace.stream().filter(s -> s == 409).count()).isEqualTo(2);
            assertThat(queryInt(
                    "SELECT COUNT(*) FROM resource_occupancy WHERE resource_type = 'COACH' AND resource_id = ? AND status = 'ACTIVE'",
                    env.coachId
            )).isEqualTo(1);

            // 2) 两位会员多线程并发抢同一独占场地重叠时段（13:00-14:00 vs 13:30-14:30）
            List<Integer> venueRace = runConcurrently(List.of(
                    () -> postReservationStatus(member1Token, Map.of(
                            "reservationType", "VENUE_BOOKING",
                            "venueId", env.venueId,
                            "startTime", env.date.atTime(13, 0).toString(),
                            "endTime", env.date.atTime(14, 0).toString(),
                            "idempotencyKey", "a06-v-m1-" + env.tag
                    ), env.resIds, env.sessionIds),
                    () -> postReservationStatus(member2Token, Map.of(
                            "reservationType", "VENUE_BOOKING",
                            "venueId", env.venueId,
                            "startTime", env.date.atTime(13, 30).toString(),
                            "endTime", env.date.atTime(14, 30).toString(),
                            "idempotencyKey", "a06-v-m2-" + env.tag
                    ), env.resIds, env.sessionIds)
            ));
            assertThat(venueRace.stream().filter(s -> s == 200).count()).isEqualTo(1);
            assertThat(venueRace.stream().filter(s -> s == 409).count()).isEqualTo(1);
            assertThat(queryInt(
                    "SELECT COUNT(*) FROM resource_occupancy WHERE resource_type = 'VENUE' AND resource_id = ? AND status = 'ACTIVE'",
                    env.venueId
            )).isEqualTo(1);
        } finally {
            cleanupEnv(env);
        }
    }

    @Test
    void a07_a08_sameMemberConcurrentOverlapAndIdempotentRetryShouldStayConsistent() throws Exception {
        TestEnv env = createIsolatedEnv(LocalDate.now().plusDays(4));
        try {
            // A07: 同一会员并发提交重叠的两类预约（一对一 + 场地），只允许一项生效
            List<Integer> selfRace = runConcurrently(List.of(
                    () -> postReservationStatus(member1Token, Map.of(
                            "reservationType", "PRIVATE_TRAINING",
                            "coachId", env.coachId,
                            "startTime", env.date.atTime(11, 0).toString(),
                            "endTime", env.date.atTime(12, 0).toString(),
                            "idempotencyKey", "a07-pt-" + env.tag
                    ), env.resIds, env.sessionIds),
                    () -> postReservationStatus(member1Token, Map.of(
                            "reservationType", "VENUE_BOOKING",
                            "venueId", env.venueId,
                            "startTime", env.date.atTime(11, 0).toString(),
                            "endTime", env.date.atTime(12, 0).toString(),
                            "idempotencyKey", "a07-venue-" + env.tag
                    ), env.resIds, env.sessionIds)
            ));
            assertThat(selfRace.stream().filter(s -> s == 200).count()).isEqualTo(1);
            assertThat(selfRace.stream().filter(s -> s == 409).count()).isEqualTo(1);
            assertThat(queryInt(
                    "SELECT COUNT(*) FROM reservation WHERE member_id = 1 AND status = 'ACTIVE' AND start_time = ?",
                    Timestamp.valueOf(env.date.atTime(11, 0))
            )).isEqualTo(1);

            // A08: 同一请求并发重试 3 次（同键同参）只生成 1 条预约、只占 1 个名额；同键不同参被拒
            long groupSessionId = publishGroupClass(env, 17, 0, 18, 0, 5);
            String retryKey = "a08-retry-" + env.tag;
            List<Long> returnedIds = runConcurrently(List.of(
                    () -> postReservationExtractId(member2Token, Map.of(
                            "reservationType", "GROUP_CLASS",
                            "sessionId", groupSessionId,
                            "idempotencyKey", retryKey
                    )),
                    () -> postReservationExtractId(member2Token, Map.of(
                            "reservationType", "GROUP_CLASS",
                            "sessionId", groupSessionId,
                            "idempotencyKey", retryKey
                    )),
                    () -> postReservationExtractId(member2Token, Map.of(
                            "reservationType", "GROUP_CLASS",
                            "sessionId", groupSessionId,
                            "idempotencyKey", retryKey
                    ))
            ));
            assertThat(returnedIds).hasSize(3);
            assertThat(returnedIds.stream().distinct().count()).isEqualTo(1);
            env.resIds.add(returnedIds.get(0));
            assertThat(queryInt("SELECT booked_count FROM booking_session WHERE id = ?", groupSessionId)).isEqualTo(1);

            // 同键不同参必须拒绝
            mockMvc.perform(post("/api/reservations")
                            .header("Authorization", "Bearer " + member2Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reservationType", "VENUE_BOOKING",
                                    "venueId", env.venueId,
                                    "startTime", env.date.atTime(18, 0).toString(),
                                    "endTime", env.date.atTime(19, 0).toString(),
                                    "idempotencyKey", retryKey
                            ))))
                    .andExpect(status().isConflict());
        } finally {
            cleanupEnv(env);
        }
    }

    @Test
    void a09_a10_a11_cancelCutoffIdempotencyGroupSeatReleaseAndSessionCascadeShouldWork() throws Exception {
        TestEnv env = createIsolatedEnv(LocalDate.now().plusDays(4));
        try {
            // A10 + A09: 会员取消团课仅释放名额，不释放教练/场地占用；重复取消幂等
            long groupId = publishGroupClass(env, 14, 0, 15, 0, 5);
            long gRes1 = bookSuccess(member1Token, Map.of(
                    "reservationType", "GROUP_CLASS",
                    "sessionId", groupId,
                    "idempotencyKey", "a10-m1-" + env.tag
            )).path("id").asLong();
            long gRes2 = bookSuccess(member2Token, Map.of(
                    "reservationType", "GROUP_CLASS",
                    "sessionId", groupId,
                    "idempotencyKey", "a10-m2-" + env.tag
            )).path("id").asLong();
            env.resIds.add(gRes1);
            env.resIds.add(gRes2);

            mockMvc.perform(post("/api/me/reservations/" + gRes1 + "/cancel")
                            .header("Authorization", "Bearer " + member1Token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.alreadyCancelled").value(false));
            mockMvc.perform(post("/api/me/reservations/" + gRes1 + "/cancel")
                            .header("Authorization", "Bearer " + member1Token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.alreadyCancelled").value(true));

            assertThat(queryInt("SELECT booked_count FROM booking_session WHERE id = ?", groupId)).isEqualTo(1);
            assertThat(queryInt("SELECT COUNT(*) FROM resource_occupancy WHERE session_id = ? AND status = 'ACTIVE'", groupId)).isEqualTo(2);

            // A09 超时取消：将团课开始时间调为 30 分钟后（小于默认 120 分钟取消截止），会员 2 取消应被拒绝
            LocalDateTime soonStart = LocalDateTime.now().plusMinutes(30);
            LocalDateTime soonEnd = soonStart.plusHours(1);
            jdbcTemplate.update(
                    "UPDATE booking_session SET start_time = ?, end_time = ? WHERE id = ?",
                    Timestamp.valueOf(soonStart), Timestamp.valueOf(soonEnd), groupId
            );
            jdbcTemplate.update(
                    "UPDATE reservation SET start_time = ?, end_time = ? WHERE id = ?",
                    Timestamp.valueOf(soonStart), Timestamp.valueOf(soonEnd), gRes2
            );
            mockMvc.perform(post("/api/me/reservations/" + gRes2 + "/cancel")
                            .header("Authorization", "Bearer " + member2Token))
                    .andExpect(status().isConflict());
            assertThat(jdbcTemplate.queryForObject("SELECT status FROM reservation WHERE id = ?", String.class, gRes2))
                    .isEqualTo("ACTIVE");

            // A11: 管理员取消整场团课，联动取消剩余有效报名并释放教练/场地占用，写入审计日志
            mockMvc.perform(post("/api/admin/class-sessions/" + groupId + "/cancel")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reasonCode", "VENUE_MAINTENANCE",
                                    "reason", "操房设备临时检修整场取消"
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.sessionStatus").value("CANCELLED"))
                    .andExpect(jsonPath("$.data.bookedCount").value(0))
                    .andExpect(jsonPath("$.data.releasedOccupancies").value(2))
                    .andExpect(jsonPath("$.data.cancelledReservations").value(1));

            assertThat(queryInt("SELECT COUNT(*) FROM resource_occupancy WHERE session_id = ? AND status = 'ACTIVE'", groupId)).isZero();
            assertThat(jdbcTemplate.queryForObject("SELECT status FROM reservation WHERE id = ?", String.class, gRes2))
                    .isEqualTo("CANCELLED");
            assertThat(queryInt(
                    "SELECT COUNT(*) FROM audit_log WHERE action = 'ADMIN_CANCEL_SESSION' AND target_id = ?",
                    String.valueOf(groupId)
            )).isGreaterThanOrEqualTo(1);
        } finally {
            cleanupEnv(env);
        }
    }

    @Test
    void a13_a14_a15_roleIsolationAndIdTamperingShouldBeStrictlyRejected() throws Exception {
        TestEnv env = createIsolatedEnv(LocalDate.now().plusDays(4));
        try {
            // A13: 会员请求体夹带他人 memberId，服务端强制按 Token 归属会员 1；会员 2 改 ID 查/取消返回 403
            JsonNode booked = bookSuccess(member1Token, Map.of(
                    "reservationType", "VENUE_BOOKING",
                    "venueId", env.venueId,
                    "memberId", 2L,
                    "startTime", env.date.atTime(10, 0).toString(),
                    "endTime", env.date.atTime(11, 0).toString(),
                    "idempotencyKey", "a13-tamper-" + env.tag
            ));
            long m1ResId = booked.path("id").asLong();
            env.resIds.add(m1ResId);
            env.sessionIds.add(booked.path("sessionId").asLong());
            assertThat(booked.path("memberId").asLong()).isEqualTo(1L);

            mockMvc.perform(get("/api/me/reservations/" + m1ResId)
                            .header("Authorization", "Bearer " + member2Token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/me/reservations/" + m1ResId + "/cancel")
                            .header("Authorization", "Bearer " + member2Token))
                    .andExpect(status().isForbidden());

            // A15: 会员调用教练与管理员接口 -> 403；教练调用管理员接口 -> 403
            mockMvc.perform(get("/api/coach/schedule").header("Authorization", "Bearer " + member1Token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/admin/members").header("Authorization", "Bearer " + member1Token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/admin/reservations").header("Authorization", "Bearer " + member1Token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/admin/reservations").header("Authorization", "Bearer " + coach1Token))
                    .andExpect(status().isForbidden());

            // A14: 教练 2 访问教练 1 负责的演示团课 (id=1) 名单或完成授课 -> 403；教练 1 访问正常 -> 200
            mockMvc.perform(get("/api/coach/sessions/1/members").header("Authorization", "Bearer " + coach2Token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/coach/sessions/1/complete").header("Authorization", "Bearer " + coach2Token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/coach/sessions/1/members").header("Authorization", "Bearer " + coach1Token))
                    .andExpect(status().isOk());
        } finally {
            cleanupEnv(env);
        }
    }

    @Test
    void a16_a17_multiMemberAttendanceTeachingCompletionAndTimeStateGuardsShouldHold() throws Exception {
        LocalDate date = LocalDate.now().plusDays(6);
        long tag = System.currentTimeMillis() % 100000;
        long coachSlotId = adminPostAndExtractId("/api/admin/coach-slots", Map.of(
                "coachId", 1L,
                "startTime", date.atTime(9, 0).toString(),
                "endTime", date.atTime(15, 0).toString()
        ));
        long venueSlotId = adminPostAndExtractId("/api/admin/venue-slots", Map.of(
                "venueId", 3L,
                "startTime", date.atTime(9, 0).toString(),
                "endTime", date.atTime(15, 0).toString()
        ));
        List<Long> resIds = new ArrayList<>();
        List<Long> sessionIds = new ArrayList<>();

        try {
            long groupId = adminPostAndExtractId("/api/admin/class-sessions", Map.of(
                    "courseTemplateId", 1L,
                    "title", "A16验收团课-" + tag,
                    "coachId", 1L,
                    "venueId", 3L,
                    "startTime", date.atTime(10, 0).toString(),
                    "endTime", date.atTime(11, 0).toString(),
                    "capacity", 5,
                    "publishImmediately", true
            ));
            sessionIds.add(groupId);

            long res1 = bookSuccess(member1Token, Map.of(
                    "reservationType", "GROUP_CLASS",
                    "sessionId", groupId,
                    "idempotencyKey", "a16-m1-" + tag
            )).path("id").asLong();
            long res2 = bookSuccess(member2Token, Map.of(
                    "reservationType", "GROUP_CLASS",
                    "sessionId", groupId,
                    "idempotencyKey", "a16-m2-" + tag
            )).path("id").asLong();
            long res3Cancelled = bookSuccess(member3Token, Map.of(
                    "reservationType", "GROUP_CLASS",
                    "sessionId", groupId,
                    "idempotencyKey", "a16-m3-" + tag
            )).path("id").asLong();
            resIds.addAll(List.of(res1, res2, res3Cancelled));

            // 会员 3 取消报名
            mockMvc.perform(post("/api/me/reservations/" + res3Cancelled + "/cancel")
                            .header("Authorization", "Bearer " + member3Token))
                    .andExpect(status().isOk());

            // A17: 提前完成授课被拒绝
            mockMvc.perform(post("/api/coach/sessions/" + groupId + "/complete")
                            .header("Authorization", "Bearer " + coach1Token))
                    .andExpect(status().isConflict());

            // 调至已结束时段
            LocalDateTime pastStart = LocalDateTime.now().minusHours(2);
            LocalDateTime pastEnd = LocalDateTime.now().minusHours(1);
            jdbcTemplate.update(
                    "UPDATE booking_session SET start_time = ?, end_time = ? WHERE id = ?",
                    Timestamp.valueOf(pastStart), Timestamp.valueOf(pastEnd), groupId
            );
            jdbcTemplate.update(
                    "UPDATE reservation SET start_time = ?, end_time = ? WHERE session_id = ?",
                    Timestamp.valueOf(pastStart), Timestamp.valueOf(pastEnd), groupId
            );

            // A17: 已取消的会员 3 预约不可登记到课
            mockMvc.perform(put("/api/coach/reservations/" + res3Cancelled + "/attendance")
                            .header("Authorization", "Bearer " + coach1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("attendanceStatus", "ATTENDED"))))
                    .andExpect(status().isConflict());

            // A16: 团课多人独立到课登记 + 授课完成 + 会员仅见本人记录
            mockMvc.perform(put("/api/coach/reservations/" + res1 + "/attendance")
                            .header("Authorization", "Bearer " + coach1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("attendanceStatus", "ATTENDED"))))
                    .andExpect(status().isOk());
            mockMvc.perform(put("/api/coach/reservations/" + res2 + "/attendance")
                            .header("Authorization", "Bearer " + coach1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("attendanceStatus", "ABSENT"))))
                    .andExpect(status().isOk());

            mockMvc.perform(post("/api/coach/sessions/" + groupId + "/complete")
                            .header("Authorization", "Bearer " + coach1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("summary", "A16验收授课完成"))))
                    .andExpect(status().isOk());

            // A17: 重复完成授课被拒绝，且数据库仅 1 条 teaching_record
            mockMvc.perform(post("/api/coach/sessions/" + groupId + "/complete")
                            .header("Authorization", "Bearer " + coach1Token))
                    .andExpect(status().isConflict());
            assertThat(queryInt("SELECT COUNT(*) FROM teaching_record WHERE session_id = ?", groupId)).isEqualTo(1);

            // 会员 1 只看本人 ATTENDED，不看会员 2
            MvcResult m1Rec = mockMvc.perform(get("/api/me/training-records").header("Authorization", "Bearer " + member1Token))
                    .andExpect(status().isOk()).andReturn();
            JsonNode m1Items = objectMapper.readTree(m1Rec.getResponse().getContentAsString()).path("data").path("items");
            assertThat(hasReservation(m1Items, res1, "ATTENDED")).isTrue();
            assertThat(hasReservation(m1Items, res2, null)).isFalse();
        } finally {
            jdbcTemplate.update("DELETE FROM idempotency_record WHERE idempotency_key LIKE ?", "%" + tag);
            for (Long sid : sessionIds) {
                jdbcTemplate.update("DELETE FROM teaching_record WHERE session_id = ?", sid);
            }
            for (Long rid : resIds) {
                jdbcTemplate.update("DELETE FROM reservation WHERE id = ?", rid);
            }
            for (Long sid : sessionIds) {
                jdbcTemplate.update("DELETE FROM booking_session WHERE id = ?", sid);
            }
            jdbcTemplate.update("DELETE FROM coach_available_slot WHERE id = ?", coachSlotId);
            jdbcTemplate.update("DELETE FROM venue_open_slot WHERE id = ?", venueSlotId);
        }
    }

    @Test
    void a18_stateChangeBetweenQueryAndSubmitShouldRevalidateAndKeepExistingBookings() throws Exception {
        TestEnv env = createIsolatedEnv(LocalDate.now().plusDays(4));
        try {
            // 1. 先由会员 1 预约一个场地时段 10:00-11:00（作为已有记录）
            JsonNode existing = bookSuccess(member1Token, Map.of(
                    "reservationType", "VENUE_BOOKING",
                    "venueId", env.venueId,
                    "startTime", env.date.atTime(10, 0).toString(),
                    "endTime", env.date.atTime(11, 0).toString(),
                    "idempotencyKey", "a18-existing-" + env.tag
            ));
            long existingResId = existing.path("id").asLong();
            env.resIds.add(existingResId);
            env.sessionIds.add(existing.path("sessionId").asLong());

            // 2. 查询时 11:00-12:00 显示可约
            MvcResult slotsRes = mockMvc.perform(get("/api/venues/" + env.venueId + "/slots")
                            .param("date", env.date.toString()))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode slots = objectMapper.readTree(slotsRes.getResponse().getContentAsString()).path("data").path("slots");
            boolean slot11AvailableBefore = false;
            for (JsonNode s : slots) {
                if (env.date.atTime(11, 0).toString().equals(s.path("startTime").asText())) {
                    slot11AvailableBefore = s.path("available").asBoolean();
                }
            }
            assertThat(slot11AvailableBefore).isTrue();

            // 3. 提交前管理员停用该场地 -> 新提交必须被服务端实时校验拒绝，且已有预约不被静默删除
            mockMvc.perform(put("/api/admin/venues/" + env.venueId)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("status", "DISABLED"))))
                    .andExpect(status().isOk());

            mockMvc.perform(post("/api/reservations")
                            .header("Authorization", "Bearer " + member2Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reservationType", "VENUE_BOOKING",
                                    "venueId", env.venueId,
                                    "startTime", env.date.atTime(11, 0).toString(),
                                    "endTime", env.date.atTime(12, 0).toString(),
                                    "idempotencyKey", "a18-after-disable-" + env.tag
                            ))))
                    .andExpect(status().isConflict());

            assertThat(jdbcTemplate.queryForObject("SELECT status FROM reservation WHERE id = ?", String.class, existingResId))
                    .isEqualTo("ACTIVE");

            // 4. 会员 3 有效期在提交前变为已过期 -> 服务端重新校验拒绝新建预约
            LocalDate oldValidUntil = jdbcTemplate.queryForObject(
                    "SELECT valid_until FROM member_profile WHERE id = 3", LocalDate.class
            );
            try {
                mockMvc.perform(put("/api/admin/members/3")
                                .header("Authorization", "Bearer " + adminToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of(
                                        "validUntil", LocalDate.now().minusDays(1).toString()
                                ))))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.effectiveStatus").value("EXPIRED"));

                mockMvc.perform(post("/api/reservations")
                                .header("Authorization", "Bearer " + member3Token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of(
                                        "reservationType", "PRIVATE_TRAINING",
                                        "coachId", env.coachId,
                                        "startTime", env.date.atTime(11, 0).toString(),
                                        "endTime", env.date.atTime(12, 0).toString(),
                                        "idempotencyKey", "a18-expired-" + env.tag
                                ))))
                        .andExpect(status().isForbidden());
            } finally {
                jdbcTemplate.update("UPDATE member_profile SET valid_until = ? WHERE id = 3", java.sql.Date.valueOf(oldValidUntil));
            }
        } finally {
            cleanupEnv(env);
        }
    }

    @Test
    void a19_databaseWriteFailureShouldRollbackEntireTransactionWithoutPartialState() throws Exception {
        TestEnv env = createIsolatedEnv(LocalDate.now().plusDays(4));
        try {
            String oversizedRemark = "X".repeat(320); // 超出 reservation.member_remark VARCHAR(255) 触发真实 MySQL 写入失败

            // 1) 团课：事务内先 UPDATE booking_session.booked_count + 1，后 INSERT reservation 失败 -> 必须整事务回滚
            long groupId = publishGroupClass(env, 14, 0, 15, 0, 5);
            String grpFailKey = "a19-grp-rollback-" + env.tag;
            mockMvc.perform(post("/api/reservations")
                            .header("Authorization", "Bearer " + member1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reservationType", "GROUP_CLASS",
                                    "sessionId", groupId,
                                    "idempotencyKey", grpFailKey,
                                    "memberRemark", oversizedRemark
                            ))))
                    .andExpect(status().isInternalServerError());

            assertThat(queryInt("SELECT booked_count FROM booking_session WHERE id = ?", groupId)).isZero();
            assertThat(queryInt("SELECT COUNT(*) FROM reservation WHERE session_id = ?", groupId)).isZero();
            assertThat(queryInt("SELECT COUNT(*) FROM idempotency_record WHERE idempotency_key = ?", grpFailKey)).isZero();

            // 2) 场地独占预约：事务内先 INSERT booking_session 与 resource_occupancy，后 INSERT reservation 失败 -> 必须全量回滚
            String venueFailKey = "a19-venue-rollback-" + env.tag;
            mockMvc.perform(post("/api/reservations")
                            .header("Authorization", "Bearer " + member1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reservationType", "VENUE_BOOKING",
                                    "venueId", env.venueId,
                                    "startTime", env.date.atTime(10, 0).toString(),
                                    "endTime", env.date.atTime(11, 0).toString(),
                                    "idempotencyKey", venueFailKey,
                                    "memberRemark", oversizedRemark
                            ))))
                    .andExpect(status().isInternalServerError());

            assertThat(queryInt(
                    "SELECT COUNT(*) FROM booking_session WHERE session_type = 'VENUE_BOOKING' AND venue_id = ?",
                    env.venueId
            )).isZero();
            assertThat(queryInt(
                    "SELECT COUNT(*) FROM resource_occupancy WHERE resource_type = 'VENUE' AND resource_id = ? AND session_id <> ?",
                    env.venueId, groupId
            )).isZero();
            assertThat(queryInt("SELECT COUNT(*) FROM idempotency_record WHERE idempotency_key = ?", venueFailKey)).isZero();
        } finally {
            cleanupEnv(env);
        }
    }

    // ==================== 辅助工具 ====================

    private <T> List<T> runConcurrently(List<Callable<T>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await(5, TimeUnit.SECONDS);
                    return task.call();
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> f : futures) {
                results.add(f.get(15, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private int postReservationStatus(
            String token,
            Map<String, Object> body,
            List<Long> resCollector,
            List<Long> sessionCollector
    ) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/reservations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andReturn();
        int status = res.getResponse().getStatus();
        if (status == 200) {
            JsonNode data = objectMapper.readTree(res.getResponse().getContentAsString()).path("data");
            synchronized (resCollector) {
                resCollector.add(data.path("id").asLong());
            }
            if (!"GROUP_CLASS".equals(body.get("reservationType"))) {
                synchronized (sessionCollector) {
                    sessionCollector.add(data.path("sessionId").asLong());
                }
            }
        }
        return status;
    }

    private long postReservationExtractId(String token, Map<String, Object> body) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/reservations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("id").asLong();
    }

    private JsonNode bookSuccess(String token, Map<String, Object> body) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/reservations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data");
    }

    private long publishGroupClass(TestEnv env, int startHour, int startMin, int endHour, int endMin, int capacity) throws Exception {
        long sid = adminPostAndExtractId("/api/admin/class-sessions", Map.of(
                "courseTemplateId", env.templateId,
                "coachId", env.coachId,
                "venueId", env.venueId,
                "startTime", env.date.atTime(startHour, startMin).toString(),
                "endTime", env.date.atTime(endHour, endMin).toString(),
                "capacity", capacity,
                "publishImmediately", true
        ));
        env.sessionIds.add(sid);
        return sid;
    }

    private boolean hasReservation(JsonNode items, long reservationId, String expectedAttendance) {
        for (JsonNode item : items) {
            if (item.path("reservationId").asLong() == reservationId) {
                return expectedAttendance == null || expectedAttendance.equals(item.path("attendanceStatus").asText());
            }
        }
        return false;
    }

    private int queryInt(String sql, Object... args) {
        Integer v = jdbcTemplate.queryForObject(sql, Integer.class, args);
        return v != null ? v : 0;
    }

    private TestEnv createIsolatedEnv(LocalDate date) throws Exception {
        String tag = String.valueOf(System.nanoTime() % 1_000_000L);
        long coachId = adminPostAndExtractId("/api/admin/coaches", Map.of(
                "coachNo", "CA" + tag,
                "name", "验收教练" + tag,
                "specialty", "全能验收"
        ));
        long venueId = adminPostAndExtractId("/api/admin/venues", Map.of(
                "venueCode", "VA" + tag,
                "name", "验收房间" + tag,
                "venueType", "STUDIO",
                "capacity", 1
        ));
        long templateId = adminPostAndExtractId("/api/admin/course-templates", Map.of(
                "name", "验收团课模板" + tag,
                "categoryCode", "CARDIO",
                "durationMinutes", 60
        ));
        adminPostAndExtractId("/api/admin/coach-slots", Map.of(
                "coachId", coachId,
                "startTime", date.atTime(9, 0).toString(),
                "endTime", date.atTime(21, 0).toString()
        ));
        adminPostAndExtractId("/api/admin/venue-slots", Map.of(
                "venueId", venueId,
                "startTime", date.atTime(9, 0).toString(),
                "endTime", date.atTime(21, 0).toString()
        ));
        return new TestEnv(tag, date, coachId, venueId, templateId);
    }

    private void cleanupEnv(TestEnv env) {
        jdbcTemplate.update("DELETE FROM idempotency_record WHERE idempotency_key LIKE ?", "%" + env.tag);
        for (Long sid : env.sessionIds) {
            jdbcTemplate.update("DELETE FROM teaching_record WHERE session_id = ?", sid);
        }
        for (Long rid : env.resIds) {
            jdbcTemplate.update("DELETE FROM reservation WHERE id = ?", rid);
        }
        for (Long sid : env.sessionIds) {
            jdbcTemplate.update("DELETE FROM booking_session WHERE id = ?", sid);
        }
        jdbcTemplate.update("DELETE FROM coach_available_slot WHERE coach_id = ?", env.coachId);
        jdbcTemplate.update("DELETE FROM venue_open_slot WHERE venue_id = ?", env.venueId);
        jdbcTemplate.update("DELETE FROM course_template WHERE id = ?", env.templateId);
        jdbcTemplate.update("DELETE FROM coach_profile WHERE id = ?", env.coachId);
        jdbcTemplate.update("DELETE FROM venue WHERE id = ?", env.venueId);
    }

    private String login(String openid) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/dev-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("openid", openid))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("token").asText();
    }

    private long adminPostAndExtractId(String path, Map<String, Object> body) throws Exception {
        MvcResult res = mockMvc.perform(post(path)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("id").asLong();
    }

    private static final class TestEnv {
        final String tag;
        final LocalDate date;
        final long coachId;
        final long venueId;
        final long templateId;
        final List<Long> sessionIds = new ArrayList<>();
        final List<Long> resIds = new ArrayList<>();

        TestEnv(String tag, LocalDate date, long coachId, long venueId, long templateId) {
            this.tag = tag;
            this.date = date;
            this.coachId = coachId;
            this.venueId = venueId;
            this.templateId = templateId;
        }
    }
}
