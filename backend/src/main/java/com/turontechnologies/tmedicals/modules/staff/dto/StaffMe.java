package com.turontechnologies.tmedicals.modules.staff.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.turontechnologies.tmedicals.modules.auth.account.AccountStatus;
import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.modules.staff.entity.Staff;
import com.turontechnologies.tmedicals.modules.staff.entity.StaffStatus;
import com.turontechnologies.tmedicals.security.Module;
import com.turontechnologies.tmedicals.security.UserKind;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** {@code Me} for hospital staff (frontend: types/domain.ts), plus the role's permissions and hospital. */
public record StaffMe(
        UserKind kind,
        String id,
        String hospitalId,
        String name,
        String title,
        String roleId,
        String role,
        Map<Module, Integer> perms,
        List<Department> departments,
        String sex,
        String licence,
        String email,
        String phone,
        LocalDate employedAt,
        StaffStatus status,
        AccountInfo account,
        LocalDate dob,
        String address,
        String photo,
        HospitalRef hospital) {

    public record AccountInfo(
            AccountStatus status, @JsonInclude(JsonInclude.Include.ALWAYS) Instant lastSignIn) {}

    public record HospitalRef(String name, String code, String logo) {}

    public static StaffMe from(Staff s, HospitalRef hospital) {
        return new StaffMe(
                UserKind.STAFF, s.getId(), s.getHospitalId(), s.getName(), s.getTitle(), s.getRole().getId(),
                s.getRole().getName(), Map.copyOf(s.getRole().getPerms()),
                s.getDepartments().stream().sorted().toList(), s.getSex(), s.getLicence(), s.getEmail(), s.getPhone(),
                s.getEmployedAt(), s.getStatus(), new AccountInfo(s.getAccountStatus(), s.getLastSignIn()), s.getDob(),
                s.getAddress(), s.getPhoto(), hospital);
    }
}
