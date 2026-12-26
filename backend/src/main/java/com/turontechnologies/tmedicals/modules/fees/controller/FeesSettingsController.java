package com.turontechnologies.tmedicals.modules.fees.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.modules.fees.dto.FeesDtos.AmountInput;
import com.turontechnologies.tmedicals.modules.fees.dto.FeesDtos.ArchivedInput;
import com.turontechnologies.tmedicals.modules.fees.dto.FeesDtos.ConsultTypeInput;
import com.turontechnologies.tmedicals.modules.fees.dto.FeesDtos.ConsultTypeView;
import com.turontechnologies.tmedicals.modules.fees.dto.FeesDtos.FeesView;
import com.turontechnologies.tmedicals.modules.fees.dto.FeesDtos.LabTestInput;
import com.turontechnologies.tmedicals.modules.fees.dto.FeesDtos.LabTestView;
import com.turontechnologies.tmedicals.modules.fees.dto.FeesDtos.Registration;
import com.turontechnologies.tmedicals.modules.fees.service.FeesSettingsService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Contract §13.3. */
@Tag(name = "Settings")
@RestController
@RequestMapping("${app.api.base-path}/settings/fees")
@RequiredArgsConstructor
public class FeesSettingsController {

    private final FeesSettingsService fees;

    @GetMapping
    public ApiResponse<FeesView> fees() {
        return ApiResponse.ok(fees.fees());
    }

    @PutMapping("/registration")
    public ApiResponse<Registration> registration(@RequestBody AmountInput input) {
        return ApiResponse.ok("Registration fee saved.", fees.setRegistration(input == null ? null : input.amount()));
    }

    @PostMapping("/consult-types")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ConsultTypeView> addConsultType(@RequestBody ConsultTypeInput input) {
        return ApiResponse.ok("Consultation type added.", fees.addConsultType(input));
    }

    @PatchMapping("/consult-types/{id}")
    public ApiResponse<ConsultTypeView> updateConsultType(@PathVariable String id,
            @RequestBody ConsultTypeInput input) {
        return ApiResponse.ok("Consultation type saved.", fees.updateConsultType(id, input));
    }

    @PutMapping("/consult-types/{id}/archived")
    public ApiResponse<ConsultTypeView> archiveConsultType(@PathVariable String id, @RequestBody ArchivedInput input) {
        return ApiResponse.ok(fees.archiveConsultType(id, input));
    }

    @GetMapping("/lab-tests")
    public ApiResponse<PageResponse<LabTestView>> labTests(@RequestParam(required = false) String q,
            @RequestParam(defaultValue = "false") boolean archived, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(fees.labTests(q, archived, page, size));
    }

    @PostMapping("/lab-tests")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<LabTestView> addLabTest(@RequestBody LabTestInput input) {
        return ApiResponse.ok("Lab test added.", fees.addLabTest(input));
    }

    @PatchMapping("/lab-tests/{id}")
    public ApiResponse<LabTestView> updateLabTest(@PathVariable String id, @RequestBody LabTestInput input) {
        return ApiResponse.ok("Lab test saved.", fees.updateLabTest(id, input));
    }

    @PutMapping("/lab-tests/{id}/archived")
    public ApiResponse<LabTestView> archiveLabTest(@PathVariable String id, @RequestBody ArchivedInput input) {
        return ApiResponse.ok(fees.archiveLabTest(id, input));
    }
}
