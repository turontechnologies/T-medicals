package com.turontechnologies.tmedicals.modules.pharmacy.entity;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import java.time.Instant;
import java.util.List;

/** One hand-over of drugs. A prescription may be dispensed in several. */
public record Dispensing(Instant at, ActorRef by, List<Line> lines) {

    public record Line(String name, int qty) {}
}
