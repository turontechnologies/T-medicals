package com.turontechnologies.tmedicals.modules.staff.entity;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import tools.jackson.databind.json.JsonMapper;

/** A staff member's next of kin. Kept as one JSON column: it is only ever read with the person. */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record StaffNok(String name, String relationship, String phone, String email, String address) {

    @Converter
    public static class Json implements AttributeConverter<StaffNok, String> {
        private static final JsonMapper JSON = JsonMapper.builder().build();

        @Override
        public String convertToDatabaseColumn(StaffNok value) {
            return value == null ? null : JSON.writeValueAsString(value);
        }

        @Override
        public StaffNok convertToEntityAttribute(String json) {
            return json == null || json.isBlank() ? null : JSON.readValue(json, StaffNok.class);
        }
    }
}
