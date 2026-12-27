package com.turontechnologies.tmedicals.modules.platform.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.common.csv.Csv;
import com.turontechnologies.tmedicals.common.csv.Exports;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformFinance.Series;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformFinance.Summary;
import com.turontechnologies.tmedicals.modules.platform.service.PlatformFinanceService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Contract §16.5. */
@Tag(name = "Platform finance")
@RestController
@RequestMapping("${app.api.base-path}/platform/finance")
@RequiredArgsConstructor
public class PlatformFinanceController {

    private static final Sort NEWEST = Sort.by(Sort.Order.desc("at"), Sort.Order.desc("id"));

    private final PlatformFinanceService finance;

    @GetMapping
    public ApiResponse<Summary> summary() {
        return ApiResponse.ok(finance.summary());
    }

    @GetMapping("/series")
    public ApiResponse<Series> series(@RequestParam(defaultValue = "monthly") String granularity) {
        return ApiResponse.ok(finance.series(granularity));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        var rows = finance.export(from, to, Exports.firstRows(NEWEST));
        Exports.checkSize(rows.size());
        return Csv.download(Exports.filename("tmedical-commission", from, to),
                List.of("Transaction", "Date", "Hospital", "Service", "Type", "Method", "Amount (NGN)",
                        "Commission (NGN)"),
                rows.stream()
                        .map(r -> List.<Object>of(r.tx().id(), Exports.date(r.tx().at()), r.hospitalName(),
                                r.tx().service().label(), r.tx().type().label(), r.tx().method().label(),
                                r.tx().amount(), r.tx().platformFee()))
                        .toList());
    }
}
