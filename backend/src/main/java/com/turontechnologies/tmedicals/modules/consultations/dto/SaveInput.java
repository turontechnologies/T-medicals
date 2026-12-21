package com.turontechnologies.tmedicals.modules.consultations.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.Map;

/** PATCH body: the clinical fields (see {@link NotesInput}) plus the draft orders. */
public record SaveInput(
        @Size(max = 20) Map<String, Object> vitals,
        @Size(max = 10000) String complaint,
        @Size(max = 10000) String history,
        @Size(max = 10000) String exam,
        @Size(max = 4000) String diagnosis,
        @Size(max = 10000) String notes,
        @Size(max = 4000) String followUp,
        @Valid DraftInput draft) {

    public NotesInput notesPart() {
        return new NotesInput(vitals, complaint, history, exam, diagnosis, notes, followUp);
    }
}
