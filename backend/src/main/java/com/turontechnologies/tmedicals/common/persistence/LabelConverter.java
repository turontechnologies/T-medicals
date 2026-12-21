package com.turontechnologies.tmedicals.common.persistence;

import jakarta.persistence.AttributeConverter;

/** Stores a {@link Labelled} enum by its label. Subclass it with {@code @Converter(autoApply = true)}. */
public abstract class LabelConverter<E extends Enum<E> & Labelled> implements AttributeConverter<E, String> {

    private final Class<E> type;

    protected LabelConverter(Class<E> type) {
        this.type = type;
    }

    @Override
    public String convertToDatabaseColumn(E value) {
        return value == null ? null : value.label();
    }

    @Override
    public E convertToEntityAttribute(String label) {
        if (label == null) return null;
        for (E value : type.getEnumConstants()) {
            if (value.label().equals(label)) return value;
        }
        throw new IllegalArgumentException("Unknown " + type.getSimpleName() + ": " + label);
    }
}
