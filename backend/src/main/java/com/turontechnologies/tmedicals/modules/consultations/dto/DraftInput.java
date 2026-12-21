package com.turontechnologies.tmedicals.modules.consultations.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.List;

/** The wizard's unfinished orders. Nothing here is checked until the consultation is completed. */
public record DraftInput(
        @Size(max = 50) List<@Valid PrescriptionInput> rx,
        @Size(max = 50) List<@Size(max = 40) String> tests,
        @Size(max = 2000) String labNote,
        @Min(0) @Max(10) Integer step) {}
