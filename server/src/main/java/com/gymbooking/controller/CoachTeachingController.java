package com.gymbooking.controller;

import com.gymbooking.common.api.ApiResponse;
import com.gymbooking.security.AuthContext;
import com.gymbooking.security.AuthUser;
import com.gymbooking.service.CoachTeachingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.LocalDate;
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
@RequestMapping("/api")
public class CoachTeachingController {

    private final CoachTeachingService teachingService;

    public CoachTeachingController(CoachTeachingService teachingService) {
        this.teachingService = teachingService;
    }

    @GetMapping("/coach/schedule")
    public ApiResponse<List<Map<String, Object>>> getCoachSchedule(
            @RequestParam(required = false) LocalDate date,
            @RequestParam(required = false) LocalDate startDate,
            @RequestParam(required = false) LocalDate endDate,
            @RequestParam(required = false) String sessionType
    ) {
        AuthContext.requireRole("COACH");
        AuthUser current = AuthContext.requireUser();
        return ApiResponse.ok(teachingService.listMySchedule(current, date, startDate, endDate, sessionType));
    }

    @GetMapping("/coach/sessions/{id}/members")
    public ApiResponse<Map<String, Object>> getSessionMembers(@PathVariable Long id) {
        AuthContext.requireRole("COACH");
        AuthUser current = AuthContext.requireUser();
        return ApiResponse.ok(teachingService.getSessionMembers(current, id));
    }

    @PutMapping("/coach/reservations/{id}/attendance")
    public ApiResponse<Map<String, Object>> markAttendance(
            @PathVariable Long id,
            @Valid @RequestBody MarkAttendanceRequest req
    ) {
        AuthContext.requireRole("COACH");
        AuthUser current = AuthContext.requireUser();
        return ApiResponse.ok(teachingService.markAttendance(current, id, req.attendanceStatus()));
    }

    @PostMapping("/coach/sessions/{id}/complete")
    public ApiResponse<Map<String, Object>> completeTeaching(
            @PathVariable Long id,
            @RequestBody(required = false) CompleteTeachingRequest req
    ) {
        AuthContext.requireRole("COACH");
        AuthUser current = AuthContext.requireUser();
        String summary = req != null ? req.summary() : null;
        return ApiResponse.ok(teachingService.completeTeaching(current, id, summary));
    }

    @GetMapping("/coach/history")
    public ApiResponse<Map<String, Object>> getCoachHistory(
            @RequestParam(required = false) LocalDate startDate,
            @RequestParam(required = false) LocalDate endDate,
            @RequestParam(required = false) String sessionType,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AuthContext.requireRole("COACH");
        AuthUser current = AuthContext.requireUser();
        return ApiResponse.ok(teachingService.listMyHistory(current, startDate, endDate, sessionType, page, size));
    }

    @GetMapping("/me/training-records")
    public ApiResponse<Map<String, Object>> getMemberTrainingRecords(
            @RequestParam(required = false) String reservationType,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AuthContext.requireRole("MEMBER");
        AuthUser current = AuthContext.requireUser();
        return ApiResponse.ok(teachingService.listMemberTrainingRecords(current, reservationType, page, size));
    }

    public record MarkAttendanceRequest(
            @NotBlank(message = "到课状态不能为空") String attendanceStatus
    ) {
    }

    public record CompleteTeachingRequest(
            String summary
    ) {
    }
}
