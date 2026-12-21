package com.turontechnologies.tmedicals.modules.pharmacy.dto;

import com.turontechnologies.tmedicals.modules.pharmacy.entity.Drug;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.StockStatus;
import java.time.LocalDate;

/** {@code Drug & { stockStatus }}. */
public record DrugResponse(
        String id, String hospitalId, String name, String category, String unit, long price, int qty, int reorder,
        LocalDate expiry, StockStatus stockStatus) {

    public static DrugResponse from(Drug d, LocalDate today) {
        return new DrugResponse(d.getId(), d.getHospitalId(), d.getName(), d.getCategory(), d.getUnit(), d.getPrice(),
                d.getQty(), d.getReorder(), d.getExpiry(), d.stockStatus(today));
    }
}
