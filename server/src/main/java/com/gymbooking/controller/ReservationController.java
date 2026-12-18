package com.gymbooking.controller;

import com.gymbooking.common.api.ApiResponse;
import com.gymbooking.security.AuthContext;
import com.gymbooking.security.AuthUser;
import com.gymbooking.service.ReservationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.LocalDateTime;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ReservationController {

    private final ReservationService reservationService;

    public ReservationController(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    @PostMapping("/reservations")
    public ApiResponse<Map<String, Object>> createReservation(
            @RequestHeader(value = "Idempotency-Key", required = false) String headerKey,
            @Valid @RequestBody CreateReservationRequest req
    ) {
        AuthUser current = AuthContext.requireUser();
        String effectiveKey = (req.idempotencyKey() != null && !req.idempotencyKey().isBlank())
                ? req.idempotencyKey()
                : headerKey;
        return ApiResponse.ok(reservationService.createReservation(
                current,
                req.reservationType(),
                effectiveKey,
                req.sessionId(),
                req.coachId(),
                req.venueId(),
                req.startTime(),
                req.endTime(),
                req.memberRemark()
        ));
    }

    @GetMapping("/me/reservations")
    public ApiResponse<Map<String, Object>> listMyReservations(
            @RequestParam(defaultValue = "ALL") String tab,
            @RequestParam(required = false) String reservationType,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AuthUser current = AuthContext.requireUser();
        return ApiResponse.ok(reservationService.listMyReservations(current, tab, reservationType, page, size));
    }

    @GetMapping("/me/reservations/{id}")
    public ApiResponse<Map<String, Object>> getMyReservationDetail(@PathVariable Long id) {
        AuthUser current = AuthContext.requireUser();
        return ApiResponse.ok(reservationService.getReservationDetailForMember(current, id));
    }

    @PostMapping("/me/reservations/{id}/cancel")
    public ApiResponse<Map<String, Object>> cancelMyReservation(
            @PathVariable Long id,
            @RequestBody(required = false) CancelReservationRequest req
    ) {
        AuthUser current = AuthContext.requireUser();
        String reasonCode = req != null ? req.reasonCode() : null;
        String reason = req != null ? req.reason() : null;
        return ApiResponse.ok(reservationService.cancelMyReservation(current, id, reasonCode, reason));
    }

    public record CreateReservationRequest(
            @NotBlank(message = "预约类型不能为空") String reservationType,
            String idempotencyKey,
            Long sessionId,
            Long coachId,
            Long venueId,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String memberRemark
    ) {
    }

    public record CancelReservationRequest(
            String reasonCode,
            String reason
    ) {
    }
}
