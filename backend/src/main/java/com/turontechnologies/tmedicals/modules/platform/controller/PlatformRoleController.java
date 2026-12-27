package com.turontechnologies.tmedicals.modules.platform.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformRoleInput;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformRoleView;
import com.turontechnologies.tmedicals.modules.platform.service.PlatformRoleService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Contract §16.8. */
@Tag(name = "Platform roles")
@RestController
@RequestMapping("${app.api.base-path}/platform/roles")
@RequiredArgsConstructor
public class PlatformRoleController {

    private final PlatformRoleService roles;

    @GetMapping
    public ApiResponse<List<PlatformRoleView>> list() {
        return ApiResponse.ok(roles.list());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PlatformRoleView> create(@RequestBody PlatformRoleInput input) {
        return ApiResponse.ok(roles.create(input));
    }

    @PutMapping("/{id}")
    public ApiResponse<PlatformRoleView> update(@PathVariable String id, @RequestBody PlatformRoleInput input) {
        return ApiResponse.ok(roles.update(id, input));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String id) {
        roles.delete(id);
        return ApiResponse.ok("Role deleted.", null);
    }
}
