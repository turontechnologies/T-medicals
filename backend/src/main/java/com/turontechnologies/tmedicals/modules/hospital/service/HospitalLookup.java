package com.turontechnologies.tmedicals.modules.hospital.service;

import com.turontechnologies.tmedicals.modules.hospital.entity.HospitalStatus;
import com.turontechnologies.tmedicals.modules.hospital.repository.HospitalRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only facts about a hospital that other modules need. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HospitalLookup {

    private final HospitalRepository hospitals;

    public record Summary(String name, String code, String logo) {}

    /** What receipts and payment pages show about the hospital. */
    public record Contact(String name, String code, String address, String phone, String logo, String currency) {}

    public boolean isActive(String id) {
        return hospitals.findStatus(id).filter(s -> s == HospitalStatus.ACTIVE).isPresent();
    }

    public Summary summary(String id) {
        return hospitals.findById(id)
                .map(h -> new Summary(h.getName(), h.getCode(), h.getLogo()))
                .orElseThrow();
    }

    public Contact contact(String id) {
        return hospitals.findById(id)
                .map(h -> new Contact(h.getName(), h.getCode(),
                        java.util.stream.Stream.of(h.getAddress(), h.getCity(), h.getState())
                                .filter(part -> part != null && !part.isBlank())
                                .collect(java.util.stream.Collectors.joining(", ")), h.getPhone(), h.getLogo(),
                        h.getCurrency()))
                .orElseThrow();
    }
}
