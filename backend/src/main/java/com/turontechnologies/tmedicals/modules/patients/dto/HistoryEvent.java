package com.turontechnologies.tmedicals.modules.patients.dto;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import java.time.Instant;

/** One entry on the profile timeline (contract §5.6). {@code ref} links to the record. */
public record HistoryEvent(Instant at, String kind, String title, ActorRef by, Ref ref) {

    public record Ref(String type, String id) {}
}
