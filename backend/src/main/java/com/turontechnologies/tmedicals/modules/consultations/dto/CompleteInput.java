package com.turontechnologies.tmedicals.modules.consultations.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;

public record CompleteInput(
        @Valid NotesInput notes,
        @Size(max = 50) List<@Valid PrescriptionInput> prescription,
        @Size(max = 50) List<@Size(max = 40) String> tests,
        @Size(max = 2000) String labNote) {}
