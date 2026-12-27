package com.turontechnologies.tmedicals.modules.staff.entity;

import com.turontechnologies.tmedicals.common.entity.StringIdEntity;
import com.turontechnologies.tmedicals.modules.auth.account.AccountStatus;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.Length;

/** Someone who works at one hospital, together with their sign-in account. */
@Entity
@Table(name = "staff")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Staff extends StringIdEntity {

    @Column(name = "hospital_id", nullable = false, updatable = false)
    private String hospitalId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String title;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "role_id")
    private Role role;

    @ElementCollection
    @CollectionTable(name = "staff_department", joinColumns = @JoinColumn(name = "staff_id"))
    @Column(name = "department", nullable = false)
    private Set<Department> departments = EnumSet.noneOf(Department.class);

    @Column(nullable = false)
    private String sex = "";

    @Column(nullable = false)
    private String licence = "";

    /** Always lower case. */
    @Column(nullable = false)
    private String email;

    @Column(nullable = false)
    private String phone;

    @Column(name = "employed_at", nullable = false)
    private LocalDate employedAt;

    @Column(nullable = false)
    private StaffStatus status;

    @Column(name = "account_status", nullable = false)
    private AccountStatus accountStatus;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "last_sign_in")
    private Instant lastSignIn;

    private LocalDate dob;

    private String address;

    @Column(length = Length.LONG32)
    private String photo;

    @Convert(converter = StaffNok.Json.class)
    @Column(name = "nok_json", length = Length.LONG32)
    private StaffNok nok;

    /** New staff are Invited and set their own password from the emailed link. */
    public Staff(
            String id, String hospitalId, String name, String title, Role role, Set<Department> departments,
            String email, String phone, LocalDate employedAt) {
        setId(id);
        this.hospitalId = hospitalId;
        this.name = name;
        this.title = title;
        this.role = role;
        this.departments.addAll(departments);
        this.email = email;
        this.phone = phone;
        this.employedAt = employedAt;
        this.status = StaffStatus.ACTIVE;
        this.accountStatus = AccountStatus.INVITED;
    }

    public void setName(String name) { this.name = name; }

    public void setTitle(String title) { this.title = title; }

    /** Lower case: the email is the sign-in. */
    public void setEmail(String email) { this.email = email; }

    public void setPhone(String phone) { this.phone = phone; }

    public void setSex(String sex) { this.sex = sex; }

    public void setLicence(String licence) { this.licence = licence == null ? "" : licence; }

    public void setEmployedAt(LocalDate employedAt) { this.employedAt = employedAt; }

    public void setDob(LocalDate dob) { this.dob = dob; }

    public void setAddress(String address) { this.address = address; }

    public void setPhoto(String photo) { this.photo = photo; }

    public void setNok(StaffNok nok) { this.nok = nok; }

    /** A new role brings its department with it ({@code deptForRole} in core.ts). */
    public void assignRole(Role role, Set<Department> departments) {
        this.role = role;
        this.departments.clear();
        this.departments.addAll(departments);
    }

    public void suspend() { this.status = StaffStatus.SUSPENDED; }

    /** Blocks sign-in without suspending, so the person stays on the roster (contract §13.5). */
    public void disableAccount() { this.accountStatus = AccountStatus.DISABLED; }

    /** Back to Active, or Invited if they never set a password. */
    public void enableAccount() {
        this.accountStatus = passwordHash == null ? AccountStatus.INVITED : AccountStatus.ACTIVE;
    }

    public boolean hasPassword() { return passwordHash != null; }

    public void reactivate() { this.status = StaffStatus.ACTIVE; }

    /** What the account shows: Disabled while suspended. */
    public AccountStatus shownAccountStatus() {
        return status == StaffStatus.SUSPENDED ? AccountStatus.DISABLED : accountStatus;
    }

    public void signedIn(Instant at) {
        this.lastSignIn = at;
    }

    public void setPassword(String hash) {
        this.passwordHash = hash;
        if (accountStatus == AccountStatus.INVITED) this.accountStatus = AccountStatus.ACTIVE;
    }
}
