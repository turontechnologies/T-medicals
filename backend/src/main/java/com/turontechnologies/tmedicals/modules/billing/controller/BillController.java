package com.turontechnologies.tmedicals.modules.billing.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.csv.Csv;
import com.turontechnologies.tmedicals.common.csv.Exports;
import com.turontechnologies.tmedicals.modules.billing.dto.BillResponse;
import com.turontechnologies.tmedicals.modules.billing.dto.BillRow;
import com.turontechnologies.tmedicals.modules.billing.dto.PaymentInput;
import com.turontechnologies.tmedicals.modules.billing.dto.PaymentResult;
import com.turontechnologies.tmedicals.modules.billing.dto.ReasonInput;
import com.turontechnologies.tmedicals.modules.billing.dto.RefundDecisionInput;
import com.turontechnologies.tmedicals.modules.billing.dto.RefundDecisionResult;
import com.turontechnologies.tmedicals.modules.billing.dto.RefundInput;
import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.service.BillFilter;
import com.turontechnologies.tmedicals.modules.billing.service.BillingService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Bills")
@RestController
@RequestMapping("${app.api.base-path}/bills")
@RequiredArgsConstructor
public class BillController {

    static final Sort NEWEST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final BillingService billing;

    @GetMapping
    public ApiResponse<PageResponse<BillRow>> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) BillService service,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100), NEWEST);
        return ApiResponse.ok(billing.list(new BillFilter(q, service, status, from, to), pageable));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) BillService service,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        List<BillRow> rows =
                billing.export(new BillFilter(q, service, status, from, to), Exports.firstRows(NEWEST));
        Exports.checkSize(rows.size());
        return Csv.download(
                Exports.filename("bills", from, to),
                List.of("Bill reference", "Patient", "Patient ID", "Service", "Amount billed", "Amount paid",
                        "Balance", "Status", "Date created"),
                rows.stream()
                        .map(r -> List.<Object>of(r.id(), r.patient() == null ? "" : r.patient().name(),
                                r.patientId(), r.service().label(), r.totals().total(), r.totals().net(),
                                r.totals().balance(), r.totals().status().label(), Exports.date(r.createdAt())))
                        .toList());
    }

    @GetMapping("/{id}")
    public ApiResponse<BillResponse> get(@PathVariable String id) {
        return ApiResponse.ok(billing.get(id));
    }

    @PostMapping("/{id}/payments")
    public ApiResponse<PaymentResult> pay(@PathVariable String id, @Valid @RequestBody PaymentInput input) {
        return ApiResponse.ok("Payment recorded.", billing.payOffline(id, input));
    }

    @PostMapping("/{id}/refund")
    public ApiResponse<BillResponse> requestRefund(@PathVariable String id, @Valid @RequestBody RefundInput input) {
        return ApiResponse.ok("Refund sent for approval.", billing.requestRefund(id, input));
    }

    @PostMapping("/{id}/refund/decision")
    public ApiResponse<RefundDecisionResult> decideRefund(
            @PathVariable String id, @Valid @RequestBody RefundDecisionInput input) {
        var result = billing.decideRefund(id, input);
        return ApiResponse.ok(input.approve() ? "Refund approved." : "Refund rejected.", result);
    }

    @PostMapping("/{id}/cancel")
    public ApiResponse<BillResponse> cancel(@PathVariable String id, @Valid @RequestBody ReasonInput input) {
        return ApiResponse.ok("Bill cancelled.", billing.cancel(id, input.reason()));
    }
}
