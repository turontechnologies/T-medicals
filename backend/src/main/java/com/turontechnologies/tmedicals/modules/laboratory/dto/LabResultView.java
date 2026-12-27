package com.turontechnologies.tmedicals.modules.laboratory.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.turontechnologies.tmedicals.common.api.ActorRef;
import java.time.Instant;

/** {@code LabResult}. In {@code previous[]} it also has {@code replacedAt}, {@code replacedBy} and {@code reason}. */
public record LabResultView(
        String value, String flag, String comment, @JsonInclude(JsonInclude.Include.ALWAYS) LabFileView file,
        ActorRef by, Instant at, Instant replacedAt, ActorRef replacedBy, String reason) {}
