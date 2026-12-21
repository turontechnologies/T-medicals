package com.turontechnologies.tmedicals.modules.patients.service;

import com.turontechnologies.tmedicals.modules.patients.entity.Patient;
import com.turontechnologies.tmedicals.modules.patients.repository.PatientRepository;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only facts about patients that other modules show next to their own records. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PatientLookup {

    private final PatientRepository patients;

    /** {@code email} is empty when none is on file. */
    public record Card(String id, String name, String photo, String email) {

        static Card of(Patient p) {
            return new Card(p.getId(), p.getName(), p.getPhoto(), p.getEmail() == null ? "" : p.getEmail());
        }
    }

    public Card card(String id) {
        return patients.findById(id).map(Card::of).orElseThrow();
    }

    /** One query for a page of rows. Ids with no patient are left out. */
    public Map<String, Card> cards(Collection<String> ids) {
        if (ids.isEmpty()) return Map.of();
        return patients.findAllById(Set.copyOf(ids)).stream()
                .map(Card::of)
                .collect(Collectors.toMap(Card::id, Function.identity()));
    }
}
