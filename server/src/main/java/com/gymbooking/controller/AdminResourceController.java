package com.gymbooking.controller;

import com.gymbooking.common.api.ApiResponse;
import com.gymbooking.security.AuthContext;
import com.gymbooking.service.AdminResourceService;
import com.gymbooking.service.AuthService;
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
public class AdminResourceController {

    private final AdminResourceService resourceService;
    private final AuthService authService;

    public AdminResourceController(AdminResourceService resourceService, AuthService authService) {
        this.resourceService = resourceService;
        this.authService = authService;
    }

    // ==================== 会员管理 ====================

    @GetMapping("/members")
    public ApiResponse<Map<String, Object>> listMembers(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(resourceService.listMembers(keyword, status, page, size));
    }

    @PostMapping("/members")
    public ApiResponse<Map<String, Object>> createMember(@Valid @RequestBody CreateMemberRequest req) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(resourceService.createMember(
                req.memberNo(), req.name(), req.gender(), req.phone(), req.status(), req.validUntil(), req.remark()
        ));
    }

    @PutMapping("/members/{id}")
    public ApiResponse<Map<String, Object>> updateMember(
            @PathVariable Long id,
            @RequestBody UpdateMemberRequest req
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(resourceService.updateMember(
                id, req.name(), req.gender(), req.phone(), req.status(), req.validUntil(), req.remark()
        ));
    }

    @PostMapping("/members/{id}/binding-code")
    public ApiResponse<Map<String, Object>> createMemberBindingCode(
            @PathVariable Long id,
            @RequestParam(required = false) Integer expireHours
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(authService.generateBindingCode("MEMBER", id, expireHours));
    }

    // ==================== 教练与可用时段 ====================

    @GetMapping("/coaches")
    public ApiResponse<List<Map<String, Object>>> listCoaches(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(resourceService.listCoaches(keyword, status));
    }

    @PostMapping("/coaches")
    public ApiResponse<Map<String, Object>> createCoach(@Valid @RequestBody CreateCoachRequest req) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(resourceService.createCoach(
                req.coachNo(), req.name(), req.phone(), req.specialty(), req.bio(), req.avatarUrl(), req.status()
        ));
    }

    @PutMapping("/coaches/{id}")
    public ApiResponse<Map<String, Object>> updateCoach(
            @PathVariable Long id,
            @RequestBody UpdateCoachRequest req
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(resourceService.updateCoach(
                id, req.name(), req.phone(), req.specialty(), req.bio(), req.avatarUrl(), req.status()
        ));
    }

    @PostMapping("/coaches/{id}/binding-code")
    public ApiResponse<Map<String, Object>> createCoachBindingCode(
            @PathVariable Long id,
            @RequestParam(required = false) Integer expireHours
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(authService.generateBindingCode("COACH", id, expireHours));
    }

    @GetMapping("/coach-slots")
    public ApiResponse<List<Map<String, Object>>> listCoachSlots(
            @RequestParam(required = false) Long coachId,
            @RequestParam(required = false) LocalDate slotDate
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(resourceService.listCoachSlots(coachId, slotDate));
    }

    @PostMapping("/coach-slots")
    public ApiResponse<Map<String, Object>> createCoachSlot(@Valid @RequestBody CreateCoachSlotRequest req) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(resourceService.createCoachSlot(req.coachId(), req.startTime(), req.endTime(), req.venueId()));
    }

    @PutMapping("/coach-slots/{id}/status")
    public ApiResponse<Void> updateCoachSlotStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateStatusRequest req
    ) {
        AuthContext.requireRole("ADMIN");
        resourceService.updateCoachSlotStatus(id, req.status());
        return ApiResponse.ok("状态已更新", null);
    }

    // ==================== 场地与开放时段 ====================

    @GetMapping("/venues")
    public ApiResponse<List<Map<String, Object>>> listVenues(
            @RequestParam(required = false) String venueType,
            @RequestParam(required = false) String status
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(resourceService.listVenues(venueType, status));
    }

    @PostMapping("/venues")
    public ApiResponse<Map<String, Object>> createVenue(@Valid @RequestBody CreateVenueRequest req) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(resourceService.createVenue(
                req.venueCode(), req.name(), req.venueType(), req.description(), req.capacity(), req.status()
        ));
    }

    @PutMapping("/venues/{id}")
    public ApiResponse<Map<String, Object>> updateVenue(
            @PathVariable Long id,
            @RequestBody UpdateVenueRequest req
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(resourceService.updateVenue(
                id, req.name(), req.venueType(), req.description(), req.capacity(), req.status()
        ));
    }

    @GetMapping("/venue-slots")
    public ApiResponse<List<Map<String, Object>>> listVenueSlots(
            @RequestParam(required = false) Long venueId,
            @RequestParam(required = false) LocalDate slotDate
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(resourceService.listVenueSlots(venueId, slotDate));
    }

    @PostMapping("/venue-slots")
    public ApiResponse<Map<String, Object>> createVenueSlot(@Valid @RequestBody CreateVenueSlotRequest req) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(resourceService.createVenueSlot(req.venueId(), req.startTime(), req.endTime()));
    }

    @PutMapping("/venue-slots/{id}/status")
    public ApiResponse<Void> updateVenueSlotStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateStatusRequest req
    ) {
        AuthContext.requireRole("ADMIN");
        resourceService.updateVenueSlotStatus(id, req.status());
        return ApiResponse.ok("状态已更新", null);
    }

    public record CreateMemberRequest(
            String memberNo,
            @NotBlank(message = "会员姓名不能为空") String name,
            String gender,
            String phone,
            String status,
            @NotNull(message = "会员有效期截止日不能为空") LocalDate validUntil,
            String remark
    ) {
    }

    public record UpdateMemberRequest(
            String name,
            String gender,
            String phone,
            String status,
            LocalDate validUntil,
            String remark
    ) {
    }

    public record CreateCoachRequest(
            String coachNo,
            @NotBlank(message = "教练姓名不能为空") String name,
            String phone,
            String specialty,
            String bio,
            String avatarUrl,
            String status
    ) {
    }

    public record UpdateCoachRequest(
            String name,
            String phone,
            String specialty,
            String bio,
            String avatarUrl,
            String status
    ) {
    }

    public record CreateCoachSlotRequest(
            @NotNull(message = "教练ID不能为空") Long coachId,
            @NotNull(message = "开始时间不能为空") LocalDateTime startTime,
            @NotNull(message = "结束时间不能为空") LocalDateTime endTime,
            Long venueId
    ) {
    }

    public record CreateVenueRequest(
            String venueCode,
            @NotBlank(message = "场地名称不能为空") String name,
            @NotBlank(message = "场地类型不能为空") String venueType,
            String description,
            Integer capacity,
            String status
    ) {
    }

    public record UpdateVenueRequest(
            String name,
            String venueType,
            String description,
            Integer capacity,
            String status
    ) {
    }

    public record CreateVenueSlotRequest(
            @NotNull(message = "场地ID不能为空") Long venueId,
            @NotNull(message = "开始时间不能为空") LocalDateTime startTime,
            @NotNull(message = "结束时间不能为空") LocalDateTime endTime
    ) {
    }

    public record UpdateStatusRequest(
            @NotBlank(message = "状态不能为空") String status
    ) {
    }
}
