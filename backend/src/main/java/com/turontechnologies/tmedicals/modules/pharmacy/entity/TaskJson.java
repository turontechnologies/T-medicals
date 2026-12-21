package com.turontechnologies.tmedicals.modules.pharmacy.entity;

import jakarta.persistence.AttributeConverter;
import java.util.List;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** JSON columns of a pharmacy task. */
final class TaskJson {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private TaskJson() {}

    static class Items implements AttributeConverter<List<PrescriptionItem>, String> {
        private static final TypeReference<List<PrescriptionItem>> TYPE = new TypeReference<>() {};

        @Override
        public String convertToDatabaseColumn(List<PrescriptionItem> v) {
            return JSON.writeValueAsString(v == null ? List.of() : v);
        }

        @Override
        public List<PrescriptionItem> convertToEntityAttribute(String s) {
            return s == null || s.isBlank() ? List.of() : List.copyOf(JSON.readValue(s, TYPE));
        }
    }

    static class Dispensings implements AttributeConverter<List<Dispensing>, String> {
        private static final TypeReference<List<Dispensing>> TYPE = new TypeReference<>() {};

        @Override
        public String convertToDatabaseColumn(List<Dispensing> v) {
            return JSON.writeValueAsString(v == null ? List.of() : v);
        }

        @Override
        public List<Dispensing> convertToEntityAttribute(String s) {
            return s == null || s.isBlank() ? List.of() : List.copyOf(JSON.readValue(s, TYPE));
        }
    }
}
