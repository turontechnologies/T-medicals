package com.turontechnologies.tmedicals.modules.staff.event;

import java.time.LocalDate;

/** Published in the same transaction as the suspension. The roster drops shifts from {@code from} on. */
public record StaffSuspended(String hospitalId, String staffId, String name, LocalDate from) {}
