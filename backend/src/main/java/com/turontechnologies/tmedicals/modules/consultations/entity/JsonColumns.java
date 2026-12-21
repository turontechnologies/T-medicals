package com.turontechnologies.tmedicals.modules.consultations.entity;

import jakarta.persistence.AttributeConverter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** JSON columns of a consultation. Each is read and written only with its row. */
final class JsonColumns {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private JsonColumns() {}

    static class VitalsJson implements AttributeConverter<Map<String, Object>, String> {
        private static final TypeReference<LinkedHashMap<String, Object>> TYPE = new TypeReference<>() {};

        @Override
        public String convertToDatabaseColumn(Map<String, Object> v) {
            return JSON.writeValueAsString(v == null ? Map.of() : v);
        }

        @Override
        public Map<String, Object> convertToEntityAttribute(String s) {
            return s == null || s.isBlank() ? new LinkedHashMap<>() : JSON.readValue(s, TYPE);
        }
    }

    static class AmendmentsJson implements AttributeConverter<List<Amendment>, String> {
        private static final TypeReference<List<Amendment>> TYPE = new TypeReference<>() {};

        @Override
        public String convertToDatabaseColumn(List<Amendment> v) {
            return JSON.writeValueAsString(v == null ? List.of() : v);
        }

        @Override
        public List<Amendment> convertToEntityAttribute(String s) {
            return s == null || s.isBlank() ? List.of() : List.copyOf(JSON.readValue(s, TYPE));
        }
    }

    static class DraftJson implements AttributeConverter<Draft, String> {
        @Override
        public String convertToDatabaseColumn(Draft v) {
            return v == null ? null : JSON.writeValueAsString(v);
        }

        @Override
        public Draft convertToEntityAttribute(String s) {
            return s == null || s.isBlank() ? null : JSON.readValue(s, Draft.class);
        }
    }

    /** Null until the consultation is completed. */
    static class OutcomeJson implements AttributeConverter<List<String>, String> {
        private static final TypeReference<List<String>> TYPE = new TypeReference<>() {};

        @Override
        public String convertToDatabaseColumn(List<String> v) {
            return v == null ? null : JSON.writeValueAsString(v);
        }

        @Override
        public List<String> convertToEntityAttribute(String s) {
            return s == null || s.isBlank() ? null : List.copyOf(JSON.readValue(s, TYPE));
        }
    }
}
