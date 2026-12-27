package com.turontechnologies.tmedicals.modules.platform.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.modules.auth.account.AccountStatus;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformUserInput;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformUserPatch;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformUserResponse;
import com.turontechnologies.tmedicals.modules.platform.service.PlatformUserService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Map;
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

/** Contract §16.7. */
@Tag(name = "Platform users")
@RestController
@RequestMapping("${app.api.base-path}/platform/users")
@RequiredArgsConstructor
public class PlatformUserController {

    private final PlatformUserService users;

    @GetMapping
    public ApiResponse<PageResponse<PlatformUserResponse>> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) AccountStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(users.list(q, status, page, size));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PlatformUserResponse> create(@Valid @RequestBody PlatformUserInput input) {
        return ApiResponse.ok(users.create(input));
    }

    @PatchMapping("/{id}")
    public ApiResponse<PlatformUserResponse> update(@PathVariable String id, @Valid @RequestBody PlatformUserPatch input) {
        return ApiResponse.ok(users.update(id, input));
    }

    @PutMapping("/{id}/status")
    public ApiResponse<PlatformUserResponse> status(@PathVariable String id, @RequestBody Map<String, String> body) {
        return ApiResponse.ok(users.setStatus(id, body == null ? null : body.get("status")));
    }

    @PostMapping("/{id}/invite")
    public ApiResponse<Void> invite(@PathVariable String id) {
        return ApiResponse.ok(users.resendInvite(id), null);
    }

    @PostMapping("/{id}/password-reset")
    public ApiResponse<Void> passwordReset(@PathVariable String id) {
        return ApiResponse.ok(users.sendPasswordReset(id), null);
    }
}
