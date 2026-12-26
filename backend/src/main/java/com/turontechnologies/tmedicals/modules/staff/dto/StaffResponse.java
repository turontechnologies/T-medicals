package com.turontechnologies.tmedicals.modules.staff.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.turontechnologies.tmedicals.modules.auth.account.AccountStatus;
import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.modules.staff.entity.Staff;
import com.turontechnologies.tmedicals.modules.staff.entity.StaffNok;
import com.turontechnologies.tmedicals.modules.staff.entity.StaffStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * {@code Staff} (contract §11). List rows leave out {@code nok}, {@code dob} and {@code address}.
 * {@code account.status} is Disabled while the person is suspended.
 */
public record StaffResponse(
        String id, String hospitalId, String name, String title, String roleId, RoleRef role,
        List<Department> departments, String sex, String licence, String email, String phone, LocalDate employedAt,
        StaffStatus status, Account account, LocalDate dob, String address, StaffNok nok, String photo, Can can) {

    public record RoleRef(String id, String name) {}

    public record Account(AccountStatus status, @JsonInclude(JsonInclude.Include.ALWAYS) Instant lastSignIn) {}

    public record Can(boolean edit, boolean suspend) {}

    public static StaffResponse of(Staff s, Can can, boolean full) {
        return new StaffResponse(s.getId(), s.getHospitalId(), s.getName(), s.getTitle(), s.getRole().getId(),
                new RoleRef(s.getRole().getId(), s.getRole().getName()),
                s.getDepartments().stream().sorted().toList(), s.getSex(), s.getLicence(), s.getEmail(), s.getPhone(),
                s.getEmployedAt(), s.getStatus(), new Account(s.shownAccountStatus(), s.getLastSignIn()),
                full ? s.getDob() : null, full ? s.getAddress() : null, full ? s.getNok() : null, s.getPhoto(), can);
    }
}
