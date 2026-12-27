package com.turontechnologies.tmedicals.modules.staff.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.modules.staff.dto.RoleDtos.AccountInput;
import com.turontechnologies.tmedicals.modules.staff.dto.RoleDtos.ModuleDef;
import com.turontechnologies.tmedicals.modules.staff.dto.RoleDtos.RoleIdInput;
import com.turontechnologies.tmedicals.modules.staff.dto.RoleDtos.RoleInput;
import com.turontechnologies.tmedicals.modules.staff.dto.RoleDtos.RoleView;
import com.turontechnologies.tmedicals.modules.staff.dto.RoleDtos.UserRow;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffResponse;
import com.turontechnologies.tmedicals.modules.staff.service.RoleService;
import com.turontechnologies.tmedicals.modules.staff.service.UserAccountService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Contract §13.4 (roles) and §13.5 (users and accounts). */
@Tag(name = "Settings")
@RestController
@RequestMapping("${app.api.base-path}/settings")
@RequiredArgsConstructor
public class SettingsAccessController {

    private final RoleService roles;
    private final UserAccountService users;

    @GetMapping("/roles")
    public ApiResponse<List<RoleView>> roles() {
        return ApiResponse.ok(roles.list());
    }

    @PostMapping("/roles")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<RoleView> createRole(@RequestBody RoleInput input) {
        return ApiResponse.ok("Role created.", roles.create(input));
    }

    @PutMapping("/roles/{id}")
    public ApiResponse<RoleView> updateRole(@PathVariable String id, @RequestBody RoleInput input) {
        return ApiResponse.ok("Role saved.", roles.update(id, input));
    }

    @DeleteMapping("/roles/{id}")
    public ApiResponse<Void> deleteRole(@PathVariable String id) {
        roles.delete(id);
        return ApiResponse.ok("Role deleted.", null);
    }

    @GetMapping("/modules")
    public ApiResponse<List<ModuleDef>> modules() {
        return ApiResponse.ok(roles.modules());
    }

    @GetMapping("/users")
    public ApiResponse<PageResponse<UserRow>> users(@RequestParam(required = false) String q,
            @RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(users.list(q, status, page, size));
    }

    @PutMapping("/users/{id}/role")
    public ApiResponse<StaffResponse> setRole(@PathVariable String id, @RequestBody RoleIdInput input) {
        return ApiResponse.ok("Role changed.", users.setRole(id, input == null ? null : input.roleId()));
    }

    @PutMapping("/users/{id}/account")
    public ApiResponse<StaffResponse> setAccount(@PathVariable String id, @RequestBody AccountInput input) {
        return ApiResponse.ok(users.setAccount(id, input == null ? null : input.status()));
    }

    @PostMapping("/users/{id}/invite")
    public ApiResponse<Void> resendInvite(@PathVariable String id) {
        return ApiResponse.ok(users.resendInvite(id), null);
    }

    @PostMapping("/users/{id}/password-reset")
    public ApiResponse<Void> passwordReset(@PathVariable String id) {
        return ApiResponse.ok(users.sendPasswordReset(id), null);
    }
}
