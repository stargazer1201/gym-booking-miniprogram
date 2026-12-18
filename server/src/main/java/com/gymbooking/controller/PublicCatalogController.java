package com.gymbooking.controller;

import com.gymbooking.common.api.ApiResponse;
import com.gymbooking.service.PublicCatalogService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class PublicCatalogController {

    private final PublicCatalogService catalogService;

    public PublicCatalogController(PublicCatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/venues")
    public ApiResponse<List<Map<String, Object>>> listVenues(
            @RequestParam(required = false) String venueType
    ) {
        return ApiResponse.ok(catalogService.listPublicVenues(venueType));
    }

    @GetMapping("/venues/{id}/slots")
    public ApiResponse<Map<String, Object>> getVenueSlots(
            @PathVariable Long id,
            @RequestParam(required = false) LocalDate date
    ) {
        return ApiResponse.ok(catalogService.getVenueSlots(id, date));
    }

    @GetMapping("/coaches")
    public ApiResponse<List<Map<String, Object>>> listCoaches(
            @RequestParam(required = false) String keyword
    ) {
        return ApiResponse.ok(catalogService.listPublicCoaches(keyword));
    }

    @GetMapping("/coaches/{id}/slots")
    public ApiResponse<Map<String, Object>> getCoachSlots(
            @PathVariable Long id,
            @RequestParam(required = false) LocalDate date
    ) {
        return ApiResponse.ok(catalogService.getCoachSlots(id, date));
    }

    @GetMapping("/class-sessions")
    public ApiResponse<List<Map<String, Object>>> listClassSessions(
            @RequestParam(required = false) LocalDate date,
            @RequestParam(required = false) String categoryCode,
            @RequestParam(required = false) Long coachId
    ) {
        return ApiResponse.ok(catalogService.listPublishedGroupClasses(date, categoryCode, coachId));
    }

    @GetMapping("/class-sessions/{id}")
    public ApiResponse<Map<String, Object>> getClassSessionDetail(@PathVariable Long id) {
        return ApiResponse.ok(catalogService.getPublishedGroupClassDetail(id));
    }
}
