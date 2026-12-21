package com.turontechnologies.tmedicals.modules.consultations.dto;

import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * The clinical fields. A field left out (or null) is unchanged; send {@code ""} to empty a text
 * field and {@code {}} to empty vitals.
 */
public record NotesInput(
        @Size(max = 20) Map<String, Object> vitals,
        @Size(max = 10000) String complaint,
        @Size(max = 10000) String history,
        @Size(max = 10000) String exam,
        @Size(max = 4000) String diagnosis,
        @Size(max = 10000) String notes,
        @Size(max = 4000) String followUp) {}
