package com.turontechnologies.tmedicals.modules.patients.service;

import static com.turontechnologies.tmedicals.modules.dashboard.service.DashboardParts.plural;

import com.turontechnologies.tmedicals.common.persistence.Specs;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse.Tile;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardParts;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardParts.TileSlot;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardSource;
import com.turontechnologies.tmedicals.modules.patients.entity.Patient;
import com.turontechnologies.tmedicals.modules.patients.entity.PatientStatus;
import com.turontechnologies.tmedicals.modules.patients.repository.PatientRepository;
import com.turontechnologies.tmedicals.modules.patients.repository.PatientSpecs;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.Module;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

/** "Patients registered today" (patients ≥ 1). */
@Component
@RequiredArgsConstructor
class PatientsDashboard implements DashboardSource {

    private final PatientRepository patients;
    private final HospitalCalendar calendar;

    @Override
    public void contribute(DashboardParts parts, AuthenticatedUser me) {
        if (me.level(Module.PATIENTS.label()) < 1) return;
        var mine = PatientSpecs.inHospital(me.hospitalId());
        Specification<Patient> today = (root, query, cb) ->
                cb.greaterThanOrEqualTo(root.get("createdAt"), calendar.startOf(calendar.today()));
        long registered = patients.count(Specs.all(mine, today));
        long pending = patients.count(Specs.all(mine, PatientSpecs.status(PatientStatus.PENDING_PAYMENT)));
        parts.tile(TileSlot.REGISTERED, Tile.count("registered", "Patients registered today", registered,
                plural(pending, "awaiting fee payment", "awaiting fee payment"), "/patients"));
    }
}
