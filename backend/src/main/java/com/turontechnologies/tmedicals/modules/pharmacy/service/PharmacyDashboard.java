package com.turontechnologies.tmedicals.modules.pharmacy.service;

import static com.turontechnologies.tmedicals.modules.dashboard.service.DashboardParts.plural;

import com.turontechnologies.tmedicals.common.persistence.Specs;
import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse.Link;
import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse.Tile;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardParts;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardParts.AttentionSlot;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardParts.TileSlot;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardSource;
import com.turontechnologies.tmedicals.modules.patients.service.PatientLookup;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTask;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.PharmacyTaskStatus;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.PrescriptionItem;
import com.turontechnologies.tmedicals.modules.pharmacy.repository.PharmacyTaskRepository;
import com.turontechnologies.tmedicals.modules.pharmacy.repository.PharmacyTaskSpecs;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.Module;
import java.util.EnumSet;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

/**
 * "Ready to dispense" and stock alerts (pharmacy ≥ 1), and the substitutions waiting on this doctor
 * (consultation ≥ 3).
 */
@Component
@RequiredArgsConstructor
class PharmacyDashboard implements DashboardSource {

    private final PharmacyTaskService tasks;
    private final DrugService drugs;
    private final PharmacyTaskRepository repository;
    private final PatientLookup patients;

    @Override
    public void contribute(DashboardParts parts, AuthenticatedUser me) {
        if (me.level(Module.PHARMACY.label()) >= 1) {
            var c = tasks.counts();
            parts.tile(TileSlot.DISPENSE, Tile.count("dispense", "Ready to dispense", c.ready(),
                    c.pending() + " awaiting payment", "/pharmacy"));
            var d = drugs.summary();
            long alerts = d.lowStock() + d.outOfStock() + d.expired();
            if (alerts > 0) parts.attention(AttentionSlot.STOCK, "warning",
                    plural(alerts, "drug") + " low, out of stock or expired", Link.to("inventory"));
        }
        if (me.level(Module.CONSULTATION.label()) >= 3) {
            List<PharmacyTask> waiting = repository.findAll(Specs.all(
                    PharmacyTaskSpecs.inHospital(me.hospitalId()), PharmacyTaskSpecs.doctor(me.id()),
                    PharmacyTaskSpecs.status(EnumSet.of(PharmacyTaskStatus.AWAITING_DOCTOR))),
                    PageRequest.of(0, 8, Sort.by("createdAt", "id"))).getContent();
            if (waiting.isEmpty()) return;
            var cards = patients.cards(waiting.stream().map(PharmacyTask::getPatientId).toList());
            for (PharmacyTask t : waiting) {
                var card = cards.get(t.getPatientId());
                for (PrescriptionItem it : t.getItems()) {
                    if (it.sub() == null || !it.sub().pending()) continue;
                    parts.attention(AttentionSlot.SUBSTITUTION, "violet",
                            "Pharmacy asks to swap %s for %s (%s)".formatted(it.name(), it.sub().name(),
                                    card == null ? t.getPatientId() : card.name()),
                            new Link("pharmacyTask", t.getId()));
                }
            }
        }
    }
}
