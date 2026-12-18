package com.gymbooking.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gymbooking.service.WechatAuthClient;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class AuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private WechatAuthClient wechatAuthClient;

    @Test
    void wechatLoginShouldCreateUnboundUserWithoutExposingOpenidAndSupportLogout() throws Exception {
        String tempOpenid = "wx_test_" + System.currentTimeMillis();
        when(wechatAuthClient.exchangeCodeForOpenid("valid_wx_code")).thenReturn(tempOpenid);

        Long createdUserId = null;
        try {
            MvcResult loginRes = mockMvc.perform(post("/api/auth/wechat-login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "code", "valid_wx_code",
                                    "nickname", "测试微信用户"
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.token").isNotEmpty())
                    .andExpect(jsonPath("$.data.user.needBinding").value(true))
                    .andExpect(jsonPath("$.data.user.openid").doesNotExist())
                    .andReturn();

            JsonNode data = objectMapper.readTree(loginRes.getResponse().getContentAsString()).path("data");
            String token = data.path("token").asText();
            createdUserId = data.path("user").path("userId").asLong();

            // 本人资料修改
            mockMvc.perform(put("/api/me/profile")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("nickname", "已改名测试号"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.nickname").value("已改名测试号"))
                    .andExpect(jsonPath("$.data.openid").doesNotExist());

            // 退出登录后旧令牌立即失效
            mockMvc.perform(post("/api/auth/logout")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk());

            mockMvc.perform(get("/api/me")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        } finally {
            if (createdUserId != null) {
                jdbcTemplate.update("DELETE FROM sys_user WHERE id = ?", createdUserId);
            }
        }
    }

    @Test
    void roleBasedAccessControlShouldBlockCrossRoleAccessAndComputeExpiredStatus() throws Exception {
        String adminToken = devLogin("dev_admin_001");
        String coachToken = devLogin("dev_coach_001");
        String memberToken = devLogin("dev_member_001");
        String expiredMemberToken = devLogin("dev_member_005");

        // 过期演示会员自动派生 EXPIRED
        mockMvc.perform(get("/api/me")
                        .header("Authorization", "Bearer " + expiredMemberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberProfile.managedStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.data.memberProfile.effectiveStatus").value("EXPIRED"));

        // 会员不可调用管理员与教练接口
        mockMvc.perform(get("/api/admin/system/configs")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/coach/me")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden());

        // 教练可调用教练接口，但不可调用管理员接口
        mockMvc.perform(get("/api/coach/me")
                        .header("Authorization", "Bearer " + coachToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.coachProfile.coachNo").value("C20260001"));
        mockMvc.perform(get("/api/admin/system/configs")
                        .header("Authorization", "Bearer " + coachToken))
                .andExpect(status().isForbidden());

        // 管理员可调用管理接口，但无教练角色时不可调教练接口
        mockMvc.perform(get("/api/admin/system/configs")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/coach/me")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void oneTimeBindingCodeShouldBindProfileOnceRevokeOldCodeAndRejectExpiredCode() throws Exception {
        String adminToken = devLogin("dev_admin_001");
        String tempMemberNo = "MTEST" + (System.currentTimeMillis() % 100000);
        String tempOpenid = "wx_bind_" + System.currentTimeMillis();
        String expiredCode = "M-EXP" + (System.currentTimeMillis() % 10000);

        jdbcTemplate.update(
                "INSERT INTO member_profile (member_no, name, gender, phone, status, valid_until) VALUES (?, '绑定测试员', '男', '13811112222', 'ACTIVE', ?)",
                tempMemberNo, java.sql.Date.valueOf(LocalDate.now().plusDays(30))
        );
        Long memberProfileId = jdbcTemplate.queryForObject(
                "SELECT id FROM member_profile WHERE member_no = ?", Long.class, tempMemberNo
        );

        Long createdUserId = null;
        try {
            // 管理员连续两次签发绑定码，旧码应被自动作废
            String firstCode = generateCode(adminToken, "MEMBER", memberProfileId);
            String secondCode = generateCode(adminToken, "MEMBER", memberProfileId);

            MvcResult userLogin = mockMvc.perform(post("/api/auth/dev-login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("openid", tempOpenid, "nickname", "待绑定会员"))))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode loginData = objectMapper.readTree(userLogin.getResponse().getContentAsString()).path("data");
            String userToken = loginData.path("token").asText();
            createdUserId = loginData.path("user").path("userId").asLong();

            // 旧码已作废，核销失败
            mockMvc.perform(post("/api/auth/bind-profile")
                            .header("Authorization", "Bearer " + userToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("code", firstCode))))
                    .andExpect(status().isConflict());

            // 插入一个已过期绑定码，核销应被拒绝
            jdbcTemplate.update(
                    "INSERT INTO binding_code (code, target_role, target_profile_id, status, expires_at, created_by) VALUES (?, 'MEMBER', ?, 'UNUSED', ?, 1)",
                    expiredCode, memberProfileId, Timestamp.valueOf(LocalDateTime.now().minusHours(1))
            );
            mockMvc.perform(post("/api/auth/bind-profile")
                            .header("Authorization", "Bearer " + userToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("code", expiredCode))))
                    .andExpect(status().isBadRequest());

            // 使用最新有效绑定码完成绑定
            mockMvc.perform(post("/api/auth/bind-profile")
                            .header("Authorization", "Bearer " + userToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("code", secondCode))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.needBinding").value(false))
                    .andExpect(jsonPath("$.data.roles[0]").value("MEMBER"))
                    .andExpect(jsonPath("$.data.memberProfile.memberNo").value(tempMemberNo));

            // 同一绑定码再次核销被拒绝（一次性）
            mockMvc.perform(post("/api/auth/bind-profile")
                            .header("Authorization", "Bearer " + userToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("code", secondCode))))
                    .andExpect(status().isConflict());

            Integer auditCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM audit_log WHERE action = 'BIND_PROFILE' AND target_type = 'MEMBER' AND target_id = ?",
                    Integer.class,
                    String.valueOf(memberProfileId)
            );
            assertThat(auditCount).isGreaterThanOrEqualTo(1);
        } finally {
            jdbcTemplate.update("DELETE FROM binding_code WHERE target_profile_id = ? AND target_role = 'MEMBER'", memberProfileId);
            jdbcTemplate.update("DELETE FROM member_profile WHERE id = ?", memberProfileId);
            if (createdUserId != null) {
                jdbcTemplate.update("DELETE FROM sys_user WHERE id = ?", createdUserId);
            }
        }
    }

    private String devLogin(String openid) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/dev-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("openid", openid))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("token").asText();
    }

    private String generateCode(String adminToken, String role, Long profileId) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/admin/auth/binding-codes")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "targetRole", role,
                                "targetProfileId", profileId,
                                "expireHours", 24
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("code").asText();
    }
}
