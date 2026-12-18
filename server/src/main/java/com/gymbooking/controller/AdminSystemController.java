package com.gymbooking.controller;

import com.gymbooking.common.api.ApiResponse;
import com.gymbooking.security.AuthContext;
import com.gymbooking.service.AuditLogService;
import com.gymbooking.service.DictService;
import com.gymbooking.service.StoreConfigService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/system")
public class AdminSystemController {

    private final DictService dictService;
    private final StoreConfigService storeConfigService;
    private final AuditLogService auditLogService;

    public AdminSystemController(
            DictService dictService,
            StoreConfigService storeConfigService,
            AuditLogService auditLogService
    ) {
        this.dictService = dictService;
        this.storeConfigService = storeConfigService;
        this.auditLogService = auditLogService;
    }

    @GetMapping("/dicts/types")
    public ApiResponse<List<Map<String, Object>>> listDictTypes() {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(dictService.listDictTypesForAdmin());
    }

    @GetMapping("/dicts/{dictCode}/items")
    public ApiResponse<List<Map<String, Object>>> listDictItems(@PathVariable String dictCode) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(dictService.listItemsForAdmin(dictCode));
    }

    @PostMapping("/dicts/{dictCode}/items")
    public ApiResponse<Map<String, Object>> createDictItem(
            @PathVariable String dictCode,
            @Valid @RequestBody CreateDictItemRequest request
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(dictService.createDictItem(
                dictCode,
                request.itemCode(),
                request.itemLabel(),
                request.tagStyle(),
                request.sortOrder(),
                request.remark()
        ));
    }

    @PutMapping("/dicts/items/{id}")
    public ApiResponse<Map<String, Object>> updateDictItem(
            @PathVariable Long id,
            @RequestBody UpdateDictItemRequest request
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(dictService.updateDictItem(
                id,
                request.itemLabel(),
                request.tagStyle(),
                request.sortOrder(),
                request.status(),
                request.remark()
        ));
    }

    @DeleteMapping("/dicts/items/{id}")
    public ApiResponse<Void> deleteDictItem(@PathVariable Long id) {
        AuthContext.requireRole("ADMIN");
        dictService.deleteDictItem(id);
        return ApiResponse.ok("删除成功", null);
    }

    @GetMapping("/configs")
    public ApiResponse<List<Map<String, Object>>> listConfigs() {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(storeConfigService.listConfigsForAdmin());
    }

    @PutMapping("/configs")
    public ApiResponse<Map<String, Object>> updateConfigs(@Valid @RequestBody UpdateConfigsRequest request) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(storeConfigService.updateConfigs(request.configs()));
    }

    @GetMapping("/audit-logs")
    public ApiResponse<Map<String, Object>> listAuditLogs(
            @RequestParam(required = false) String action,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AuthContext.requireRole("ADMIN");
        return ApiResponse.ok(auditLogService.listLogs(action, page, size));
    }

    public record CreateDictItemRequest(
            @NotBlank(message = "字典项编码不能为空") String itemCode,
            @NotBlank(message = "字典项名称不能为空") String itemLabel,
            String tagStyle,
            Integer sortOrder,
            String remark
    ) {
    }

    public record UpdateDictItemRequest(
            String itemLabel,
            String tagStyle,
            Integer sortOrder,
            String status,
            String remark
    ) {
    }

    public record UpdateConfigsRequest(
            @NotEmpty(message = "配置变更不能为空") Map<String, String> configs
    ) {
    }
}
