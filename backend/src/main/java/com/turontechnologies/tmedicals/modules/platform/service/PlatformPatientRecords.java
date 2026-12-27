package com.turontechnologies.tmedicals.modules.platform.service;

import com.turontechnologies.tmedicals.common.exception.ResourceNotFoundException;
import com.turontechnologies.tmedicals.modules.audit.service.AuditLogService;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.billing.dto.BillResponse;
import com.turontechnologies.tmedicals.modules.billing.service.BillingService;
import com.turontechnologies.tmedicals.modules.consultations.dto.ConsultationResponse;
import com.turontechnologies.tmedicals.modules.consultations.service.ConsultationService;
import com.turontechnologies.tmedicals.modules.hospital.service.HospitalLookup;
import com.turontechnologies.tmedicals.modules.laboratory.dto.LabTaskResponse;
import com.turontechnologies.tmedicals.modules.laboratory.service.LabTaskService;
import com.turontechnologies.tmedicals.modules.patients.service.PatientService;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.PharmacyTaskResponse;
import com.turontechnologies.tmedicals.modules.pharmacy.service.PharmacyTaskService;
import com.turontechnologies.tmedicals.modules.platform.dto.PlatformPatientRecord;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.PlatformArea;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The read-only patient record for Super Admins (contract §16.4, story SA-05). Nothing here changes the record, and
 * every opening is written to the hospital's audit log.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PlatformPatientRecords {

    static final String CONSULTATION_VIEW = "Viewed consultation (Super Admin)";
    static final String BILL_VIEW = "Viewed bill (Super Admin)";
    static final String PRESCRIPTION_VIEW = "Viewed prescription (Super Admin)";
    static final String LAB_VIEW = "Viewed lab request (Super Admin)";

    private final PatientService patients;
    private final ConsultationService consultations;
    private final BillingService billing;
    private final PharmacyTaskService prescriptions;
    private final LabTaskService lab;
    private final HospitalLookup hospitals;
    private final AuditService audit;
    private final CurrentUser currentUser;

    public PlatformPatientRecord get(String id) {
        currentUser.requirePlatform(PlatformArea.PATIENTS, 1, "view patient records");
        var record = patients.readOnly(id).orElseThrow(() -> new ResourceNotFoundException("Patient", id));
        String hospitalId = record.hospitalId();
        var h = hospitals.summary(hospitalId);
        audit.recordForPatient(hospitalId, id, AuditLogService.RECORD_VIEW, "Patient", id, List.of());
        return new PlatformPatientRecord(record.patient(), new PlatformPatientRecord.Hospital(hospitalId, h.name(), h.code()),
                record.history(), consultations.readOnlyRows(hospitalId, id), prescriptions.readOnlyRows(hospitalId, id),
                lab.readOnlyRows(hospitalId, id), billing.readOnlyRows(hospitalId, id));
    }

    public ConsultationResponse consultation(String patientId, String id) {
        currentUser.requirePlatform(PlatformArea.PATIENTS, 1, "view patient records");
        ConsultationResponse c = consultations.readOnly(patientId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Consultation", id));
        audit.recordForPatient(c.hospitalId(), patientId, CONSULTATION_VIEW, "Consultation", id, List.of());
        return c;
    }

    public BillResponse bill(String patientId, String id) {
        currentUser.requirePlatform(PlatformArea.PATIENTS, 1, "view patient records");
        BillResponse b = billing.readOnly(patientId, id).orElseThrow(() -> new ResourceNotFoundException("Bill", id));
        audit.recordForPatient(b.hospitalId(), patientId, BILL_VIEW, "Bill", id, List.of());
        return b;
    }

    public PharmacyTaskResponse prescription(String patientId, String id) {
        currentUser.requirePlatform(PlatformArea.PATIENTS, 1, "view patient records");
        PharmacyTaskResponse t = prescriptions.readOnly(patientId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Prescription", id));
        audit.recordForPatient(t.hospitalId(), patientId, PRESCRIPTION_VIEW, "Prescription", id, List.of());
        return t;
    }

    public LabTaskResponse labRequest(String patientId, String id) {
        currentUser.requirePlatform(PlatformArea.PATIENTS, 1, "view patient records");
        LabTaskResponse t = lab.readOnly(patientId, id).orElseThrow(() -> new ResourceNotFoundException("Lab request", id));
        audit.recordForPatient(t.hospitalId(), patientId, LAB_VIEW, "Lab request", id, List.of());
        return t;
    }
}
