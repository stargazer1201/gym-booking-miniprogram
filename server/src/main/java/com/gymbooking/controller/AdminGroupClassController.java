package com.gymbooking.controller;

import com.gymbooking.common.api.ApiResponse;
import com.gymbooking.security.AuthContext;
import com.gymbooking.service.AdminGroupClassService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
public class AdminGroupClassController {

    private final AdminGroupClassService groupClassService;

    public AdminGroupClassController(AdminGroupClassService groupClassService) {
        this.groupClassService = groupClassService;
    }

    @GetMapping("/course-templates")
    public ApiResponse<List<Map<String, Object>>> listTemplates(
            @RequestParam(required = false) String categoryCode,
            @RequestParam(required = false) String status
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(groupClassService.listTemplates(categoryCode, status));
    }

    @PostMapping("/course-templates")
    public ApiResponse<Map<String, Object>> createTemplate(@Valid @RequestBody CreateTemplateRequest req) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(groupClassService.createTemplate(
                req.name(), req.categoryCode(), req.durationMinutes(), req.description(), req.status()
        ));
    }

    @PutMapping("/course-templates/{id}")
    public ApiResponse<Map<String, Object>> updateTemplate(
            @PathVariable Long id,
            @RequestBody UpdateTemplateRequest req
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(groupClassService.updateTemplate(
                id, req.name(), req.categoryCode(), req.durationMinutes(), req.description(), req.status()
        ));
    }

    @GetMapping("/class-sessions")
    public ApiResponse<List<Map<String, Object>>> listSessions(
            @RequestParam(required = false) LocalDate sessionDate,
            @RequestParam(required = false) String sessionStatus,
            @RequestParam(required = false) Long coachId,
            @RequestParam(required = false) Long venueId
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(groupClassService.listGroupSessions(sessionDate, sessionStatus, coachId, venueId));
    }

    @PostMapping("/class-sessions")
    public ApiResponse<Map<String, Object>> createSession(@Valid @RequestBody CreateSessionRequest req) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(groupClassService.createGroupSession(
                req.courseTemplateId(),
                req.title(),
                req.coachId(),
                req.venueId(),
                req.startTime(),
                req.endTime(),
                req.capacity(),
                Boolean.TRUE.equals(req.publishImmediately())
        ));
    }

    @PutMapping("/class-sessions/{id}")
    public ApiResponse<Map<String, Object>> updateDraftSession(
            @PathVariable Long id,
            @RequestBody UpdateSessionRequest req
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(groupClassService.updateDraftGroupSession(
                id, req.title(), req.coachId(), req.venueId(), req.startTime(), req.endTime(), req.capacity()
        ));
    }

    @PostMapping("/class-sessions/{id}/publish")
    public ApiResponse<Map<String, Object>> publishSession(@PathVariable Long id) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(groupClassService.publishGroupSession(id));
    }

    @PostMapping("/class-sessions/{id}/cancel")
    public ApiResponse<Map<String, Object>> cancelSession(
            @PathVariable Long id,
            @Valid @RequestBody CancelSessionRequest req
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(groupClassService.cancelGroupSession(id, req.reasonCode(), req.reason()));
    }

    public record CreateTemplateRequest(
            @NotBlank(message = "课程模板名称不能为空") String name,
            @NotBlank(message = "课程分类编码不能为空") String categoryCode,
            Integer durationMinutes,
            String description,
            String status
    ) {
    }

    public record UpdateTemplateRequest(
            String name,
            String categoryCode,
            Integer durationMinutes,
            String description,
            String status
    ) {
    }

    public record CreateSessionRequest(
            @NotNull(message = "课程模板ID不能为空") Long courseTemplateId,
            String title,
            @NotNull(message = "教练ID不能为空") Long coachId,
            @NotNull(message = "场地ID不能为空") Long venueId,
            @NotNull(message = "开始时间不能为空") LocalDateTime startTime,
            @NotNull(message = "结束时间不能为空") LocalDateTime endTime,
            @NotNull(message = "课程容量不能为空") Integer capacity,
            Boolean publishImmediately
    ) {
    }

    public record UpdateSessionRequest(
            String title,
            Long coachId,
            Long venueId,
            LocalDateTime startTime,
            LocalDateTime endTime,
            Integer capacity
    ) {
    }

    public record CancelSessionRequest(
            String reasonCode,
            @NotBlank(message = "整场取消原因不能为空") String reason
    ) {
    }
}
