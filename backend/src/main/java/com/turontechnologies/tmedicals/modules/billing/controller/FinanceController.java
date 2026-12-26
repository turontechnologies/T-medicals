package com.turontechnologies.tmedicals.modules.billing.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.modules.billing.dto.FinanceReport.Series;
import com.turontechnologies.tmedicals.modules.billing.dto.FinanceReport.Summary;
import com.turontechnologies.tmedicals.modules.billing.service.FinanceReportService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Contract §10. */
@Tag(name = "Finance")
@RestController
@RequestMapping("${app.api.base-path}/finance")
@RequiredArgsConstructor
public class FinanceController {

    private final FinanceReportService reports;

    @GetMapping("/summary")
    public ApiResponse<Summary> summary(@RequestParam(defaultValue = "month") String period,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to) {
        return ApiResponse.ok(reports.summary(period, from, to));
    }

    @GetMapping("/series")
    public ApiResponse<Series> series(@RequestParam(defaultValue = "monthly") String granularity) {
        return ApiResponse.ok(reports.series(granularity));
    }
}
