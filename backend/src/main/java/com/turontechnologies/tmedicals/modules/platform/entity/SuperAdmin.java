package com.turontechnologies.tmedicals.modules.platform.entity;

import com.turontechnologies.tmedicals.common.entity.StringIdEntity;
import com.turontechnologies.tmedicals.modules.auth.account.AccountStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.Length;

/** A T-Medical (platform) admin. What they may do comes from their role. */
@Entity
@Table(name = "super_admin")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SuperAdmin extends StringIdEntity {

    @Column(nullable = false)
    private String name;

    /** Always lower case. */
    @Column(nullable = false)
    private String email;

    @Column(nullable = false)
    private String phone;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "role_id")
    private PlatformRole role;

    @Column(nullable = false)
    private AccountStatus status;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "last_sign_in")
    private Instant lastSignIn;

    @Column(length = Length.LONG32)
    private String photo;

    /** New admins are Invited and set their own password from the emailed link. */
    public SuperAdmin(String id, String name, String email, String phone, PlatformRole role) {
        setId(id);
        this.name = name;
        this.email = email;
        this.phone = phone;
        this.role = role;
        this.status = AccountStatus.INVITED;
    }

    public void signedIn(Instant at) {
        this.lastSignIn = at;
    }

    public void setPassword(String hash) {
        this.passwordHash = hash;
        if (status == AccountStatus.INVITED) this.status = AccountStatus.ACTIVE;
    }

    public void update(String name, String phone) {
        this.name = name;
        this.phone = phone;
    }

    public void setRole(PlatformRole role) {
        this.role = role;
    }

    public void disable() {
        this.status = AccountStatus.DISABLED;
    }

    /** Back to Active, or Invited if they never set a password. */
    public void enable() {
        this.status = passwordHash == null ? AccountStatus.INVITED : AccountStatus.ACTIVE;
    }

    public boolean hasPassword() {
        return passwordHash != null;
    }
}
