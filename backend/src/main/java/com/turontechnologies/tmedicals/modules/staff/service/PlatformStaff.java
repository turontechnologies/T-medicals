package com.turontechnologies.tmedicals.modules.staff.service;

import com.turontechnologies.tmedicals.common.persistence.Specs;
import com.turontechnologies.tmedicals.modules.auth.account.AccountStatus;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffResponse.Account;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffResponse.RoleRef;
import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.modules.staff.entity.Staff;
import com.turontechnologies.tmedicals.modules.staff.entity.StaffStatus;
import com.turontechnologies.tmedicals.modules.staff.repository.StaffRepository;
import com.turontechnologies.tmedicals.security.Module;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A hospital's staff as Super Admins see them (contract §16.3). The caller checks access. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PlatformStaff {

    private final StaffRepository staff;

    public record Row(String id, String name, String email, String photo, String title, RoleRef role,
            List<Department> departments, Account account) {}

    /** {@code doctors} follows who can be booked as a doctor: in Consultation, with consultation access 3. */
    public record Summary(long total, long active, long activeAccounts, long doctors, long invitedOrDisabled) {}

    public Page<Row> list(String hospitalId, String q, Pageable pageable) {
        Specification<Staff> matching = q == null || q.isBlank() ? null : (root, query, cb) -> {
            String like = Specs.like(q.trim().toLowerCase(Locale.ROOT));
            return cb.or(cb.like(cb.lower(root.get("name")), like, '!'), cb.like(cb.lower(root.get("id")), like, '!'),
                    cb.like(cb.lower(root.get("email")), like, '!'));
        };
        return staff.findAll(Specs.all(inHospital(hospitalId), matching), pageable)
                .map(s -> new Row(s.getId(), s.getName(), s.getEmail(), s.getPhoto(), s.getTitle(),
                        new RoleRef(s.getRole().getId(), s.getRole().getName()),
                        s.getDepartments().stream().sorted().toList(),
                        new Account(s.shownAccountStatus(), s.getLastSignIn())));
    }

    public Summary summary(String hospitalId) {
        List<Staff> all = staff.findAll(inHospital(hospitalId));
        long active = all.stream().filter(s -> s.getStatus() == StaffStatus.ACTIVE).count();
        long activeAccounts = all.stream().filter(s -> s.shownAccountStatus() == AccountStatus.ACTIVE).count();
        long doctors = all.stream()
                .filter(s -> s.getDepartments().contains(Department.CONSULTATION)
                        && s.getRole().getPerms().getOrDefault(Module.CONSULTATION, 0) >= 3)
                .count();
        return new Summary(all.size(), active, activeAccounts, doctors, all.size() - activeAccounts);
    }

    private static Specification<Staff> inHospital(String hospitalId) {
        return (root, query, cb) -> cb.equal(root.get("hospitalId"), hospitalId);
    }
}
