package com.turontechnologies.tmedicals.modules.billing.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.csv.Csv;
import com.turontechnologies.tmedicals.common.csv.Exports;
import com.turontechnologies.tmedicals.modules.billing.dto.Receipt;
import com.turontechnologies.tmedicals.modules.billing.dto.TransactionResponse;
import com.turontechnologies.tmedicals.modules.billing.entity.BillService;
import com.turontechnologies.tmedicals.modules.billing.entity.PaymentMethod;
import com.turontechnologies.tmedicals.modules.billing.entity.TransactionType;
import com.turontechnologies.tmedicals.modules.billing.service.BillingService;
import com.turontechnologies.tmedicals.modules.billing.service.TransactionService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Transactions")
@RestController
@RequestMapping("${app.api.base-path}/transactions")
@RequiredArgsConstructor
public class TransactionController {

    private static final Sort NEWEST = Sort.by(Sort.Order.desc("at"), Sort.Order.desc("id"));

    private final TransactionService transactions;
    private final BillingService billing;

    @GetMapping
    public ApiResponse<PageResponse<TransactionResponse>> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String billId,
            @RequestParam(required = false) PaymentMethod method,
            @RequestParam(required = false) BillService service,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100), NEWEST);
        return ApiResponse.ok(transactions.list(
                new TransactionService.Filter(q, billId, method, service, type, from, to), pageable));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String billId,
            @RequestParam(required = false) PaymentMethod method,
            @RequestParam(required = false) BillService service,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        List<TransactionResponse> rows = transactions.export(
                new TransactionService.Filter(q, billId, method, service, type, from, to), Exports.firstRows(NEWEST));
        Exports.checkSize(rows.size());
        return Csv.download(
                Exports.filename("transactions", from, to),
                List.of("Transaction reference", "Type", "Bill reference", "Patient", "Service", "Amount", "Method",
                        "Payment reference", "Status", "Date", "Recorded by"),
                rows.stream()
                        .map(t -> List.<Object>of(t.id(), t.type().label(), t.billId(),
                                t.patientName() == null ? "" : t.patientName(), t.service().label(),
                                t.type() == TransactionType.REFUND ? -t.amount() : t.amount(), t.method().label(),
                                t.reference(), t.status().label(), Exports.date(t.at()), t.recordedBy().name()))
                        .toList());
    }

    @GetMapping("/{id}/receipt")
    public ApiResponse<Receipt> receipt(@PathVariable String id) {
        return ApiResponse.ok(billing.receipt(id));
    }
}
