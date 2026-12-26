package com.turontechnologies.tmedicals.modules.patients.service;

import com.turontechnologies.tmedicals.modules.patients.entity.Patient;
import com.turontechnologies.tmedicals.modules.patients.repository.PatientRepository;
import com.turontechnologies.tmedicals.modules.patients.entity.PatientStatus;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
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
    public record Card(
            String id, String hospitalId, String name, String photo, String email, String sex, LocalDate dob,
            String phone, List<String> allergies, PatientStatus status) {

        static Card of(Patient p) {
            return new Card(p.getId(), p.getHospitalId(), p.getName(), p.getPhoto(),
                    p.getEmail() == null ? "" : p.getEmail(), p.getSex(), p.getDob(), p.getPhone(),
                    p.getAllergies(), p.getStatus());
        }
    }

    public Card card(String id) {
        return patients.findById(id).map(Card::of).orElseThrow();
    }

    /** Empty when there is no such patient at this hospital. */
    public Optional<Card> find(String hospitalId, String id) {
        return patients.findByIdAndHospitalId(id, hospitalId).map(Card::of);
    }

    /** One query for a page of rows. Ids with no patient are left out. */
    public Map<String, Card> cards(Collection<String> ids) {
        if (ids.isEmpty()) return Map.of();
        return patients.findAllById(Set.copyOf(ids)).stream()
                .map(Card::of)
                .collect(Collectors.toMap(Card::id, Function.identity()));
    }

    /** Every patient on the platform, and how many were added since {@code from}. */
    public long[] platformCounts(java.time.Instant from) {
        return new long[] {patients.count(), patients.countByCreatedAtGreaterThanEqual(from)};
    }
}
