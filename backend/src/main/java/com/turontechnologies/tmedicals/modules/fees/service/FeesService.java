package com.turontechnologies.tmedicals.modules.fees.service;

import com.turontechnologies.tmedicals.modules.fees.entity.ConsultType;
import com.turontechnologies.tmedicals.modules.fees.entity.HospitalFees;
import com.turontechnologies.tmedicals.modules.fees.entity.LabTestDef;
import com.turontechnologies.tmedicals.modules.fees.repository.HospitalFeesRepository;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class FeesService {

    private final HospitalFeesRepository fees;
    private final com.turontechnologies.tmedicals.modules.platform.service.PlatformSettingsService platform;

    /** The registration fee in naira. Joins the caller's transaction. */
    @Transactional(readOnly = true)
    public long registrationFee(String hospitalId) {
        return fees.findById(hospitalId)
                .map(f -> f.getRegistration().setScale(0, java.math.RoundingMode.HALF_UP).longValueExact())
                .orElse(0L);
    }

    /** A consultation type that can be booked now: not archived. Fee in naira. */
    public record BookableType(String id, String name, long fee) {}

    @Transactional(readOnly = true)
    public java.util.Optional<BookableType> bookableConsultType(String hospitalId, String typeId) {
        return fees.findById(hospitalId).stream()
                .flatMap(f -> f.getConsultTypes().stream())
                .filter(t -> t.id().equals(typeId) && !t.archived())
                .findFirst()
                .map(t -> new BookableType(t.id(), t.name(),
                        t.fee().setScale(0, java.math.RoundingMode.HALF_UP).longValueExact()));
    }

    /** A lab test that can be ordered now: not archived. Price in naira. */
    public record OrderableTest(String id, String name, long price, String unit, String range) {}

    /** The orderable tests among {@code ids}, by ID. Archived or unknown IDs are left out. */
    @Transactional(readOnly = true)
    public java.util.Map<String, OrderableTest> orderableTests(String hospitalId, java.util.Collection<String> ids) {
        return fees.findById(hospitalId).stream()
                .flatMap(f -> f.getLabTests().stream())
                .filter(t -> ids.contains(t.id()) && !t.archived())
                .collect(java.util.stream.Collectors.toMap(LabTestDef::id, t -> new OrderableTest(t.id(), t.name(),
                        t.price().setScale(0, java.math.RoundingMode.HALF_UP).longValueExact(), t.unit(), t.range()),
                        (a, b) -> a));
    }

    /**
     * The starting price list for a new hospital ({@code defaultFees} in the frontend's core.ts). The registration
     * and general consultation fees come from the platform settings (§16.6).
     */
    public void createDefaults(String hospitalId) {
        var start = platform.defaultFees();
        fees.save(new HospitalFees(
                hospitalId,
                BigDecimal.valueOf(start.registration()),
                List.of(
                        consult("general", "General", start.general()),
                        consult("specialist", "Specialist", 12000),
                        consult("followup", "Follow-up", 3000)),
                List.of(
                        test("fbc", "Full Blood Count", 4500, "", "See panel"),
                        test("mp", "Malaria Parasite", 2000, "", "Not seen"),
                        test("wdl", "Widal Test", 2500, "titre", "< 1:80"),
                        test("fbs", "Fasting Blood Sugar", 1500, "mmol/L", "3.9 – 5.6"),
                        test("rbs", "Random Blood Sugar", 1500, "mmol/L", "< 7.8"),
                        test("ua", "Urinalysis", 2000, "", "Negative"),
                        test("lft", "Liver Function Test", 9000, "", "See panel"),
                        test("eu", "Electrolytes, Urea & Creatinine", 8500, "", "See panel"),
                        test("lip", "Lipid Profile", 9500, "mmol/L", "Total chol. < 5.2"),
                        test("hb", "Haemoglobin", 1500, "g/dL", "12 – 16"),
                        test("hbs", "Genotype", 3000, "", "—"),
                        test("cxr", "Chest X-ray", 15000, "", "Report"),
                        test("uss", "Abdominal Ultrasound", 18000, "", "Report"))));
    }

    private static ConsultType consult(String id, String name, long fee) {
        return new ConsultType(id, name, BigDecimal.valueOf(fee), null, false);
    }

    private static LabTestDef test(String id, String name, long price, String unit, String range) {
        return new LabTestDef(id, name, BigDecimal.valueOf(price), unit, range, false);
    }
}
