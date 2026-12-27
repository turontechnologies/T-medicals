package com.turontechnologies.tmedicals.modules.platform.dto;

import com.turontechnologies.tmedicals.modules.billing.dto.BillRow;
import com.turontechnologies.tmedicals.modules.consultations.dto.ConsultationRow;
import com.turontechnologies.tmedicals.modules.laboratory.dto.LabTaskRow;
import com.turontechnologies.tmedicals.modules.patients.dto.HistoryEvent;
import com.turontechnologies.tmedicals.modules.patients.dto.PatientResponse;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.PharmacyTaskRow;
import java.util.List;

/** The read-only patient record a Super Admin opens (contract §16.4). */
public record PlatformPatientRecord(PatientResponse patient, Hospital hospital, List<HistoryEvent> history,
        List<ConsultationRow> consultations, List<PharmacyTaskRow> prescriptions, List<LabTaskRow> labRequests,
        List<BillRow> bills) {

    public record Hospital(String id, String name, String code) {}
}
