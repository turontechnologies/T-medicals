package com.turontechnologies.tmedicals.modules.patients.dto;

import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.patients.service.PatientLookup.Card;
import java.time.LocalDate;
import java.util.List;

/** {@code PatientRef} (contract §2): the patient on rows and records that show one (queue, tasks). */
public record PatientRef(
        String id, String name, String sex, LocalDate dob, int age, String phone, List<String> allergies, String photo) {

    /** Null when the card is missing. */
    public static PatientRef of(Card p, HospitalCalendar calendar) {
        return p == null
                ? null
                : new PatientRef(p.id(), p.name(), p.sex(), p.dob(), calendar.age(p.dob()), p.phone(), p.allergies(),
                        p.photo());
    }
}
