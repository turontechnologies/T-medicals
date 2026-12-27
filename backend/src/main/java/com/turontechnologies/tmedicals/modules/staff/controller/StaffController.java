package com.turontechnologies.tmedicals.modules.staff.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.modules.audit.dto.AuditEntryResponse;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffInput;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffPatch;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffResponse;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffStatusInput;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffWork;
import com.turontechnologies.tmedicals.modules.staff.service.StaffService;
import com.turontechnologies.tmedicals.modules.staff.service.StaffService.EmailAvailable;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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

/** Contract §11.1–11.6 and 11.8. Shifts (§11.7) are served by the roster. */
@Tag(name = "Staff")
@RestController
@RequestMapping("${app.api.base-path}/staff")
@RequiredArgsConstructor
public class StaffController {

    private final StaffService staff;

    @GetMapping
    public ApiResponse<PageResponse<StaffResponse>> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String roleId,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(staff.list(q, roleId, department, status, page, size));
    }

    @GetMapping("/email-available")
    public ApiResponse<EmailAvailable> emailAvailable(@RequestParam(required = false) String email) {
        return ApiResponse.ok(staff.emailAvailable(email));
    }

    @GetMapping("/{id}")
    public ApiResponse<StaffResponse> get(@PathVariable String id) {
        return ApiResponse.ok(staff.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<StaffResponse> create(@Valid @RequestBody StaffInput input) {
        var created = staff.create(input);
        return ApiResponse.ok(created.message(), created.staff());
    }

    @PatchMapping("/{id}")
    public ApiResponse<StaffResponse> update(@PathVariable String id, @Valid @RequestBody StaffPatch input) {
        return ApiResponse.ok("Staff details saved.", staff.update(id, input));
    }

    @PutMapping("/{id}/status")
    public ApiResponse<StaffResponse> setStatus(@PathVariable String id, @RequestBody StaffStatusInput input) {
        return ApiResponse.ok(staff.setStatus(id, input));
    }

    @GetMapping("/{id}/work")
    public ApiResponse<StaffWork> work(@PathVariable String id, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(staff.work(id, page, size));
    }

    @GetMapping("/{id}/activity")
    public ApiResponse<PageResponse<AuditEntryResponse>> activity(@PathVariable String id,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(staff.activity(id, page, size));
    }
}
