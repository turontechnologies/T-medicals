package com.turontechnologies.tmedicals.modules.hospital.mapper;

import com.turontechnologies.tmedicals.modules.auth.account.AccountStatus;
import com.turontechnologies.tmedicals.modules.hospital.dto.HospitalResponse;
import com.turontechnologies.tmedicals.modules.hospital.entity.Hospital;
import java.util.Map;

public final class HospitalMapper {

    private HospitalMapper() {}

    public static HospitalResponse toResponse(Hospital h, long staffCount, Map<String, AccountStatus> accounts) {
        var admins = h.getAdmins().stream()
                .map(a -> new HospitalResponse.Admin(a.name(), a.email(), a.phone(), a.title(), accounts.get(a.email())))
                .toList();
        var first = admins.getFirst();
        return new HospitalResponse(
                h.getId(), h.getCode(), h.getName(), h.getReg(), h.getType(), h.getAddress(), h.getCity(), h.getState(),
                h.getPhone(), h.getEmail(), h.getWebsite(), h.getBeds(), h.getLogo(), h.getCurrency(), h.getStatus(),
                h.getCreatedAt(), h.getActivatedAt(), admins, first.name(), first.email(), first.phone(),
                new HospitalResponse.Stats(staffCount));
    }
}
