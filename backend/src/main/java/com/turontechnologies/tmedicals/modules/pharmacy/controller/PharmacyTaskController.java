package com.turontechnologies.tmedicals.modules.pharmacy.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.BillQtyInput;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.CancelInput;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.DecisionInput;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.DispenseInput;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.PharmacyCounts;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.PharmacyTaskResponse;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.PharmacyTaskRow;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.SubstitutionInput;
import com.turontechnologies.tmedicals.modules.pharmacy.service.PharmacyTaskService;
import com.turontechnologies.tmedicals.modules.pharmacy.service.PharmacyTaskService.View;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Contract §7.1–7.8, plus the profile's Prescriptions section (§5.8). */
@Tag(name = "Pharmacy: prescriptions")
@RestController
@RequestMapping("${app.api.base-path}")
@RequiredArgsConstructor
public class PharmacyTaskController {

    private final PharmacyTaskService tasks;

    @GetMapping("/pharmacy/tasks")
    public ApiResponse<PageResponse<PharmacyTaskRow>> list(
            @RequestParam(required = false) String view,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(tasks.list(View.parse(view), q, page, size));
    }

    @GetMapping("/pharmacy/tasks/counts")
    public ApiResponse<PharmacyCounts> counts() {
        return ApiResponse.ok(tasks.counts());
    }

    @GetMapping("/pharmacy/tasks/{id}")
    public ApiResponse<PharmacyTaskResponse> get(@PathVariable String id) {
        return ApiResponse.ok(tasks.get(id));
    }

    @PutMapping("/pharmacy/tasks/{id}/items/{i}/bill-quantity")
    public ApiResponse<PharmacyTaskResponse> billQuantity(
            @PathVariable String id, @PathVariable int i, @Valid @RequestBody BillQtyInput in) {
        return ApiResponse.ok("Bill updated.", tasks.adjustBillQty(id, i, in));
    }

    @PostMapping("/pharmacy/tasks/{id}/items/{i}/substitution")
    public ApiResponse<PharmacyTaskResponse> substitute(
            @PathVariable String id, @PathVariable int i, @Valid @RequestBody SubstitutionInput in) {
        return ApiResponse.ok("Sent to the doctor.", tasks.proposeSubstitute(id, i, in));
    }

    @PostMapping("/pharmacy/tasks/{id}/items/{i}/substitution/decision")
    public ApiResponse<PharmacyTaskResponse> decide(
            @PathVariable String id, @PathVariable int i, @Valid @RequestBody DecisionInput in) {
        return ApiResponse.ok(in.approve() ? "Substitution approved." : "Substitution rejected.",
                tasks.decideSubstitute(id, i, in.approve()));
    }

    @PostMapping("/pharmacy/tasks/{id}/dispense")
    public ApiResponse<PharmacyTaskResponse> dispense(@PathVariable String id, @Valid @RequestBody DispenseInput in) {
        return ApiResponse.ok("Dispensed.", tasks.dispense(id, in.quantities()));
    }

    @PostMapping("/pharmacy/tasks/{id}/cancel")
    public ApiResponse<PharmacyTaskResponse> cancel(@PathVariable String id, @Valid @RequestBody CancelInput in) {
        var result = tasks.cancel(id, in.reason());
        return ApiResponse.ok(PharmacyTaskService.cancelMessage(result.refundRequested()), result.task());
    }

    @GetMapping("/patients/{id}/prescriptions")
    public ApiResponse<PageResponse<PharmacyTaskRow>> forPatient(
            @PathVariable String id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(tasks.forPatient(id, page, size));
    }
}
