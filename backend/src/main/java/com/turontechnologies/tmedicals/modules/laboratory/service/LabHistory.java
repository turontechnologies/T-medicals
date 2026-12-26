package com.turontechnologies.tmedicals.modules.laboratory.service;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.api.StaffRef;
import com.turontechnologies.tmedicals.modules.laboratory.entity.LabTask;
import com.turontechnologies.tmedicals.modules.laboratory.entity.LabTaskStatus;
import com.turontechnologies.tmedicals.modules.laboratory.entity.LabTestOrder;
import com.turontechnologies.tmedicals.modules.laboratory.repository.LabTaskRepository;
import com.turontechnologies.tmedicals.modules.patients.dto.HistoryEvent;
import com.turontechnologies.tmedicals.modules.patients.service.PatientHistorySource;
import com.turontechnologies.tmedicals.modules.staff.service.StaffDirectory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** "Lab request: Malaria Parasite, Full Blood Count" and "Results: Malaria Parasite" on the timeline. */
@Component
@RequiredArgsConstructor
class LabHistory implements PatientHistorySource {

    private final LabTaskRepository tasks;
    private final StaffDirectory staff;

    @Override
    public List<HistoryEvent> events(String hospitalId, String patientId) {
        List<LabTask> list = tasks.findByHospitalIdAndPatientIdOrderByCreatedAtDesc(hospitalId, patientId);
        Map<String, StaffRef> doctors = staff.refs(list.stream().map(LabTask::getDoctorId).collect(Collectors.toSet()));
        List<HistoryEvent> events = new ArrayList<>();
        for (LabTask t : list) {
            var ref = new HistoryEvent.Ref("labTask", t.getId());
            StaffRef d = doctors.get(t.getDoctorId());
            events.add(new HistoryEvent(t.getCreatedAt(), "lab-request",
                    "Lab request: " + t.getTests().stream().map(LabTestOrder::name).collect(Collectors.joining(", ")),
                    d == null ? null : new ActorRef(d.id(), d.name(), d.title()), ref));
            if (t.getStatus() == LabTaskStatus.COMPLETED) {
                events.add(new HistoryEvent(t.getCompletedAt(), "lab-result",
                        "Results: " + t.getTests().stream().filter(LabTestOrder::live).map(LabTestOrder::name)
                                .collect(Collectors.joining(", ")),
                        t.getCompletedBy() == null ? null : t.getCompletedBy().ref(), ref));
            }
        }
        return events;
    }
}
