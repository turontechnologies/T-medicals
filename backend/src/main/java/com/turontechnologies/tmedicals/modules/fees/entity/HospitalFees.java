package com.turontechnologies.tmedicals.modules.fees.entity;

import com.turontechnologies.tmedicals.common.entity.StringIdEntity;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A hospital's price list. Its id is the hospital id. */
@Entity
@Table(name = "hospital_fees")
@AttributeOverride(name = "id", column = @Column(name = "hospital_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class HospitalFees extends StringIdEntity {

    @Column(nullable = false, precision = 18, scale = 0)
    private BigDecimal registration;

    @ElementCollection
    @CollectionTable(name = "consult_type", joinColumns = @JoinColumn(name = "hospital_id"))
    @OrderColumn(name = "position")
    private List<ConsultType> consultTypes = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "lab_test_def", joinColumns = @JoinColumn(name = "hospital_id"))
    @OrderColumn(name = "position")
    private List<LabTestDef> labTests = new ArrayList<>();

    public HospitalFees(
            String hospitalId, BigDecimal registration, List<ConsultType> consultTypes, List<LabTestDef> labTests) {
        setId(hospitalId);
        this.registration = registration;
        this.consultTypes.addAll(consultTypes);
        this.labTests.addAll(labTests);
    }

    public void setRegistration(BigDecimal registration) {
        this.registration = registration;
    }
}
