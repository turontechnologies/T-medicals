package com.turontechnologies.tmedicals.modules.platform.dto;

import com.turontechnologies.tmedicals.modules.hospital.dto.HospitalResponse;
import java.util.List;

/** The Super Admin dashboard (contract §16.1). Money is whole naira. */
public record PlatformDashboard(
        Hospitals hospitals,
        List<HospitalName> pendingActivation,
        Patients patients,
        long revenueThisMonth,
        String commissionText,
        String revenuePeriod,
        List<HospitalRevenue> revenueByHospital,
        List<HospitalResponse> topHospitals) {

    public record Hospitals(long registered, long active, long pending, long suspended, int activePercent) {}

    public record HospitalName(String id, String name) {}

    public record Patients(long total, long registeredToday) {}

    public record HospitalRevenue(String hospitalId, String name, String code, long value) {}
}
