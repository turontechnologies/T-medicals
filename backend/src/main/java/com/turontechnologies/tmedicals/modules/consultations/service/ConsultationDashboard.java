package com.turontechnologies.tmedicals.modules.consultations.service;

import com.turontechnologies.tmedicals.modules.consultations.service.ConsultationService.View;
import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse.Tile;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardParts;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardParts.TileSlot;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardSource;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.Module;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * "In the queue", "Seen today" and the queue panel (consultation ≥ 1). Doctors count and see only their own
 * patients and unassigned ones, as on the queue screen (§6.1).
 */
@Component
@RequiredArgsConstructor
class ConsultationDashboard implements DashboardSource {

    static final int QUEUE_ROWS = 6;

    private final ConsultationService consultations;

    @Override
    public void contribute(DashboardParts parts, AuthenticatedUser me) {
        int level = me.level(Module.CONSULTATION.label());
        if (level < 1) return;
        var c = consultations.dashboardCounts();
        parts.tile(TileSlot.QUEUE, Tile.count("queue", "In the queue", c.waiting(),
                level >= 3 ? c.waitingForMe() + " for you or any doctor" : c.awaitingPayment() + " awaiting payment",
                "/consultation"));
        parts.tile(TileSlot.SEEN, Tile.count("seen", "Seen today", c.completedToday(),
                c.inProgress() + " in progress now", "/consultation"));
        parts.queue(consultations.list(View.QUEUE, null, null, null, null, 0, QUEUE_ROWS).content());
    }
}
