package com.gymbooking.controller;

import com.gymbooking.common.api.ApiResponse;
import com.gymbooking.service.DictService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dicts")
public class DictController {

    private final DictService dictService;

    public DictController(DictService dictService) {
        this.dictService = dictService;
    }

    @GetMapping
    public ApiResponse<Map<String, List<Map<String, Object>>>> allEnabled() {
        return ApiResponse.ok(dictService.getAllEnabledDictsGrouped());
    }

    @GetMapping("/{dictCode}")
    public ApiResponse<List<Map<String, Object>>> itemsByType(@PathVariable String dictCode) {
        return ApiResponse.ok(dictService.getEnabledItemsByDictCode(dictCode));
    }
}
