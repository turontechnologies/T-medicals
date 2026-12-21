package com.turontechnologies.tmedicals.modules.staff.service;

import com.turontechnologies.tmedicals.common.id.IdGenerator;
import com.turontechnologies.tmedicals.config.AppProperties;
import com.turontechnologies.tmedicals.modules.auth.account.AccountStatus;
import com.turontechnologies.tmedicals.modules.auth.service.AccountEmailService;
import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.modules.staff.entity.Role;
import com.turontechnologies.tmedicals.modules.staff.entity.Staff;
import com.turontechnologies.tmedicals.modules.staff.entity.StaffStatus;
import com.turontechnologies.tmedicals.modules.staff.repository.RoleRepository;
import com.turontechnologies.tmedicals.modules.staff.repository.StaffRepository;
import com.turontechnologies.tmedicals.security.UserKind;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Sets up a newly activated hospital's roles and its first admins. */
@Service
@RequiredArgsConstructor
@Transactional
public class StaffProvisioningService {

    private final RoleRepository roles;
    private final StaffRepository staff;
    private final IdGenerator ids;
    private final AccountEmailService accountEmails;
    private final AppProperties props;
    private final Clock clock;

    public record NewHospital(String id, String code, String name) {}

    public record NewAdmin(String name, String email, String phone, String title) {}

    /** Creates the default roles, then one invited Global Admin per contact. */
    public void provision(NewHospital hospital, List<NewAdmin> admins) {
        roles.saveAll(DefaultRoles.forHospital(hospital.id()));
        Role globalAdmin = roles.findById(DefaultRoles.adminRoleId(hospital.id())).orElseThrow();
        LocalDate today = LocalDate.now(clock.withZone(props.timezone()));
        for (NewAdmin a : admins) {
            Staff s = staff.save(new Staff(
                    ids.nextStaffId(hospital.id(), hospital.code()), hospital.id(), a.name(), a.title(), globalAdmin,
                    Set.of(Department.ADMINISTRATION), a.email(), a.phone(), today));
            accountEmails.sendInvite(
                    UserKind.STAFF, s.getId(), s.getName(), s.getEmail(),
                    "Your T-Medical admin account for " + hospital.name());
        }
    }

    @Transactional(readOnly = true)
    public Map<String, Long> countByHospital(Collection<String> hospitalIds) {
        if (hospitalIds.isEmpty()) return Map.of();
        return staff.countByHospital(hospitalIds, StaffStatus.ACTIVE).stream()
                .collect(Collectors.toMap(
                        StaffRepository.HospitalCount::getHospitalId, StaffRepository.HospitalCount::getTotal));
    }

    /** Account status by email, for the hospital's admin contacts. Missing = no account yet. */
    @Transactional(readOnly = true)
    public Map<String, AccountStatus> accountStatuses(String hospitalId, Collection<String> emails) {
        if (emails.isEmpty()) return Map.of();
        return staff.findByHospitalIdAndEmailIn(hospitalId, emails).stream()
                .collect(Collectors.toMap(Staff::getEmail, s -> s.getStatus() == StaffStatus.SUSPENDED
                        ? AccountStatus.DISABLED
                        : s.getAccountStatus()));
    }
}
