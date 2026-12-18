package com.gymbooking.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
class AdminSystemIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String adminToken;
    private String memberToken;

    @BeforeEach
    void setUp() throws Exception {
        adminToken = loginAs("dev_admin_001");
        memberToken = loginAs("dev_member_001");
    }

    private String loginAs(String openid) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/dev-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("openid", openid))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("token").asText();
    }

    @Test
    void publicDictAndBookingRulesEndpointsShouldBeAccessibleWithoutAuth() throws Exception {
        mockMvc.perform(get("/api/dicts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.venue_type").isArray())
                .andExpect(jsonPath("$.data.member_status").isArray());

        mockMvc.perform(get("/api/dicts/venue_type"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].dictCode").value("venue_type"));

        mockMvc.perform(get("/api/config/booking-rules"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.storeTimezone").value("Asia/Shanghai"))
                .andExpect(jsonPath("$.data.slotDurationMinutes").isNumber());
    }

    @Test
    void adminSystemEndpointsShouldEnforceAdminRole() throws Exception {
        mockMvc.perform(get("/api/admin/system/dicts/types"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        mockMvc.perform(get("/api/admin/system/configs")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void adminShouldManageDictItemsStoreConfigsAndQueryAuditLogs() throws Exception {
        // 1. 查询字典类型与系统内置字典保护校验
        mockMvc.perform(get("/api/admin/system/dicts/types")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());

        mockMvc.perform(post("/api/admin/system/dicts/member_status/items")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "itemCode", "CUSTOM_TEMP",
                                "itemLabel", "非法自定义状态"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        Long systemItemId = jdbcTemplate.queryForObject(
                "SELECT id FROM sys_dict_item WHERE dict_code = 'member_status' AND item_code = 'ACTIVE'",
                Long.class
        );
        mockMvc.perform(delete("/api/admin/system/dicts/items/" + systemItemId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        // 2. 业务分类字典项完整生命周期：新增 -> 修改 -> 停用 -> 删除
        String tempCode = "TEST_ROOM_" + (System.currentTimeMillis() % 100000);
        MvcResult createRes = mockMvc.perform(post("/api/admin/system/dicts/venue_type/items")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "itemCode", tempCode,
                                "itemLabel", "测试康复室",
                                "tagStyle", "primary",
                                "sortOrder", 99,
                                "remark", "集成测试临时项"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.itemCode").value(tempCode))
                .andReturn();

        JsonNode created = objectMapper.readTree(createRes.getResponse().getContentAsString()).path("data");
        long createdId = created.path("id").asLong();
        assertThat(createdId).isPositive();

        try {
            mockMvc.perform(put("/api/admin/system/dicts/items/" + createdId)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "itemLabel", "测试康复拉伸室",
                                    "tagStyle", "success",
                                    "status", "DISABLED"
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.itemLabel").value("测试康复拉伸室"))
                    .andExpect(jsonPath("$.data.status").value("DISABLED"));

            // 已被场地引用的业务字典项禁止删除
            Long referencedVenueTypeId = jdbcTemplate.queryForObject(
                    "SELECT id FROM sys_dict_item WHERE dict_code = 'venue_type' AND item_code = 'PRIVATE_ROOM'",
                    Long.class
            );
            mockMvc.perform(delete("/api/admin/system/dicts/items/" + referencedVenueTypeId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("CONFLICT"));

            mockMvc.perform(delete("/api/admin/system/dicts/items/" + createdId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk());
        } finally {
            jdbcTemplate.update("DELETE FROM sys_dict_item WHERE id = ?", createdId);
        }

        // 3. 门店规则配置查询、非法参数拦截与正常修改恢复
        String originalCancelCutoff = jdbcTemplate.queryForObject(
                "SELECT config_value FROM store_config WHERE config_key = 'cancel_cutoff_minutes'",
                String.class
        );
        try {
            mockMvc.perform(get("/api/admin/system/configs")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data").isArray());

            mockMvc.perform(put("/api/admin/system/configs")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "configs", Map.of("open_time", "22:00", "close_time", "08:00")
                            ))))
                    .andExpect(status().isBadRequest());

            mockMvc.perform(put("/api/admin/system/configs")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "configs", Map.of("cancel_cutoff_minutes", "90")
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.cancelCutoffMinutes").value(90));
        } finally {
            if (originalCancelCutoff != null) {
                jdbcTemplate.update(
                        "UPDATE store_config SET config_value = ? WHERE config_key = 'cancel_cutoff_minutes'",
                        originalCancelCutoff
                );
            }
        }

        // 4. 审计日志分页与按动作查询
        mockMvc.perform(get("/api/admin/system/audit-logs")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("action", "UPDATE_DICT")
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").isNumber())
                .andExpect(jsonPath("$.data.items[0].action").value("UPDATE_DICT"));
    }
}
