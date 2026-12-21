package com.turontechnologies.tmedicals.modules.consultations.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.api.StaffRef;
import com.turontechnologies.tmedicals.modules.consultations.dto.BookInput;
import com.turontechnologies.tmedicals.modules.consultations.dto.Booked;
import com.turontechnologies.tmedicals.modules.consultations.dto.CompleteInput;
import com.turontechnologies.tmedicals.modules.consultations.dto.Completed;
import com.turontechnologies.tmedicals.modules.consultations.dto.ConsultationResponse;
import com.turontechnologies.tmedicals.modules.consultations.dto.ConsultationRow;
import com.turontechnologies.tmedicals.modules.consultations.dto.Counts;
import com.turontechnologies.tmedicals.modules.consultations.dto.SaveInput;
import com.turontechnologies.tmedicals.modules.consultations.service.ConsultationService;
import com.turontechnologies.tmedicals.modules.consultations.service.ConsultationService.View;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Contract §6, plus the profile's Visits table (§5.7). */
@Tag(name = "Consultations")
@RestController
@RequestMapping("${app.api.base-path}")
@RequiredArgsConstructor
public class ConsultationController {

    private final ConsultationService consultations;

    @GetMapping("/consultations")
    public ApiResponse<PageResponse<ConsultationRow>> list(
            @RequestParam(required = false) String view,
            @RequestParam(required = false) String doctorId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(consultations.list(View.parse(view), doctorId, q, from, to, page, size));
    }

    @GetMapping("/consultations/counts")
    public ApiResponse<Counts> counts(@RequestParam(required = false) String doctorId) {
        return ApiResponse.ok(consultations.counts(doctorId));
    }

    @GetMapping("/consultations/doctors")
    public ApiResponse<List<StaffRef>> doctors() {
        return ApiResponse.ok(consultations.doctors());
    }

    @PostMapping("/consultations")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<Booked> book(@Valid @RequestBody BookInput in) {
        return ApiResponse.ok("Consultation booked.", consultations.book(in));
    }

    @GetMapping("/consultations/{id}")
    public ApiResponse<ConsultationResponse> get(@PathVariable String id) {
        return ApiResponse.ok(consultations.get(id));
    }

    @PostMapping("/consultations/{id}/start")
    public ApiResponse<ConsultationResponse> start(@PathVariable String id) {
        return ApiResponse.ok("Consultation started.", consultations.start(id));
    }

    @PatchMapping("/consultations/{id}")
    public ApiResponse<ConsultationResponse> save(@PathVariable String id, @Valid @RequestBody SaveInput in) {
        return ApiResponse.ok("Saved.", consultations.save(id, in));
    }

    @PostMapping("/consultations/{id}/complete")
    public ApiResponse<Completed> complete(@PathVariable String id, @Valid @RequestBody CompleteInput in) {
        return ApiResponse.ok("Consultation completed.", consultations.complete(id, in));
    }

    @GetMapping("/patients/{id}/consultations")
    public ApiResponse<PageResponse<ConsultationRow>> forPatient(
            @PathVariable String id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(consultations.forPatient(id, page, size));
    }
}
