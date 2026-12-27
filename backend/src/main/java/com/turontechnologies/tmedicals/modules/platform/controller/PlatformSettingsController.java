package com.turontechnologies.tmedicals.modules.platform.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.modules.platform.dto.CommissionInput;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformSettingsPatch;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformSettingsResponse;
import com.turontechnologies.tmedicals.modules.platform.service.PlatformSettingsService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Contract §16.6. */
@Tag(name = "Platform settings")
@RestController
@RequestMapping("${app.api.base-path}/platform/settings")
@RequiredArgsConstructor
public class PlatformSettingsController {

    private final PlatformSettingsService settings;

    @GetMapping
    public ApiResponse<PlatformSettingsResponse> get() {
        return ApiResponse.ok(settings.get());
    }

    @PatchMapping
    public ApiResponse<PlatformSettingsResponse> update(@Valid @RequestBody PlatformSettingsPatch input) {
        return ApiResponse.ok(settings.update(input));
    }

    @PutMapping("/commission")
    public ApiResponse<PlatformSettingsResponse> commission(@Valid @RequestBody CommissionInput input) {
        return ApiResponse.ok(settings.commission(input));
    }
}
