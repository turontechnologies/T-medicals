package com.turontechnologies.tmedicals.modules.laboratory.service;

import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse.Link;
import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse.Tile;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardParts;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardParts.AttentionSlot;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardParts.TileSlot;
import com.turontechnologies.tmedicals.modules.dashboard.service.DashboardSource;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.Module;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** "Lab work to do" (laboratory ≥ 1) and this doctor's results ready (consultation ≥ 3). */
@Component
@RequiredArgsConstructor
class LabDashboard implements DashboardSource {

    private final LabTaskService tasks;

    @Override
    public void contribute(DashboardParts parts, AuthenticatedUser me) {
        if (me.level(Module.LABORATORY.label()) >= 1) {
            var c = tasks.counts();
            parts.tile(TileSlot.LAB, Tile.count("lab", "Lab work to do", c.readyToStart() + c.processing(),
                    (c.pending() - c.readyToStart()) + " awaiting payment", "/laboratory"));
        }
        if (me.level(Module.CONSULTATION.label()) >= 3) {
            for (var r : tasks.resultsReady(me.hospitalId(), me.id())) {
                parts.attention(AttentionSlot.RESULTS, "success", "Results ready for " + r.patientName(),
                        new Link("labTask", r.labTaskId()));
            }
        }
    }
}
