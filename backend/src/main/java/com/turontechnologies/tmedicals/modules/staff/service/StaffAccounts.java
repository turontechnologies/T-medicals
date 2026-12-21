package com.turontechnologies.tmedicals.modules.staff.service;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.modules.auth.account.Account;
import com.turontechnologies.tmedicals.modules.auth.account.AccountProvider;
import com.turontechnologies.tmedicals.modules.auth.account.AccountStatus;
import com.turontechnologies.tmedicals.modules.hospital.service.HospitalLookup;
import com.turontechnologies.tmedicals.modules.staff.dto.StaffMe;
import com.turontechnologies.tmedicals.modules.staff.entity.Staff;
import com.turontechnologies.tmedicals.modules.staff.entity.StaffStatus;
import com.turontechnologies.tmedicals.modules.staff.repository.StaffRepository;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.UserKind;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lets hospital staff sign in, but only while their hospital is Active. */
@Service
@RequiredArgsConstructor
@Transactional
public class StaffAccounts implements AccountProvider {

    private final StaffRepository staff;
    private final HospitalLookup hospitals;

    @Override
    public UserKind kind() {
        return UserKind.STAFF;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Account> findByEmail(String email) {
        return staff.findByEmail(email).map(this::toAccount);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Account> findById(String id) {
        return staff.findById(id).map(this::toAccount);
    }

    @Override
    @Transactional(readOnly = true)
    public Object describe(String id) {
        Staff s = staff.findById(id).orElseThrow();
        var h = hospitals.summary(s.getHospitalId());
        return StaffMe.from(s, new StaffMe.HospitalRef(h.name(), h.code(), h.logo()));
    }

    @Override
    @Transactional(readOnly = true)
    public AuthenticatedUser principal(String id, String sessionId) {
        Staff s = staff.findById(id).orElseThrow();
        var perms = s.getRole().getPerms().entrySet().stream()
                .collect(Collectors.toUnmodifiableMap(e -> e.getKey().label(), Map.Entry::getValue));
        return new AuthenticatedUser(
                id, UserKind.STAFF, s.getHospitalId(), s.getName(), s.getRole().getName(), perms, sessionId,
                s.getRole().isLocked());
    }

    @Override
    public void signedIn(String id, Instant at) {
        staff.findById(id).orElseThrow().signedIn(at);
    }

    @Override
    public void setPassword(String id, String hash) {
        staff.findById(id).orElseThrow().setPassword(hash);
    }

    private Account toAccount(Staff s) {
        AccountStatus status = s.getStatus() == StaffStatus.SUSPENDED ? AccountStatus.DISABLED : s.getAccountStatus();
        return new Account(
                UserKind.STAFF, s.getId(), s.getEmail(), s.getHospitalId(), status, s.getPasswordHash(),
                hospitals.isActive(s.getHospitalId()),
                new ActorRef(s.getId(), s.getName(), s.getRole().getName()));
    }
}
