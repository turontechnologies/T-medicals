package com.turontechnologies.tmedicals.modules.platform.service;

import com.turontechnologies.tmedicals.common.id.IdGenerator;
import com.turontechnologies.tmedicals.common.id.IdSequence;
import com.turontechnologies.tmedicals.config.AppProperties;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.auth.service.AccountEmailService;
import com.turontechnologies.tmedicals.modules.platform.entity.SuperAdmin;
import com.turontechnologies.tmedicals.modules.platform.repository.PlatformRoleRepository;
import com.turontechnologies.tmedicals.modules.platform.repository.SuperAdminRepository;
import com.turontechnologies.tmedicals.security.UserKind;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Invites the first platform admin when there are none, since only an existing admin can add others.
 * They set their own password from the email, so no password is ever configured.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PlatformBootstrap implements ApplicationRunner {

    private static final String SUPER_ADMIN_ROLE = "PR-01";

    private final AppProperties props;
    private final SuperAdminRepository admins;
    private final PlatformRoleRepository roles;
    private final IdGenerator ids;
    private final AuditService audit;
    private final AccountEmailService accountEmails;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String email = props.bootstrap().adminEmail();
        if (!StringUtils.hasText(email) || admins.count() > 0) return;

        String name = StringUtils.hasText(props.bootstrap().adminName()) ? props.bootstrap().adminName() : "Super Admin";
        SuperAdmin admin = admins.save(new SuperAdmin(
                ids.next(IdSequence.SUPER_ADMIN), name.trim(), email.trim().toLowerCase(Locale.ROOT), "",
                roles.findById(SUPER_ADMIN_ROLE).orElseThrow()));
        accountEmails.sendInvite(
                UserKind.SUPER, admin.getId(), admin.getName(), admin.getEmail(), "You’ve been invited to T-Medical admin");
        audit.record(null, "Platform user invited", "Platform user", admin.getId(), List.of());
        log.info("No platform admins yet: invited the first one as {}", admin.getId());
    }
}
