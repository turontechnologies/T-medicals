package com.turontechnologies.tmedicals.modules.consultations.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.turontechnologies.tmedicals.modules.laboratory.dto.LabTaskResponse;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.PharmacyTaskResponse;

/** The completed consultation, and the prescription and lab request it raised, if any. */
public record Completed(
        ConsultationResponse consultation,
        @JsonInclude(JsonInclude.Include.ALWAYS) PharmacyTaskResponse pharmacyTask,
        @JsonInclude(JsonInclude.Include.ALWAYS) LabTaskResponse labTask) {}
