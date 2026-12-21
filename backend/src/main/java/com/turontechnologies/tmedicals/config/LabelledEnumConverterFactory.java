package com.turontechnologies.tmedicals.config;

import com.turontechnologies.tmedicals.common.persistence.Labelled;
import org.springframework.core.convert.converter.Converter;
import org.springframework.core.convert.converter.ConverterFactory;
import org.springframework.stereotype.Component;

/** Reads labels in query strings, so {@code ?status=Active} works the same as it does in JSON. */
@Component
public class LabelledEnumConverterFactory implements ConverterFactory<String, Labelled> {

    @Override
    public <T extends Labelled> Converter<String, T> getConverter(Class<T> type) {
        return label -> {
            if (label.isBlank()) return null;
            for (T value : type.getEnumConstants()) {
                if (value.label().equals(label)) return value;
            }
            throw new IllegalArgumentException("Unknown value: " + label);
        };
    }
}
