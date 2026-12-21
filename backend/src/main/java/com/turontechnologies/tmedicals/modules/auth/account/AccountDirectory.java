package com.turontechnologies.tmedicals.modules.auth.account;

import com.turontechnologies.tmedicals.security.UserKind;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Finds accounts across both kinds of user. */
@Component
@RequiredArgsConstructor
public class AccountDirectory {

    private final List<AccountProvider> providers;

    public AccountProvider of(UserKind kind) {
        return providers.stream().filter(p -> p.kind() == kind).findFirst().orElseThrow();
    }

    /** @param email lower case */
    public Optional<Account> findByEmail(String email) {
        return providers.stream().flatMap(p -> p.findByEmail(email).stream()).findFirst();
    }

    public boolean emailInUse(String email) {
        return findByEmail(email).isPresent();
    }
}
