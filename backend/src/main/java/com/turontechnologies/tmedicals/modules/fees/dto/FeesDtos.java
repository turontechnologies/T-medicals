package com.turontechnologies.tmedicals.modules.fees.dto;

import com.turontechnologies.tmedicals.modules.fees.entity.ConsultType;
import com.turontechnologies.tmedicals.modules.fees.entity.LabTestDef;
import java.math.RoundingMode;
import java.util.List;

/** The Fees tab (contract §13.3). Money is whole naira. */
public final class FeesDtos {

    private FeesDtos() {}

    public record FeesView(long registration, List<ConsultTypeView> consultTypes, long labTestCount) {}

    public record Registration(long registration) {}

    public record ConsultTypeView(String id, String name, long fee, String description, boolean archived) {
        public static ConsultTypeView of(ConsultType t) {
            return new ConsultTypeView(t.id(), t.name(), t.fee().setScale(0, RoundingMode.HALF_UP).longValueExact(),
                    t.description() == null ? "" : t.description(), t.archived());
        }
    }

    public record LabTestView(String id, String name, long price, String unit, String range, boolean archived) {
        public static LabTestView of(LabTestDef t) {
            return new LabTestView(t.id(), t.name(), t.price().setScale(0, RoundingMode.HALF_UP).longValueExact(),
                    t.unit(), t.range(), t.archived());
        }
    }

    public record AmountInput(Long amount) {}

    /** POST needs {@code name} and {@code fee}; PATCH changes only what is sent. */
    public record ConsultTypeInput(String name, Long fee, String description) {}

    /** POST needs {@code name} and {@code price}; PATCH changes only what is sent. */
    public record LabTestInput(String name, Long price, String unit, String range) {}

    public record ArchivedInput(Boolean archived) {}
}
