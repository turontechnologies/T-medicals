package com.turontechnologies.tmedicals.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;

/** One changed field, as kept in the audit trail. */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record FieldChange(String field, Object from, Object to) {}
