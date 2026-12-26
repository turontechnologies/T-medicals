package com.turontechnologies.tmedicals.modules.hospital.dto;

import com.turontechnologies.tmedicals.modules.hospital.entity.Hospital;

/** {@code Hospital} as the hospital itself sees it (contract §13.1): no status, admins, dates or platform stats. */
public record HospitalSettingsResponse(
        String id, String code, String name, String reg, String type, String address, String city, String state,
        String phone, String email, String website, int beds, String logo, String currency) {

    public static HospitalSettingsResponse of(Hospital h) {
        return new HospitalSettingsResponse(h.getId(), h.getCode(), h.getName(), h.getReg(), h.getType(),
                h.getAddress(), h.getCity(), h.getState(), h.getPhone(), h.getEmail(), h.getWebsite(), h.getBeds(),
                h.getLogo(), h.getCurrency());
    }
}
