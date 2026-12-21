package com.turontechnologies.tmedicals.modules.pharmacy.service;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.api.StaffRef;
import com.turontechnologies.tmedicals.modules.patients.dto.HistoryEvent;
import com.turontechnologies.tmedicals.modules.patients.service.PatientHistorySource;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.Dispensing;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTask;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.PrescriptionItem;
import com.turontechnologies.tmedicals.modules.pharmacy.repository.PharmacyTaskRepository;
import com.turontechnologies.tmedicals.modules.staff.service.StaffDirectory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** "Prescription: Amoxicillin 500 mg, Paracetamol" and "Dispensed: Amoxicillin 500 mg × 10" on the timeline. */
@Component
@RequiredArgsConstructor
class PrescriptionHistory implements PatientHistorySource {

    private final PharmacyTaskRepository tasks;
    private final StaffDirectory staff;

    @Override
    public List<HistoryEvent> events(String hospitalId, String patientId) {
        List<PharmacyTask> list = tasks.findByHospitalIdAndPatientIdOrderByCreatedAtDesc(hospitalId, patientId);
        Map<String, StaffRef> doctors =
                staff.refs(list.stream().map(PharmacyTask::getDoctorId).collect(Collectors.toSet()));
        List<HistoryEvent> events = new ArrayList<>();
        for (PharmacyTask t : list) {
            var ref = new HistoryEvent.Ref("pharmacyTask", t.getId());
            StaffRef d = doctors.get(t.getDoctorId());
            events.add(new HistoryEvent(t.getCreatedAt(), "prescription",
                    "Prescription: " + t.getItems().stream().map(PrescriptionItem::name).collect(Collectors.joining(", ")),
                    d == null ? null : new ActorRef(d.id(), d.name(), d.title()), ref));
            for (Dispensing x : t.getDispensings()) {
                events.add(new HistoryEvent(x.at(), "dispensing",
                        "Dispensed: " + x.lines().stream().map(l -> l.name() + " × " + l.qty())
                                .collect(Collectors.joining(", ")),
                        x.by(), ref));
            }
        }
        return events;
    }
}
