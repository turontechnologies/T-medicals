package com.turontechnologies.tmedicals.modules.patients.entity;

import com.turontechnologies.tmedicals.common.entity.Actor;
import com.turontechnologies.tmedicals.common.entity.StringIdEntity;
import com.turontechnologies.tmedicals.common.persistence.StringListJsonConverter;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.Length;

/** A person registered at one hospital. Their id carries the hospital code, e.g. {@code HSH-000042}. */
@Entity
@Table(name = "patient")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Patient extends StringIdEntity {

    @Setter(AccessLevel.NONE)
    @Column(name = "hospital_id", nullable = false, updatable = false)
    private String hospitalId;

    @Setter(AccessLevel.NONE)
    @Column(nullable = false)
    private PatientStatus status;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String sex;

    @Column(nullable = false)
    private LocalDate dob;

    @Setter(AccessLevel.NONE)
    @Column(nullable = false)
    private String phone;

    /** The phone number without spaces or punctuation, for search and duplicate checks. */
    @Setter(AccessLevel.NONE)
    @Column(name = "phone_digits", nullable = false)
    private String phoneDigits;

    @Column(nullable = false)
    private String email = "";

    @Column(nullable = false)
    private String address = "";

    @Convert(converter = NextOfKin.Json.class)
    @Column(name = "nok_json", length = Length.LONG32)
    private NextOfKin nok;

    private String blood;

    private String genotype;

    @Convert(converter = StringListJsonConverter.class)
    @Column(name = "allergies_json", nullable = false, length = Length.LONG32)
    private List<String> allergies = List.of();

    @Convert(converter = StringListJsonConverter.class)
    @Column(name = "conditions_json", nullable = false, length = Length.LONG32)
    private List<String> conditions = List.of();

    @Convert(converter = StringListJsonConverter.class)
    @Column(name = "medications_json", nullable = false, length = Length.LONG32)
    private List<String> medications = List.of();

    @Embedded
    private Hmo hmo;

    @Column(length = Length.LONG32)
    private String photo;

    /** Money held for the patient, e.g. after a lab test that couldn't be done. */
    @Setter(AccessLevel.NONE)
    @Column(nullable = false)
    private long credit;

    @Setter(AccessLevel.NONE)
    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "id", column = @Column(name = "created_by_id", nullable = false, updatable = false)),
        @AttributeOverride(name = "name", column = @Column(name = "created_by_name", nullable = false, updatable = false)),
        @AttributeOverride(name = "role", column = @Column(name = "created_by_role", nullable = false, updatable = false))
    })
    private Actor createdBy;

    @Setter(AccessLevel.NONE)
    @Column(name = "registered_at")
    private Instant registeredAt;

    @Column(name = "registration_bill_id")
    private String registrationBillId;

    @Setter(AccessLevel.NONE)
    @Column(name = "suspended_reason")
    private String suspendedReason;

    /** Set by the consultation module when a consultation is completed. */
    @Column(name = "last_visit_at")
    private Instant lastVisitAt;

    public Patient(String id, String hospitalId, Actor createdBy) {
        setId(id);
        this.hospitalId = hospitalId;
        this.createdBy = createdBy;
        this.status = PatientStatus.PENDING_PAYMENT;
    }

    public void setPhone(String phone) {
        this.phone = phone;
        this.phoneDigits = digits(phone);
    }

    public static String digits(String phone) {
        return phone == null ? "" : phone.replaceAll("\\D", "");
    }

    /** The registration fee is fully paid. Does nothing if the patient is already past that. */
    public boolean completeRegistration(Instant at) {
        if (status != PatientStatus.PENDING_PAYMENT) return false;
        status = PatientStatus.ACTIVE;
        registeredAt = at;
        return true;
    }

    public void suspend(String reason) {
        status = PatientStatus.SUSPENDED;
        suspendedReason = reason;
    }

    /** Back to Active, or to Pending payment if the registration fee was never paid. */
    public void reactivate() {
        status = registeredAt == null ? PatientStatus.PENDING_PAYMENT : PatientStatus.ACTIVE;
        suspendedReason = null;
    }

    public void addCredit(long amount) {
        credit += amount;
    }
}
