package com.turontechnologies.tmedicals.modules.consultations.service;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.api.StaffRef;
import com.turontechnologies.tmedicals.modules.consultations.entity.Consultation;
import com.turontechnologies.tmedicals.modules.consultations.entity.ConsultationStatus;
import com.turontechnologies.tmedicals.modules.consultations.repository.ConsultationRepository;
import com.turontechnologies.tmedicals.modules.patients.dto.HistoryEvent;
import com.turontechnologies.tmedicals.modules.patients.service.PatientHistorySource;
import com.turontechnologies.tmedicals.modules.staff.service.StaffDirectory;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Completed consultations on the patient's timeline: "Consultation with Dr. Kemi Ade: Malaria". */
@Component
@RequiredArgsConstructor
class ConsultationHistory implements PatientHistorySource {

    private final ConsultationRepository consultations;
    private final StaffDirectory staff;

    @Override
    public List<HistoryEvent> events(String hospitalId, String patientId) {
        List<Consultation> done = consultations.findByHospitalIdAndPatientIdAndStatusOrderByCompletedAtDesc(
                hospitalId, patientId, ConsultationStatus.COMPLETED);
        Map<String, StaffRef> doctors = staff.refs(
                done.stream().map(Consultation::getDoctorId).filter(Objects::nonNull).collect(Collectors.toSet()));
        return done.stream()
                .map(c -> {
                    StaffRef d = c.getDoctorId() == null ? null : doctors.get(c.getDoctorId());
                    ActorRef by = d == null ? null : new ActorRef(d.id(), d.name(), d.title());
                    String title = d == null ? "Consultation" : "Consultation with " + d.name();
                    if (c.getDiagnosis() != null && !c.getDiagnosis().isBlank()) title += ": " + c.getDiagnosis();
                    return new HistoryEvent(c.getCompletedAt(), "consultation", title, by,
                            new HistoryEvent.Ref("consultation", c.getId()));
                })
                .toList();
    }
}
