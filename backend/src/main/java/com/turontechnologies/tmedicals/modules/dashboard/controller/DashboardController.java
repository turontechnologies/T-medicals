package com.turontechnologies.tmedicals.modules.dashboard.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Contract §4.1. */
@Tag(name = "Dashboard")
@RestController
@RequestMapping("${app.api.base-path}/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboard;

    @GetMapping
    public ApiResponse<DashboardResponse> get() {
        return ApiResponse.ok(dashboard.get());
    }
}
