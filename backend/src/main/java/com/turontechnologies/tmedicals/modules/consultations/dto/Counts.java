package com.turontechnologies.tmedicals.modules.consultations.dto;

import java.util.List;

/** The queue screen's tab counts (contract §6.2). */
public record Counts(long queue, long awaitingPayment, long completedToday, List<ResultReady> resultsReady) {

    public record ResultReady(String labTaskId, Patient patient) {}

    public record Patient(String id, String name) {}
}
