package com.turontechnologies.tmedicals.modules.hospital.service;

import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.common.exception.ConflictException;
import com.turontechnologies.tmedicals.common.exception.ResourceNotFoundException;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.hospital.dto.HospitalPatch;
import com.turontechnologies.tmedicals.modules.hospital.dto.HospitalSettingsResponse;
import com.turontechnologies.tmedicals.modules.hospital.entity.Hospital;
import com.turontechnologies.tmedicals.modules.hospital.repository.HospitalRepository;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.Module;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A hospital's own details (contract §13.1–13.2, story HA-05). */
@Service
@RequiredArgsConstructor
@Transactional
public class HospitalSettingsService {

    private final HospitalRepository hospitals;
    private final CurrentUser currentUser;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public HospitalSettingsResponse get() {
        currentUser.require(Module.SETTINGS, 1, "view settings");
        return HospitalSettingsResponse.of(mine());
    }

    public HospitalSettingsResponse update(HospitalPatch in) {
        currentUser.require(Module.SETTINGS, 2, "edit hospital details");
        Hospital h = mine();
        if (in.code() != null && !in.code().trim().equalsIgnoreCase(h.getCode())) {
            throw new ConflictException("The hospital code can’t change. It’s part of every patient ID.");
        }
        if (in.currency() != null && !in.currency().equals(h.getCurrency())) {
            throw new ConflictException("Only T-Medical support can change the currency.");
        }
        List<FieldChange> changes = HospitalDetails.apply(h, in);
        if (!changes.isEmpty()) audit.record(h.getId(), "Hospital details updated", "Hospital", h.getId(), changes);
        return HospitalSettingsResponse.of(h);
    }

    private Hospital mine() {
        String id = currentUser.hospitalId();
        return hospitals.findById(id).orElseThrow(() -> new ResourceNotFoundException("Hospital", id));
    }
}
