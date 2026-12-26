package com.turontechnologies.tmedicals.modules.laboratory.entity;

import jakarta.persistence.AttributeConverter;
import java.util.List;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** The tests column of a lab request. */
final class LabJson {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private LabJson() {}

    static class Tests implements AttributeConverter<List<LabTestOrder>, String> {
        private static final TypeReference<List<LabTestOrder>> TYPE = new TypeReference<>() {};

        @Override
        public String convertToDatabaseColumn(List<LabTestOrder> v) {
            return JSON.writeValueAsString(v == null ? List.of() : v);
        }

        @Override
        public List<LabTestOrder> convertToEntityAttribute(String s) {
            return s == null || s.isBlank() ? List.of() : List.copyOf(JSON.readValue(s, TYPE));
        }
    }
}
