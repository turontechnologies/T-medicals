package com.turontechnologies.tmedicals.modules.hospital.entity;

import com.turontechnologies.tmedicals.common.entity.StringIdEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.Length;
import org.hibernate.annotations.BatchSize;

/** A tenant. Everything a hospital owns carries its id. */
@Entity
@Table(name = "hospital")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Hospital extends StringIdEntity {

    /** Part of every patient and staff id, so it can never change. */
    @Setter(AccessLevel.NONE)
    @Column(nullable = false, updatable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String reg;

    @Column(nullable = false)
    private String type;

    @Column(nullable = false)
    private String address;

    @Column(nullable = false)
    private String city;

    @Column(nullable = false)
    private String state;

    @Column(nullable = false)
    private String phone;

    @Column(nullable = false)
    private String email;

    @Column(nullable = false)
    private String website;

    @Column(nullable = false)
    private int beds;

    /** An https URL or an inline data:image URI. */
    @Column(length = Length.LONG32)
    private String logo;

    @Column(nullable = false)
    private String currency;

    @Setter(AccessLevel.NONE)
    @Column(nullable = false)
    private HospitalStatus status;

    @Setter(AccessLevel.NONE)
    @Column(name = "activated_at")
    private Instant activatedAt;

    @Setter(AccessLevel.NONE)
    @ElementCollection
    @CollectionTable(name = "hospital_admin_contact", joinColumns = @JoinColumn(name = "hospital_id"))
    @OrderColumn(name = "position")
    @BatchSize(size = 100)
    private List<AdminContact> admins = new ArrayList<>();

    public Hospital(String id, String code, List<AdminContact> admins) {
        setId(id);
        this.code = code;
        this.admins.addAll(admins);
        this.status = HospitalStatus.PENDING;
    }

    public void changeStatus(HospitalStatus to, Instant at) {
        this.status = to;
        if (to == HospitalStatus.ACTIVE && activatedAt == null) this.activatedAt = at;
    }
}
