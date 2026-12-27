package com.turontechnologies.tmedicals.modules.platform.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformDashboard;
import com.turontechnologies.tmedicals.modules.platform.service.PlatformDashboardService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Contract §16.1. */
@Tag(name = "Platform dashboard")
@RestController
@RequestMapping("${app.api.base-path}/platform/dashboard")
@RequiredArgsConstructor
public class PlatformDashboardController {

    private final PlatformDashboardService dashboard;

    @GetMapping
    public ApiResponse<PlatformDashboard> get(@RequestParam(defaultValue = "month") String revenuePeriod) {
        return ApiResponse.ok(dashboard.get(revenuePeriod));
    }
}
