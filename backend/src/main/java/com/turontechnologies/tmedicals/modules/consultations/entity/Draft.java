package com.turontechnologies.tmedicals.modules.consultations.entity;

import java.time.Instant;
import java.util.List;

/** The doctor's unfinished orders and wizard step, so they can pick up where they left off. */
public record Draft(List<PrescriptionLine> rx, List<String> tests, String labNote, int step, Instant savedAt) {}
