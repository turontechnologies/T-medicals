package com.turontechnologies.tmedicals.modules.pharmacy.service;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The allergy a drug may trigger, by the same rule as {@code clash} in the consultation screen:
 * the drug's name contains the allergy, or the allergy is a known class (penicillin) and the drug
 * belongs to it (amoxicillin).
 */
final class Allergies {

    private static final Map<String, List<String>> CLASSES = Map.of(
            "penicillin", List.of("amoxicillin"),
            "aspirin", List.of("aspirin"),
            "codeine", List.of("codeine"),
            "sulfa", List.of("sulfa", "co-trimoxazole"));

    private Allergies() {}

    static Optional<String> clash(List<String> allergies, String drugName) {
        if (allergies == null) return Optional.empty();
        String drug = drugName.toLowerCase(Locale.ROOT);
        return allergies.stream()
                .filter(a -> !a.isBlank())
                .filter(a -> {
                    String allergy = a.toLowerCase(Locale.ROOT).trim();
                    return drug.contains(allergy)
                            || CLASSES.entrySet().stream().anyMatch(e -> allergy.contains(e.getKey())
                                    && e.getValue().stream().anyMatch(drug::contains));
                })
                .findFirst();
    }
}
