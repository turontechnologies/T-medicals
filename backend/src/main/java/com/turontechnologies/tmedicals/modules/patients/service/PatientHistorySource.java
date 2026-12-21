package com.turontechnologies.tmedicals.modules.patients.service;

import com.turontechnologies.tmedicals.modules.patients.dto.HistoryEvent;
import java.util.List;

/**
 * Another module's events for a patient's timeline. Modules implement this as a bean, so the
 * patients module never depends on them. {@link PatientService} keeps only the kinds the caller may see.
 */
public interface PatientHistorySource {

    List<HistoryEvent> events(String hospitalId, String patientId);
}
