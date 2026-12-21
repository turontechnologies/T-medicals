package com.turontechnologies.tmedicals.modules.patients.entity;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import tools.jackson.databind.json.JsonMapper;

/** {@code NextOfKin} in domain.ts. Kept as one JSON column: it is only ever read with the patient. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record NextOfKin(String name, String relationship, String phone, String email, String address) {

    @Converter
    public static class Json implements AttributeConverter<NextOfKin, String> {
        private static final JsonMapper JSON = JsonMapper.builder().build();

        @Override
        public String convertToDatabaseColumn(NextOfKin value) {
            return value == null ? null : JSON.writeValueAsString(value);
        }

        @Override
        public NextOfKin convertToEntityAttribute(String json) {
            return json == null || json.isBlank() ? null : JSON.readValue(json, NextOfKin.class);
        }
    }
}
