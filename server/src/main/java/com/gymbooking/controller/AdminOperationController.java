package com.gymbooking.controller;

import com.gymbooking.common.api.ApiResponse;
import com.gymbooking.security.AuthContext;
import com.gymbooking.service.AdminOperationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.LocalDate;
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
public class AdminOperationController {

    private final AdminOperationService operationService;

    public AdminOperationController(AdminOperationService operationService) {
        this.operationService = operationService;
    }

    @GetMapping("/reservations")
    public ApiResponse<Map<String, Object>> listReservations(
            @RequestParam(required = false) LocalDate date,
            @RequestParam(required = false) String reservationType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String attendanceStatus,
            @RequestParam(required = false) String teachingStatus,
            @RequestParam(required = false) Long memberId,
            @RequestParam(required = false) Long coachId,
            @RequestParam(required = false) Long venueId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(operationService.listReservations(
                date, reservationType, status, attendanceStatus, teachingStatus,
                memberId, coachId, venueId, keyword, page, size
        ));
    }

    @PostMapping("/reservations/{id}/cancel")
    public ApiResponse<Map<String, Object>> adminCancelReservation(
            @PathVariable Long id,
            @Valid @RequestBody AdminCancelRequest req
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(operationService.adminCancelReservation(id, req.reasonCode(), req.reason()));
    }

    @PutMapping("/reservations/{id}/attendance")
    public ApiResponse<Map<String, Object>> correctAttendance(
            @PathVariable Long id,
            @Valid @RequestBody CorrectAttendanceRequest req
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(operationService.correctAttendance(id, req.attendanceStatus(), req.reason()));
    }

    @PutMapping("/sessions/{id}/teaching")
    public ApiResponse<Map<String, Object>> correctTeaching(
            @PathVariable Long id,
            @Valid @RequestBody CorrectTeachingRequest req
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(operationService.correctTeachingRecord(id, req.teachingStatus(), req.summary(), req.reason()));
    }

    @GetMapping("/teaching-records")
    public ApiResponse<Map<String, Object>> listTeachingRecords(
            @RequestParam(required = false) LocalDate date,
            @RequestParam(required = false) Long coachId,
            @RequestParam(required = false) String sessionType,
            @RequestParam(required = false) String teachingStatus,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(operationService.listTeachingRecords(date, coachId, sessionType, teachingStatus, page, size));
    }

    public record AdminCancelRequest(
            String reasonCode,
            @NotBlank(message = "取消原因不能为空") String reason
    ) {
    }

    public record CorrectAttendanceRequest(
            @NotBlank(message = "到课状态不能为空") String attendanceStatus,
            @NotBlank(message = "更正原因不能为空") String reason
    ) {
    }

    public record CorrectTeachingRequest(
            String teachingStatus,
            String summary,
            @NotBlank(message = "更正原因不能为空") String reason
    ) {
    }
}
