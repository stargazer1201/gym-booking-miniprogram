package com.gymbooking.controller;

import com.gymbooking.common.api.ApiResponse;
import com.gymbooking.service.StoreConfigService;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/config")
public class StoreConfigController {

    private final StoreConfigService storeConfigService;

    public StoreConfigController(StoreConfigService storeConfigService) {
        this.storeConfigService = storeConfigService;
    }

    @GetMapping("/booking-rules")
    public ApiResponse<Map<String, Object>> bookingRules() {
        return ApiResponse.ok(storeConfigService.getPublicBookingRules());
    }
}
