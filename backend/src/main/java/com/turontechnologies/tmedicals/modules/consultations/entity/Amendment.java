package com.turontechnologies.tmedicals.modules.consultations.entity;

import com.turontechnologies.tmedicals.common.api.ActorRef;
import com.turontechnologies.tmedicals.common.api.FieldChange;
import java.time.Instant;
import java.util.List;

/** A signed change to notes after completion. Completed notes are never overwritten silently. */
public record Amendment(Instant at, ActorRef by, List<FieldChange> changes) {}
