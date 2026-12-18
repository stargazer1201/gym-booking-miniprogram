package com.gymbooking.controller;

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
class TeachingAndAdminOperationIntegrationTest {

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

    @BeforeEach
    void setUp() throws Exception {
        adminToken = login("dev_admin_001");
        coach1Token = login("dev_coach_001");
        coach2Token = login("dev_coach_002");
        member1Token = login("dev_member_001");
        member2Token = login("dev_member_002");
    }

    @Test
    void coachTeachingMemberRecordsAndAdminCorrectionsShouldWorkEndToEnd() throws Exception {
        long suffix = System.currentTimeMillis() % 100000;
        LocalDate targetDate = LocalDate.now().plusDays(5);
        List<Long> createdSessions = new ArrayList<>();
        List<Long> createdReservations = new ArrayList<>();

        long coachSlotId = adminPostAndExtractId("/api/admin/coach-slots", Map.of(
                "coachId", 1L,
                "startTime", targetDate.atTime(9, 0).toString(),
                "endTime", targetDate.atTime(18, 0).toString()
        ));
        long venueSlotId = adminPostAndExtractId("/api/admin/venue-slots", Map.of(
                "venueId", 3L,
                "startTime", targetDate.atTime(9, 0).toString(),
                "endTime", targetDate.atTime(18, 0).toString()
        ));
        long venue1SlotId = adminPostAndExtractId("/api/admin/venue-slots", Map.of(
                "venueId", 1L,
                "startTime", targetDate.atTime(9, 0).toString(),
                "endTime", targetDate.atTime(18, 0).toString()
        ));

        try {
            // 1. 管理员创建 1 场草稿团课 + 1 场已发布团课（教练 1）
            long draftSessionId = adminPostAndExtractId("/api/admin/class-sessions", Map.of(
                    "courseTemplateId", 1L,
                    "title", "草稿团课不应出现在课表-" + suffix,
                    "coachId", 1L,
                    "venueId", 3L,
                    "startTime", targetDate.atTime(9, 0).toString(),
                    "endTime", targetDate.atTime(10, 0).toString(),
                    "capacity", 6,
                    "publishImmediately", false
            ));
            createdSessions.add(draftSessionId);

            long groupSessionId = adminPostAndExtractId("/api/admin/class-sessions", Map.of(
                    "courseTemplateId", 1L,
                    "title", "授课闭环团课-" + suffix,
                    "coachId", 1L,
                    "venueId", 3L,
                    "startTime", targetDate.atTime(10, 0).toString(),
                    "endTime", targetDate.atTime(11, 0).toString(),
                    "capacity", 6,
                    "publishImmediately", true
            ));
            createdSessions.add(groupSessionId);

            // 会员 1、2 报名团课；会员 1 额外预约一对一（11:00-12:00）和独立场地（13:00-14:00）
            long grpRes1Id = memberBook(member1Token, Map.of(
                    "reservationType", "GROUP_CLASS",
                    "sessionId", groupSessionId,
                    "idempotencyKey", "t-g1-" + suffix
            )).path("id").asLong();
            createdReservations.add(grpRes1Id);

            long grpRes2Id = memberBook(member2Token, Map.of(
                    "reservationType", "GROUP_CLASS",
                    "sessionId", groupSessionId,
                    "idempotencyKey", "t-g2-" + suffix
            )).path("id").asLong();
            createdReservations.add(grpRes2Id);

            JsonNode ptData = memberBook(member1Token, Map.of(
                    "reservationType", "PRIVATE_TRAINING",
                    "coachId", 1L,
                    "startTime", targetDate.atTime(11, 0).toString(),
                    "endTime", targetDate.atTime(12, 0).toString(),
                    "idempotencyKey", "t-pt1-" + suffix
            ));
            long ptResId = ptData.path("id").asLong();
            long ptSessionId = ptData.path("sessionId").asLong();
            createdReservations.add(ptResId);
            createdSessions.add(ptSessionId);

            JsonNode venueData = memberBook(member1Token, Map.of(
                    "reservationType", "VENUE_BOOKING",
                    "venueId", 1L,
                    "startTime", targetDate.atTime(13, 0).toString(),
                    "endTime", targetDate.atTime(14, 0).toString(),
                    "idempotencyKey", "t-v1-" + suffix
            ));
            long venueResId = venueData.path("id").asLong();
            long venueSessionId = venueData.path("sessionId").asLong();
            createdReservations.add(venueResId);
            createdSessions.add(venueSessionId);

            // 2. 教练 1 课表：只含已发布团课与已预约一对一，不含草稿、不含空闲排班、不含场地自主训练
            MvcResult scheduleRes = mockMvc.perform(get("/api/coach/schedule")
                            .header("Authorization", "Bearer " + coach1Token)
                            .param("date", targetDate.toString()))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode scheduleItems = objectMapper.readTree(scheduleRes.getResponse().getContentAsString()).path("data");
            assertThat(scheduleItems.size()).isEqualTo(2);
            List<Long> scheduleIds = new ArrayList<>();
            scheduleItems.forEach(node -> scheduleIds.add(node.path("id").asLong()));
            assertThat(scheduleIds).containsExactlyInAnyOrder(groupSessionId, ptSessionId);
            assertThat(scheduleIds).doesNotContain(draftSessionId, venueSessionId);

            // 3. 教练 1 查看受限学员名单（隐私最小化：不含 phone / openid）；教练 2 越权访问被拒绝（403）
            MvcResult membersRes = mockMvc.perform(get("/api/coach/sessions/" + groupSessionId + "/members")
                            .header("Authorization", "Bearer " + coach1Token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.members.length()").value(2))
                    .andReturn();
            JsonNode membersArr = objectMapper.readTree(membersRes.getResponse().getContentAsString())
                    .path("data").path("members");
            assertThat(membersArr.get(0).has("phone")).isFalse();
            assertThat(membersArr.get(0).has("openid")).isFalse();
            assertThat(membersArr.get(0).has("validUntil")).isFalse();

            mockMvc.perform(get("/api/coach/sessions/" + groupSessionId + "/members")
                            .header("Authorization", "Bearer " + coach2Token))
                    .andExpect(status().isForbidden());

            // 4. 开课前登记到课被拒；课程结束前提前完成授课被拒
            mockMvc.perform(put("/api/coach/reservations/" + grpRes1Id + "/attendance")
                            .header("Authorization", "Bearer " + coach1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("attendanceStatus", "ATTENDED"))))
                    .andExpect(status().isConflict());

            mockMvc.perform(post("/api/coach/sessions/" + groupSessionId + "/complete")
                            .header("Authorization", "Bearer " + coach1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("summary", "提前完成应被拒"))))
                    .andExpect(status().isConflict());

            // 5. 将该团课时间调整至已结束（模拟课程已上完），验证逐名到课、授课完成、防重复及防他人越权
            LocalDateTime pastStart = LocalDateTime.now().minusHours(2);
            LocalDateTime pastEnd = LocalDateTime.now().minusHours(1);
            jdbcTemplate.update(
                    "UPDATE booking_session SET start_time = ?, end_time = ? WHERE id = ?",
                    Timestamp.valueOf(pastStart), Timestamp.valueOf(pastEnd), groupSessionId
            );
            jdbcTemplate.update(
                    "UPDATE reservation SET start_time = ?, end_time = ? WHERE session_id = ?",
                    Timestamp.valueOf(pastStart), Timestamp.valueOf(pastEnd), groupSessionId
            );

            // 教练 2 越权登记被拒
            mockMvc.perform(put("/api/coach/reservations/" + grpRes1Id + "/attendance")
                            .header("Authorization", "Bearer " + coach2Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("attendanceStatus", "ATTENDED"))))
                    .andExpect(status().isForbidden());

            // 教练 1 逐名登记：会员 1 到课，会员 2 缺席
            mockMvc.perform(put("/api/coach/reservations/" + grpRes1Id + "/attendance")
                            .header("Authorization", "Bearer " + coach1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("attendanceStatus", "ATTENDED"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.attendanceStatus").value("ATTENDED"));

            mockMvc.perform(put("/api/coach/reservations/" + grpRes2Id + "/attendance")
                            .header("Authorization", "Bearer " + coach1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("attendanceStatus", "ABSENT"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.attendanceStatus").value("ABSENT"));

            // 教练 1 登记授课完成；重复提交被拒
            mockMvc.perform(post("/api/coach/sessions/" + groupSessionId + "/complete")
                            .header("Authorization", "Bearer " + coach1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("summary", "心肺燃脂状态良好"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.teachingStatus").value("COMPLETED"))
                    .andExpect(jsonPath("$.data.sessionStatus").value("FINISHED"));

            mockMvc.perform(post("/api/coach/sessions/" + groupSessionId + "/complete")
                            .header("Authorization", "Bearer " + coach1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("summary", "重复提交"))))
                    .andExpect(status().isConflict());

            // 教练历史授课可查到该已完成场次
            mockMvc.perform(get("/api/coach/history")
                            .header("Authorization", "Bearer " + coach1Token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.items[?(@.id == " + groupSessionId + ")].attendedCount").value(org.hamcrest.Matchers.hasItem(1)))
                    .andExpect(jsonPath("$.data.items[?(@.id == " + groupSessionId + ")].absentCount").value(org.hamcrest.Matchers.hasItem(1)));

            // 6. 会员端本人授课与到课记录：不包含场地自主训练，团课仅见本人
            MvcResult m1RecRes = mockMvc.perform(get("/api/me/training-records")
                            .header("Authorization", "Bearer " + member1Token))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode m1Recs = objectMapper.readTree(m1RecRes.getResponse().getContentAsString()).path("data").path("items");
            for (JsonNode item : m1Recs) {
                assertThat(item.path("reservationType").asText()).isNotEqualTo("VENUE_BOOKING");
                assertThat(item.path("reservationId").asLong()).isNotEqualTo(grpRes2Id);
            }
            assertThat(findItemByLongField(m1Recs, "reservationId", grpRes1Id).path("attendanceStatus").asText())
                    .isEqualTo("ATTENDED");
            assertThat(findItemByLongField(m1Recs, "reservationId", grpRes1Id).path("teachingSummary").asText())
                    .isEqualTo("心肺燃脂状态良好");

            MvcResult m2RecRes = mockMvc.perform(get("/api/me/training-records")
                            .header("Authorization", "Bearer " + member2Token))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode m2Recs = objectMapper.readTree(m2RecRes.getResponse().getContentAsString()).path("data").path("items");
            assertThat(findItemByLongField(m2Recs, "reservationId", grpRes2Id).path("attendanceStatus").asText())
                    .isEqualTo("ABSENT");
            assertThat(findItemByLongField(m2Recs, "reservationId", grpRes1Id)).isNull();

            // 7. 管理端：全店预约查询、受控取消（必填原因写审计）、到课与授课更正（必填原因写审计）
            mockMvc.perform(get("/api/admin/reservations")
                            .header("Authorization", "Bearer " + adminToken)
                            .param("keyword", "授课闭环团课-" + suffix))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(2));

            // 管理员受控取消缺原因被拒
            mockMvc.perform(post("/api/admin/reservations/" + ptResId + "/cancel")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("reason", ""))))
                    .andExpect(status().isBadRequest());

            // 管理员受控取消私教预约 -> 释放教练占用并写入审计日志
            mockMvc.perform(post("/api/admin/reservations/" + ptResId + "/cancel")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reasonCode", "COACH_UNAVAILABLE",
                                    "reason", "教练临时调班代为取消"
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("CANCELLED"))
                    .andExpect(jsonPath("$.data.releasedOccupancies").value(1));

            // 管理员更正到课状态（缺原因被拒 -> 填原因更正 ABSENT -> ATTENDED 并写审计）
            mockMvc.perform(put("/api/admin/reservations/" + grpRes2Id + "/attendance")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "attendanceStatus", "ATTENDED",
                                    "reason", ""
                            ))))
                    .andExpect(status().isBadRequest());

            mockMvc.perform(put("/api/admin/reservations/" + grpRes2Id + "/attendance")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "attendanceStatus", "ATTENDED",
                                    "reason", "学员迟到5分钟现场核实已到课"
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.beforeAttendanceStatus").value("ABSENT"))
                    .andExpect(jsonPath("$.data.attendanceStatus").value("ATTENDED"));

            // 管理员更正授课记录备注并写审计
            mockMvc.perform(put("/api/admin/sessions/" + groupSessionId + "/teaching")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "teachingStatus", "COMPLETED",
                                    "summary", "全员完成高阶搏击操训练（更正后）",
                                    "reason", "补充课后动作评估记录"
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.summary").value("全员完成高阶搏击操训练（更正后）"));

            // 验证三条审计日志均已落库
            Integer cancelAudit = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM audit_log WHERE action = 'ADMIN_CANCEL_RESERVATION' AND target_id = ?",
                    Integer.class, String.valueOf(ptResId)
            );
            Integer attAudit = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM audit_log WHERE action = 'CORRECT_ATTENDANCE' AND target_id = ?",
                    Integer.class, String.valueOf(grpRes2Id)
            );
            Integer teachAudit = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM audit_log WHERE action = 'CORRECT_TEACHING' AND target_id = ?",
                    Integer.class, String.valueOf(groupSessionId)
            );
            assertThat(cancelAudit).isGreaterThanOrEqualTo(1);
            assertThat(attAudit).isGreaterThanOrEqualTo(1);
            assertThat(teachAudit).isGreaterThanOrEqualTo(1);

            // 管理端授课记录查询可看到更正后的全员到课统计与新备注
            mockMvc.perform(get("/api/admin/teaching-records")
                            .header("Authorization", "Bearer " + adminToken)
                            .param("coachId", "1")
                            .param("teachingStatus", "COMPLETED"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.items[?(@.sessionId == " + groupSessionId + ")].attendedCount").value(org.hamcrest.Matchers.hasItem(2)));
        } finally {
            jdbcTemplate.update("DELETE FROM idempotency_record WHERE idempotency_key LIKE ?", "%" + suffix);
            for (Long sid : createdSessions) {
                jdbcTemplate.update("DELETE FROM teaching_record WHERE session_id = ?", sid);
            }
            for (Long rid : createdReservations) {
                jdbcTemplate.update("DELETE FROM reservation WHERE id = ?", rid);
            }
            for (Long sid : createdSessions) {
                jdbcTemplate.update("DELETE FROM booking_session WHERE id = ?", sid);
            }
            jdbcTemplate.update("DELETE FROM coach_available_slot WHERE id = ?", coachSlotId);
            jdbcTemplate.update("DELETE FROM venue_open_slot WHERE id IN (?, ?)", venueSlotId, venue1SlotId);
        }
    }

    private JsonNode findItemByLongField(JsonNode arr, String field, long expected) {
        for (JsonNode n : arr) {
            if (n.path(field).asLong() == expected) {
                return n;
            }
        }
        return null;
    }

    private JsonNode memberBook(String token, Map<String, Object> body) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/reservations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data");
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
