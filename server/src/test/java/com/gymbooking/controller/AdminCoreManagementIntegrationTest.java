package com.gymbooking.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gymbooking.common.exception.BusinessException;
import com.gymbooking.service.AdminResourceService;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
class AdminCoreManagementIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AdminResourceService adminResourceService;

    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/dev-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("openid", "dev_admin_001"))))
                .andExpect(status().isOk())
                .andReturn();
        adminToken = objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("token").asText();
    }

    @Test
    void memberLifecycleShouldDeriveExpiredStatusAutomaticallyAndSupportBindingCode() throws Exception {
        String memberNo = "MVAL" + (System.currentTimeMillis() % 100000);
        MvcResult createRes = mockMvc.perform(post("/api/admin/members")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "memberNo", memberNo,
                                "name", "有效期校验测试员",
                                "gender", "女",
                                "phone", "13899990001",
                                "status", "ACTIVE",
                                "validUntil", LocalDate.now().plusDays(15).toString()
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.effectiveStatus").value("ACTIVE"))
                .andReturn();

        long memberId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        try {
            // 禁止直接手动提交 EXPIRED 管理状态
            mockMvc.perform(put("/api/admin/members/" + memberId)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("status", "EXPIRED"))))
                    .andExpect(status().isBadRequest());

            // 将 validUntil 调为昨天后，系统自动派生 EXPIRED 且资格校验被拒
            mockMvc.perform(put("/api/admin/members/" + memberId)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "validUntil", LocalDate.now().minusDays(1).toString()
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.managedStatus").value("ACTIVE"))
                    .andExpect(jsonPath("$.data.effectiveStatus").value("EXPIRED"));

            assertThatThrownBy(() -> adminResourceService.assertMemberEligibleForBooking(memberId))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("已过期");

            // 按 EXPIRED 筛选能够查出该会员
            mockMvc.perform(get("/api/admin/members")
                            .header("Authorization", "Bearer " + adminToken)
                            .param("keyword", memberNo)
                            .param("status", "EXPIRED"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(1))
                    .andExpect(jsonPath("$.data.items[0].effectiveStatus").value("EXPIRED"));

            // 快捷生成一次性绑定码
            mockMvc.perform(post("/api/admin/members/" + memberId + "/binding-code")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.targetRole").value("MEMBER"))
                    .andExpect(jsonPath("$.data.code").isNotEmpty());
        } finally {
            jdbcTemplate.update("DELETE FROM binding_code WHERE target_role = 'MEMBER' AND target_profile_id = ?", memberId);
            jdbcTemplate.update("DELETE FROM member_profile WHERE id = ?", memberId);
        }
    }

    @Test
    void coachVenueSlotsAndGroupClassPublishCancelShouldEnforceConflictAndCascadeRules() throws Exception {
        long suffix = System.currentTimeMillis() % 100000;
        LocalDate targetDate = LocalDate.now().plusDays(12);

        // 1. 新建教练与场地（并验证字典编码校验）
        mockMvc.perform(post("/api/admin/venues")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "venueCode", "VBAD" + suffix,
                                "name", "非法类型场地",
                                "venueType", "NON_EXISTENT_TYPE"
                        ))))
                .andExpect(status().isBadRequest());

        long coachId = postAndExtractId("/api/admin/coaches", Map.of(
                "coachNo", "CT" + suffix,
                "name", "排班测试教练",
                "specialty", "团课测试"
        ));
        long venueId = postAndExtractId("/api/admin/venues", Map.of(
                "venueCode", "VT" + suffix,
                "name", "排班测试操房",
                "venueType", "STUDIO",
                "capacity", 1
        ));
        long templateId = postAndExtractId("/api/admin/course-templates", Map.of(
                "name", "测试燃脂团课",
                "categoryCode", "CARDIO",
                "durationMinutes", 60
        ));

        Long session1Id = null;
        Long session2Id = null;
        Long conflictSessionId = null;
        Long resId = null;

        try {
            // 2. 配置教练可用时段与场地开放时段（验证重叠拒绝、相邻允许）
            postAndExtractId("/api/admin/coach-slots", Map.of(
                    "coachId", coachId,
                    "startTime", targetDate.atTime(14, 0).toString(),
                    "endTime", targetDate.atTime(18, 0).toString()
            ));
            mockMvc.perform(post("/api/admin/coach-slots")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "coachId", coachId,
                                    "startTime", targetDate.atTime(17, 0).toString(),
                                    "endTime", targetDate.atTime(19, 0).toString()
                            ))))
                    .andExpect(status().isConflict());
            postAndExtractId("/api/admin/coach-slots", Map.of(
                    "coachId", coachId,
                    "startTime", targetDate.atTime(18, 0).toString(),
                    "endTime", targetDate.atTime(20, 0).toString()
            ));

            postAndExtractId("/api/admin/venue-slots", Map.of(
                    "venueId", venueId,
                    "startTime", targetDate.atTime(14, 0).toString(),
                    "endTime", targetDate.atTime(20, 0).toString()
            ));

            // 3. 创建草稿团课（超出可用时段发布应被拒绝 -> 调整到 14:00-15:00 后发布成功）
            session1Id = postAndExtractId("/api/admin/class-sessions", Map.of(
                    "courseTemplateId", templateId,
                    "coachId", coachId,
                    "venueId", venueId,
                    "startTime", targetDate.atTime(10, 0).toString(),
                    "endTime", targetDate.atTime(11, 0).toString(),
                    "capacity", 10,
                    "publishImmediately", false
            ));
            mockMvc.perform(post("/api/admin/class-sessions/" + session1Id + "/publish")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isBadRequest());

            mockMvc.perform(put("/api/admin/class-sessions/" + session1Id)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "startTime", targetDate.atTime(14, 0).toString(),
                                    "endTime", targetDate.atTime(15, 0).toString()
                            ))))
                    .andExpect(status().isOk());

            mockMvc.perform(post("/api/admin/class-sessions/" + session1Id + "/publish")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.sessionStatus").value("PUBLISHED"));

            // 发布后立即生成 2 条有效资源占用（教练 + 场地）
            Integer occCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM resource_occupancy WHERE session_id = ? AND status = 'ACTIVE'",
                    Integer.class,
                    session1Id
            );
            assertThat(occCount).isEqualTo(2);

            // 已发布团课禁止直接编辑
            mockMvc.perform(put("/api/admin/class-sessions/" + session1Id)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("title", "违规改标题"))))
                    .andExpect(status().isConflict());

            // 4. 重叠时段 14:30-15:30 不可发布（A02/A03）；相邻时段 15:00-16:00 允许发布（A12）
            conflictSessionId = postAndExtractId("/api/admin/class-sessions", Map.of(
                    "courseTemplateId", templateId,
                    "coachId", coachId,
                    "venueId", venueId,
                    "startTime", targetDate.atTime(14, 30).toString(),
                    "endTime", targetDate.atTime(15, 30).toString(),
                    "capacity", 8,
                    "publishImmediately", false
            ));
            mockMvc.perform(post("/api/admin/class-sessions/" + conflictSessionId + "/publish")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isConflict());

            session2Id = postAndExtractId("/api/admin/class-sessions", Map.of(
                    "courseTemplateId", templateId,
                    "coachId", coachId,
                    "venueId", venueId,
                    "startTime", targetDate.atTime(15, 0).toString(),
                    "endTime", targetDate.atTime(16, 0).toString(),
                    "capacity", 8,
                    "publishImmediately", true
            ));

            // 5. 模拟已有 1 条有效会员报名，验证整场取消联动（A11）
            String resNo = "RTEST" + suffix;
            LocalDateTime s1Start = targetDate.atTime(14, 0);
            LocalDateTime s1End = targetDate.atTime(15, 0);
            jdbcTemplate.update(
                    """
                    INSERT INTO reservation (reservation_no, session_id, member_id, reservation_type, start_time, end_time, status, active_unique_key)
                    VALUES (?, ?, 1, 'GROUP_CLASS', ?, ?, 'ACTIVE', ?)
                    """,
                    resNo, session1Id, Timestamp.valueOf(s1Start), Timestamp.valueOf(s1End), "1_" + session1Id
            );
            resId = jdbcTemplate.queryForObject("SELECT id FROM reservation WHERE reservation_no = ?", Long.class, resNo);
            jdbcTemplate.update("UPDATE booking_session SET booked_count = 1 WHERE id = ?", session1Id);

            // 缺少原因被拒绝
            mockMvc.perform(post("/api/admin/class-sessions/" + session1Id + "/cancel")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("reason", ""))))
                    .andExpect(status().isBadRequest());

            // 正常整场取消
            mockMvc.perform(post("/api/admin/class-sessions/" + session1Id + "/cancel")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reasonCode", "COACH_UNAVAILABLE",
                                    "reason", "教练临时培训调整"
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.sessionStatus").value("CANCELLED"))
                    .andExpect(jsonPath("$.data.bookedCount").value(0))
                    .andExpect(jsonPath("$.data.releasedOccupancies").value(2))
                    .andExpect(jsonPath("$.data.cancelledReservations").value(1));

            // 验证数据库：资源已释放、会员预约联动取消且释放唯一键
            Integer remainingActiveOcc = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM resource_occupancy WHERE session_id = ? AND status = 'ACTIVE'",
                    Integer.class,
                    session1Id
            );
            assertThat(remainingActiveOcc).isZero();

            Map<String, Object> resRow = jdbcTemplate.queryForMap(
                    "SELECT status, active_unique_key, cancel_reason FROM reservation WHERE id = ?",
                    resId
            );
            assertThat(resRow.get("status")).isEqualTo("CANCELLED");
            assertThat(resRow.get("active_unique_key")).isNull();
            assertThat(resRow.get("cancel_reason")).isEqualTo("教练临时培训调整");

            // 重复取消应被拦截
            mockMvc.perform(post("/api/admin/class-sessions/" + session1Id + "/cancel")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("reason", "重复取消"))))
                    .andExpect(status().isConflict());
        } finally {
            if (resId != null) {
                jdbcTemplate.update("DELETE FROM reservation WHERE id = ?", resId);
            }
            if (session1Id != null) {
                jdbcTemplate.update("DELETE FROM booking_session WHERE id = ?", session1Id);
            }
            if (session2Id != null) {
                jdbcTemplate.update("DELETE FROM booking_session WHERE id = ?", session2Id);
            }
            if (conflictSessionId != null) {
                jdbcTemplate.update("DELETE FROM booking_session WHERE id = ?", conflictSessionId);
            }
            jdbcTemplate.update("DELETE FROM coach_available_slot WHERE coach_id = ?", coachId);
            jdbcTemplate.update("DELETE FROM venue_open_slot WHERE venue_id = ?", venueId);
            jdbcTemplate.update("DELETE FROM course_template WHERE id = ?", templateId);
            jdbcTemplate.update("DELETE FROM coach_profile WHERE id = ?", coachId);
            jdbcTemplate.update("DELETE FROM venue WHERE id = ?", venueId);
        }
    }

    private long postAndExtractId(String path, Map<String, Object> body) throws Exception {
        MvcResult res = mockMvc.perform(post(path)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = objectMapper.readTree(res.getResponse().getContentAsString()).path("data");
        return data.path("id").asLong();
    }
}
