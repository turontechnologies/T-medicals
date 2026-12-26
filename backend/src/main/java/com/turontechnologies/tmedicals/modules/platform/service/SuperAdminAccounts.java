package com.turontechnologies.tmedicals.modules.platform.service;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.modules.auth.account.Account;
import com.turontechnologies.tmedicals.modules.auth.account.AccountProvider;
import com.turontechnologies.tmedicals.modules.platform.dto.SuperAdminMe;
import com.turontechnologies.tmedicals.modules.platform.entity.SuperAdmin;
import com.turontechnologies.tmedicals.modules.platform.repository.SuperAdminRepository;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.UserKind;
import java.time.Instant;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lets platform admins sign in. */
@Service
@RequiredArgsConstructor
@Transactional
public class SuperAdminAccounts implements AccountProvider {

    private final SuperAdminRepository admins;

    @Override
    public UserKind kind() {
        return UserKind.SUPER;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Account> findByEmail(String email) {
        return admins.findByEmail(email).map(SuperAdminAccounts::toAccount);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Account> findById(String id) {
        return admins.findById(id).map(SuperAdminAccounts::toAccount);
    }

    @Override
    @Transactional(readOnly = true)
    public Object describe(String id) {
        return SuperAdminMe.from(admins.findById(id).orElseThrow());
    }

    @Override
    @Transactional(readOnly = true)
    public AuthenticatedUser principal(String id, String sessionId) {
        SuperAdmin a = admins.findById(id).orElseThrow();
        var perms = a.getRole().getPerms().entrySet().stream()
                .collect(Collectors.toUnmodifiableMap(e -> e.getKey().label(), java.util.Map.Entry::getValue));
        return new AuthenticatedUser(id, UserKind.SUPER, null, a.getName(), a.getRole().getName(), perms, sessionId, false);
    }

    @Override
    public void signedIn(String id, Instant at) {
        admins.findById(id).orElseThrow().signedIn(at);
    }

    @Override
    public void setPassword(String id, String hash) {
        admins.findById(id).orElseThrow().setPassword(hash);
    }

    private static Account toAccount(SuperAdmin a) {
        return new Account(
                UserKind.SUPER, a.getId(), a.getEmail(), null, a.getStatus(), a.getPasswordHash(), true,
                new ActorRef(a.getId(), a.getName(), a.getRole().getName()));
    }

    /** Every Super Admin's ID, for the platform audit log's "By T-Medical staff" filter. */
    @Transactional(readOnly = true)
    public java.util.List<String> allIds() {
        return admins.allIds();
    }
}
