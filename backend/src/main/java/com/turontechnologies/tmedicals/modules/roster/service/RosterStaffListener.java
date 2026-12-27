package com.turontechnologies.tmedicals.modules.roster.service;

import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.roster.entity.Shift;
import com.turontechnologies.tmedicals.modules.roster.repository.ShiftRepository;
import com.turontechnologies.tmedicals.modules.staff.event.StaffSuspended;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Suspending someone takes them off the roster from today on (contract §11.5), in the same transaction. */
@Component
@RequiredArgsConstructor
class RosterStaffListener {

    private final ShiftRepository shifts;
    private final AuditService audit;

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void suspended(StaffSuspended e) {
        List<Shift> gone = shifts.findByStaffIdAndDayGreaterThanEqual(e.staffId(), e.from());
        if (gone.isEmpty()) return;
        shifts.deleteAll(gone);
        audit.record(e.hospitalId(), "Shifts removed", RosterService.ENTITY, e.staffId(),
                List.of(new FieldChange(e.name(), gone.size() + (gone.size() == 1 ? " shift" : " shifts"), "Off")));
    }
}
