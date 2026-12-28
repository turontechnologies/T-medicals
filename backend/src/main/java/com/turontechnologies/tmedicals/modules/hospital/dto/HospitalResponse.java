package com.turontechnologies.tmedicals.modules.hospital.dto;

import com.turontechnologies.tmedicals.modules.auth.account.AccountStatus;
import com.turontechnologies.tmedicals.modules.hospital.entity.HospitalStatus;
import java.time.Instant;
import java.util.List;

/** {@code Hospital} in the frontend's types/domain.ts. adminName/Email/Phone repeat the first admin. */
public record HospitalResponse(
        String id,
        String code,
        String name,
        String reg,
        String type,
        String address,
        String city,
        String state,
        String phone,
        String email,
        String website,
        int beds,
        String logo,
        String currency,
        HospitalStatus status,
        Instant createdAt,
        Instant activatedAt,
        List<Admin> admins,
        String adminName,
        String adminEmail,
        String adminPhone,
        Stats stats) {

    /** @param accountStatus null until the hospital is activated and the account exists */
    public record Admin(String name, String email, String phone, String title, AccountStatus accountStatus) {}

    /** @param staff active staff. Patient and money figures come with the patient and billing modules. */
    /** Figures for the platform hospitals list and Details tab (contract §16.2). Money is whole naira. */
    public record Stats(long staff, long patients, long consultationsCompleted, long collectedThisMonth,
            long commissionThisMonth) {}
}
