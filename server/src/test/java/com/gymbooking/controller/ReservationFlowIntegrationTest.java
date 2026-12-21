package com.gymbooking.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class ReservationFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String adminToken;
    private String member1Token;
    private String member2Token;
    private String frozenMemberToken;
    private String expiredMemberToken;

    @BeforeEach
    void setUp() throws Exception {
        adminToken = login("dev_admin_001");
        member1Token = login("dev_member_001");
        member2Token = login("dev_member_002");
        frozenMemberToken = login("dev_member_004");
        expiredMemberToken = login("dev_member_005");
    }

    @Test
    void publicCatalogShouldDeductActualOccupancyAndHideSensitiveFields() throws Exception {
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        ensureTomorrowDemoBaseline(tomorrow);

        // 1. 公开场地列表与时段：明天 19:00-20:00 操房 A (id=3) 已被演示团课占用
        mockMvc.perform(get("/api/venues"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(3)));

        MvcResult venueSlotsRes = mockMvc.perform(get("/api/venues/3/slots")
                        .param("date", tomorrow.toString()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode venueSlots = objectMapper.readTree(venueSlotsRes.getResponse().getContentAsString())
                .path("data").path("slots");
        JsonNode slot19 = findSlotByStart(venueSlots, tomorrow.atTime(19, 0).toString());
        JsonNode slot20 = findSlotByStart(venueSlots, tomorrow.atTime(20, 0).toString());
        assertThat(slot19).isNotNull();
        assertThat(slot19.path("occupied").asBoolean()).isTrue();
        assertThat(slot19.path("available").asBoolean()).isFalse();
        assertThat(slot20).isNotNull();
        assertThat(slot20.path("occupied").asBoolean()).isFalse();
        assertThat(slot20.path("available").asBoolean()).isTrue();

        // 2. 公开教练列表（禁止暴露 phone）及一对一时段（陈志远 id=1 明天 19:00-20:00 已被团课占用）
        MvcResult coachesRes = mockMvc.perform(get("/api/coaches"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode coaches = objectMapper.readTree(coachesRes.getResponse().getContentAsString()).path("data");
        assertThat(coaches.isArray()).isTrue();
        assertThat(coaches.get(0).has("phone")).isFalse();

        MvcResult coachSlotsRes = mockMvc.perform(get("/api/coaches/1/slots")
                        .param("date", tomorrow.toString()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode coachSlots = objectMapper.readTree(coachSlotsRes.getResponse().getContentAsString())
                .path("data").path("slots");
        JsonNode coachSlot19 = findSlotByStart(coachSlots, tomorrow.atTime(19, 0).toString());
        JsonNode coachSlot18 = findSlotByStart(coachSlots, tomorrow.atTime(18, 0).toString());
        assertThat(coachSlot19.path("occupied").asBoolean()).isTrue();
        assertThat(coachSlot19.path("available").asBoolean()).isFalse();
        assertThat(coachSlot18.path("occupied").asBoolean()).isFalse();
        assertThat(coachSlot18.path("available").asBoolean()).isTrue();

        // 3. 已发布团课列表与详情
        mockMvc.perform(get("/api/class-sessions").param("date", tomorrow.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(1))
                .andExpect(jsonPath("$.data[0].sessionStatus").value("PUBLISHED"));

        mockMvc.perform(get("/api/class-sessions/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cancelCutoffMinutes").isNumber())
                .andExpect(jsonPath("$.data.remainingSeats").isNumber());
    }

    @Test
    void bookingCancelIdempotencyAndConflictClosureShouldWorkAcrossAllThreeTypes() throws Exception {
        long suffix = System.currentTimeMillis() % 100000;
        LocalDate targetDate = LocalDate.now().plusDays(4);
        List<Long> createdSessions = new ArrayList<>();
        List<Long> createdReservations = new ArrayList<>();

        long coachId = adminPostAndExtractId("/api/admin/coaches", Map.of(
                "coachNo", "CR" + suffix,
                "name", "预约闭环教练",
                "specialty", "综合训练"
        ));
        long venueId = adminPostAndExtractId("/api/admin/venues", Map.of(
                "venueCode", "VR" + suffix,
                "name", "预约闭环训练室",
                "venueType", "PRIVATE_ROOM",
                "capacity", 1
        ));
        long venue2Id = adminPostAndExtractId("/api/admin/venues", Map.of(
                "venueCode", "VR2" + suffix,
                "name", "预约闭环操房",
                "venueType", "STUDIO",
                "capacity", 1
        ));
        long templateId = adminPostAndExtractId("/api/admin/course-templates", Map.of(
                "name", "闭环测试团课",
                "categoryCode", "CARDIO",
                "durationMinutes", 60
        ));

        try {
            adminPostAndExtractId("/api/admin/coach-slots", Map.of(
                    "coachId", coachId,
                    "startTime", targetDate.atTime(10, 0).toString(),
                    "endTime", targetDate.atTime(18, 0).toString()
            ));
            adminPostAndExtractId("/api/admin/venue-slots", Map.of(
                    "venueId", venueId,
                    "startTime", targetDate.atTime(10, 0).toString(),
                    "endTime", targetDate.atTime(18, 0).toString()
            ));
            adminPostAndExtractId("/api/admin/venue-slots", Map.of(
                    "venueId", venue2Id,
                    "startTime", targetDate.atTime(10, 0).toString(),
                    "endTime", targetDate.atTime(18, 0).toString()
            ));

            // 发布团课：14:00-15:00，容量 10
            long groupSessionId = adminPostAndExtractId("/api/admin/class-sessions", Map.of(
                    "courseTemplateId", templateId,
                    "coachId", coachId,
                    "venueId", venue2Id,
                    "startTime", targetDate.atTime(14, 0).toString(),
                    "endTime", targetDate.atTime(15, 0).toString(),
                    "capacity", 10,
                    "publishImmediately", true
            ));
            createdSessions.add(groupSessionId);

            // 1. 冻结与过期会员不可预约
            mockMvc.perform(post("/api/reservations")
                            .header("Authorization", "Bearer " + frozenMemberToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reservationType", "GROUP_CLASS",
                                    "sessionId", groupSessionId,
                                    "idempotencyKey", "frozen-" + suffix
                            ))))
                    .andExpect(status().isForbidden());

            mockMvc.perform(post("/api/reservations")
                            .header("Authorization", "Bearer " + expiredMemberToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reservationType", "GROUP_CLASS",
                                    "sessionId", groupSessionId,
                                    "idempotencyKey", "expired-" + suffix
                            ))))
                    .andExpect(status().isForbidden());

            // 2. 会员 1 报名团课 + 幂等重放 + 同键不同参拒绝
            String groupKey = "grp-m1-" + suffix;
            MvcResult grpRes1 = mockMvc.perform(post("/api/reservations")
                            .header("Authorization", "Bearer " + member1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reservationType", "GROUP_CLASS",
                                    "sessionId", groupSessionId,
                                    "idempotencyKey", groupKey
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.idempotentReplay").value(false))
                    .andExpect(jsonPath("$.data.bookedCount").value(1))
                    .andReturn();
            long grpRes1Id = objectMapper.readTree(grpRes1.getResponse().getContentAsString()).path("data").path("id").asLong();
            createdReservations.add(grpRes1Id);

            // 同键同参返回原结果且不重复加名额
            mockMvc.perform(post("/api/reservations")
                            .header("Authorization", "Bearer " + member1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reservationType", "GROUP_CLASS",
                                    "sessionId", groupSessionId,
                                    "idempotencyKey", groupKey
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(grpRes1Id))
                    .andExpect(jsonPath("$.data.idempotentReplay").value(true));

            // 同键不同参拒绝
            mockMvc.perform(post("/api/reservations")
                            .header("Authorization", "Bearer " + member1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reservationType", "VENUE_BOOKING",
                                    "venueId", venueId,
                                    "startTime", targetDate.atTime(10, 0).toString(),
                                    "endTime", targetDate.atTime(11, 0).toString(),
                                    "idempotencyKey", groupKey
                            ))))
                    .andExpect(status().isConflict());

            // 3. 会员 2 报名同一团课成功（多人容量，不因教练已有一名学员被拒）
            MvcResult grpRes2 = mockMvc.perform(post("/api/reservations")
                            .header("Authorization", "Bearer " + member2Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reservationType", "GROUP_CLASS",
                                    "sessionId", groupSessionId,
                                    "idempotencyKey", "grp-m2-" + suffix
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.bookedCount").value(2))
                    .andReturn();
            long grpRes2Id = objectMapper.readTree(grpRes2.getResponse().getContentAsString()).path("data").path("id").asLong();
            createdReservations.add(grpRes2Id);

            // 4. 会员 1 跨类型重叠预约同一时段场地 -> 被拒；会员 2 越权查看/取消会员 1 预约 -> 403
            mockMvc.perform(post("/api/reservations")
                            .header("Authorization", "Bearer " + member1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reservationType", "VENUE_BOOKING",
                                    "venueId", venueId,
                                    "startTime", targetDate.atTime(14, 0).toString(),
                                    "endTime", targetDate.atTime(15, 0).toString(),
                                    "idempotencyKey", "overlap-m1-" + suffix
                            ))))
                    .andExpect(status().isConflict());

            mockMvc.perform(get("/api/me/reservations/" + grpRes1Id)
                            .header("Authorization", "Bearer " + member2Token))
                    .andExpect(status().isForbidden());

            mockMvc.perform(post("/api/me/reservations/" + grpRes1Id + "/cancel")
                            .header("Authorization", "Bearer " + member2Token))
                    .andExpect(status().isForbidden());

            // 5. 会员 1 取消团课：名额恢复为 1，但教练与场地占用仍保留，重复取消幂等
            mockMvc.perform(post("/api/me/reservations/" + grpRes1Id + "/cancel")
                            .header("Authorization", "Bearer " + member1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reasonCode", "SCHEDULE_CHANGE",
                                    "reason", "行程调整"
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("CANCELLED"))
                    .andExpect(jsonPath("$.data.alreadyCancelled").value(false));

            // 重复取消幂等且 booked_count 仍为 1
            mockMvc.perform(post("/api/me/reservations/" + grpRes1Id + "/cancel")
                            .header("Authorization", "Bearer " + member1Token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.alreadyCancelled").value(true));

            Integer bookedAfterCancel = jdbcTemplate.queryForObject(
                    "SELECT booked_count FROM booking_session WHERE id = ?", Integer.class, groupSessionId
            );
            Integer activeOccForGroup = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM resource_occupancy WHERE session_id = ? AND status = 'ACTIVE'", Integer.class, groupSessionId
            );
            assertThat(bookedAfterCancel).isEqualTo(1);
            assertThat(activeOccForGroup).isEqualTo(2);

            // 6. 教练一对一与团课重叠（14:00-15:00）被拒；相邻时段（15:00-16:00）成功
            mockMvc.perform(post("/api/reservations")
                            .header("Authorization", "Bearer " + member1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reservationType", "PRIVATE_TRAINING",
                                    "coachId", coachId,
                                    "startTime", targetDate.atTime(14, 0).toString(),
                                    "endTime", targetDate.atTime(15, 0).toString(),
                                    "idempotencyKey", "pt-conflict-" + suffix
                            ))))
                    .andExpect(status().isConflict());

            MvcResult ptRes = mockMvc.perform(post("/api/reservations")
                            .header("Authorization", "Bearer " + member1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reservationType", "PRIVATE_TRAINING",
                                    "coachId", coachId,
                                    "startTime", targetDate.atTime(15, 0).toString(),
                                    "endTime", targetDate.atTime(16, 0).toString(),
                                    "idempotencyKey", "pt-ok-" + suffix
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.reservationType").value("PRIVATE_TRAINING"))
                    .andReturn();
            JsonNode ptData = objectMapper.readTree(ptRes.getResponse().getContentAsString()).path("data");
            long ptResId = ptData.path("id").asLong();
            long ptSessionId = ptData.path("sessionId").asLong();
            createdReservations.add(ptResId);
            createdSessions.add(ptSessionId);

            // 取消一对一后资源占用释放，会员 2 可重新约同一时段
            mockMvc.perform(post("/api/me/reservations/" + ptResId + "/cancel")
                            .header("Authorization", "Bearer " + member1Token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("CANCELLED"));

            Integer ptActiveOcc = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM resource_occupancy WHERE session_id = ? AND status = 'ACTIVE'", Integer.class, ptSessionId
            );
            assertThat(ptActiveOcc).isZero();

            // 7. 场地独占预约：会员 1 预约 11:00-12:00 成功，会员 2 预约同场地重叠时段失败，取消后可约
            MvcResult venueRes = mockMvc.perform(post("/api/reservations")
                            .header("Authorization", "Bearer " + member1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reservationType", "VENUE_BOOKING",
                                    "venueId", venueId,
                                    "startTime", targetDate.atTime(11, 0).toString(),
                                    "endTime", targetDate.atTime(12, 0).toString(),
                                    "idempotencyKey", "venue-ok-" + suffix
                            ))))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode venueData = objectMapper.readTree(venueRes.getResponse().getContentAsString()).path("data");
            long venueResId = venueData.path("id").asLong();
            long venueSessionId = venueData.path("sessionId").asLong();
            createdReservations.add(venueResId);
            createdSessions.add(venueSessionId);

            mockMvc.perform(post("/api/reservations")
                            .header("Authorization", "Bearer " + member2Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reservationType", "VENUE_BOOKING",
                                    "venueId", venueId,
                                    "startTime", targetDate.atTime(11, 30).toString(),
                                    "endTime", targetDate.atTime(12, 30).toString(),
                                    "idempotencyKey", "venue-conflict-" + suffix
                            ))))
                    .andExpect(status().isConflict());

            // 8. 分页查询本人预约
            mockMvc.perform(get("/api/me/reservations")
                            .header("Authorization", "Bearer " + member1Token)
                            .param("tab", "UPCOMING"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));
        } finally {
            jdbcTemplate.update("DELETE FROM idempotency_record WHERE idempotency_key LIKE ?", "%" + suffix);
            for (Long resId : createdReservations) {
                jdbcTemplate.update("DELETE FROM reservation WHERE id = ?", resId);
            }
            for (Long sid : createdSessions) {
                jdbcTemplate.update("DELETE FROM booking_session WHERE id = ?", sid);
            }
            jdbcTemplate.update("DELETE FROM coach_available_slot WHERE coach_id = ?", coachId);
            jdbcTemplate.update("DELETE FROM venue_open_slot WHERE venue_id IN (?, ?)", venueId, venue2Id);
            jdbcTemplate.update("DELETE FROM course_template WHERE id = ?", templateId);
            jdbcTemplate.update("DELETE FROM coach_profile WHERE id = ?", coachId);
            jdbcTemplate.update("DELETE FROM venue WHERE id IN (?, ?)", venueId, venue2Id);
        }
    }

    private void ensureTomorrowDemoBaseline(LocalDate tomorrow) {
        java.sql.Date sqlDate = java.sql.Date.valueOf(tomorrow);
        jdbcTemplate.update(
                """
                INSERT INTO venue_open_slot (venue_id, slot_date, start_time, end_time, status)
                SELECT 3, ?, ?, ?, 'ENABLED'
                WHERE NOT EXISTS (SELECT 1 FROM venue_open_slot WHERE venue_id = 3 AND slot_date = ?)
                """,
                sqlDate,
                java.sql.Timestamp.valueOf(tomorrow.atTime(9, 0)),
                java.sql.Timestamp.valueOf(tomorrow.atTime(21, 0)),
                sqlDate
        );
        jdbcTemplate.update(
                """
                INSERT INTO coach_available_slot (coach_id, slot_date, start_time, end_time, venue_id, status)
                SELECT 1, ?, ?, ?, NULL, 'ENABLED'
                WHERE NOT EXISTS (SELECT 1 FROM coach_available_slot WHERE coach_id = 1 AND slot_date = ?)
                """,
                sqlDate,
                java.sql.Timestamp.valueOf(tomorrow.atTime(14, 0)),
                java.sql.Timestamp.valueOf(tomorrow.atTime(21, 0)),
                sqlDate
        );
        java.sql.Timestamp classStart = java.sql.Timestamp.valueOf(tomorrow.atTime(19, 0));
        java.sql.Timestamp classEnd = java.sql.Timestamp.valueOf(tomorrow.atTime(20, 0));
        jdbcTemplate.update(
                """
                UPDATE booking_session
                SET start_time = ?, end_time = ?
                WHERE id = 1 AND session_status = 'PUBLISHED' AND booked_count = 0 AND teaching_status = 'PENDING'
                  AND DATE(start_time) < ?
                """,
                classStart, classEnd, sqlDate
        );
        jdbcTemplate.update(
                """
                UPDATE resource_occupancy ro
                JOIN booking_session bs ON bs.id = ro.session_id
                SET ro.start_time = bs.start_time, ro.end_time = bs.end_time
                WHERE ro.session_id = 1 AND ro.status = 'ACTIVE'
                  AND (ro.start_time <> bs.start_time OR ro.end_time <> bs.end_time)
                """
        );
    }

    private JsonNode findSlotByStart(JsonNode slots, String expectedStart) {
        for (JsonNode s : slots) {
            if (expectedStart.equals(s.path("startTime").asText())) {
                return s;
            }
        }
        return null;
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
}
