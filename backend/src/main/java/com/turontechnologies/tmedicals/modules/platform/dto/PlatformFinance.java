package com.turontechnologies.tmedicals.modules.platform.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.turontechnologies.tmedicals.modules.hospital.entity.HospitalStatus;
import java.time.LocalDate;
import java.util.List;

/** Platform finance (contract §16.5). Money is whole naira; "month", "year" and "allTime" are T-Medical's commission. */
public final class PlatformFinance {

    private PlatformFinance() {}

    public record Summary(String commissionLong, Kpis kpis, List<HospitalRow> byHospital, List<Top> topThisYear) {}

    public record Kpis(long month, long year, long allTime, long hospitalCollectionsThisMonth) {}

    public record HospitalRow(Hospital hospital, long collectedThisMonth, long month, long year, long allTime) {}

    /** {@code logo} is left out when the hospital has none. */
    public record Hospital(String id, String name, String code, @JsonInclude(JsonInclude.Include.NON_EMPTY) String logo,
            HospitalStatus status) {}

    public record Top(String hospitalId, String code, String name, long value) {}

    public record Series(String granularity, List<Point> points) {}

    /** {@code from} and {@code to} are both included. */
    public record Point(String label, String tip, LocalDate from, LocalDate to, long value) {}
}
