package com.turontechnologies.tmedicals.modules.fees.service;

import static com.turontechnologies.tmedicals.modules.billing.service.Money.naira;

import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.exception.ConflictException;
import com.turontechnologies.tmedicals.common.exception.FieldErrorsException;
import com.turontechnologies.tmedicals.common.exception.ResourceNotFoundException;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.fees.dto.FeesDtos.ArchivedInput;
import com.turontechnologies.tmedicals.modules.fees.dto.FeesDtos.ConsultTypeInput;
import com.turontechnologies.tmedicals.modules.fees.dto.FeesDtos.ConsultTypeView;
import com.turontechnologies.tmedicals.modules.fees.dto.FeesDtos.FeesView;
import com.turontechnologies.tmedicals.modules.fees.dto.FeesDtos.LabTestInput;
import com.turontechnologies.tmedicals.modules.fees.dto.FeesDtos.LabTestView;
import com.turontechnologies.tmedicals.modules.fees.dto.FeesDtos.Registration;
import com.turontechnologies.tmedicals.modules.fees.entity.ConsultType;
import com.turontechnologies.tmedicals.modules.fees.entity.HospitalFees;
import com.turontechnologies.tmedicals.modules.fees.entity.LabTestDef;
import com.turontechnologies.tmedicals.modules.fees.repository.HospitalFeesRepository;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.Module;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Fees tab (contract §13.3). "Remove" archives, so old bills keep their names and prices; a price
 * change applies to new bills only, because bills copy the price when they are made.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class FeesSettingsService {

    private static final long MAX = 100_000_000L;

    private final HospitalFeesRepository fees;
    private final CurrentUser currentUser;
    private final AuditService audit;

    /* ---------- Reading ---------- */

    @Transactional(readOnly = true)
    public FeesView fees() {
        currentUser.requireAny("view fees", Module.SETTINGS, 1, Module.FINANCE, 1, Module.PATIENTS, 2,
                Module.CONSULTATION, 2);
        HospitalFees f = mine();
        return new FeesView(whole(f.getRegistration()), f.getConsultTypes().stream().map(ConsultTypeView::of).toList(),
                f.getLabTests().stream().filter(t -> !t.archived()).count());
    }

    @Transactional(readOnly = true)
    public PageResponse<LabTestView> labTests(String q, boolean archived, int page, int size) {
        currentUser.requireAny("view lab tests", Module.SETTINGS, 1, Module.FINANCE, 1, Module.CONSULTATION, 3,
                Module.LABORATORY, 1);
        String needle = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        List<LabTestView> all = mine().getLabTests().stream()
                .filter(t -> t.archived() == archived)
                .filter(t -> needle.isEmpty() || t.name().toLowerCase(Locale.ROOT).contains(needle)
                        || t.id().contains(needle))
                .sorted(Comparator.comparing(LabTestDef::name, String.CASE_INSENSITIVE_ORDER))
                .map(LabTestView::of)
                .toList();
        var pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100));
        int from = (int) Math.min(pageable.getOffset(), all.size());
        int to = Math.min(from + pageable.getPageSize(), all.size());
        return PageResponse.from(new PageImpl<>(all.subList(from, to), pageable, all.size()));
    }

    /* ---------- Registration ---------- */

    public Registration setRegistration(Long amount) {
        currentUser.require(Module.SETTINGS, 2, "edit fees");
        long next = money("amount", amount, "Enter a fee of at least ₦0.");
        HospitalFees f = mine();
        long before = whole(f.getRegistration());
        if (before != next) {
            f.setRegistration(BigDecimal.valueOf(next));
            audit.record(f.getId(), "Fees updated", "Fees", f.getId(),
                    List.of(new FieldChange("Registration fee", naira(before), naira(next))));
        }
        return new Registration(next);
    }

    /* ---------- Consultation types ---------- */

    public ConsultTypeView addConsultType(ConsultTypeInput in) {
        currentUser.require(Module.SETTINGS, 2, "edit fees");
        HospitalFees f = mine();
        String name = name(in == null ? null : in.name(), 80);
        long fee = money("fee", in.fee(), "Enter a fee of at least ₦0.");
        uniqueName(f.getConsultTypes().stream().map(ConsultType::name).toList(), name, null,
                "A consultation type called %s already exists.");
        String id = newId(name, f.getConsultTypes().stream().map(ConsultType::id).toList());
        ConsultType t = new ConsultType(id, name, BigDecimal.valueOf(fee), text(in.description(), 300), false);
        f.getConsultTypes().add(t);
        audit.record(f.getId(), "Consultation type added", "Consultation type", id,
                List.of(new FieldChange(name, null, naira(fee))));
        return ConsultTypeView.of(t);
    }

    public ConsultTypeView updateConsultType(String id, ConsultTypeInput in) {
        currentUser.require(Module.SETTINGS, 2, "edit fees");
        HospitalFees f = mine();
        int i = consultIndex(f, id);
        ConsultType t = f.getConsultTypes().get(i);
        String name = in.name() == null ? t.name() : name(in.name(), 80);
        long before = whole(t.fee());
        long fee = in.fee() == null ? before : money("fee", in.fee(), "Enter a fee of at least ₦0.");
        String description = in.description() == null ? t.description() : text(in.description(), 300);
        uniqueName(f.getConsultTypes().stream().map(ConsultType::name).toList(), name, t.name(),
                "A consultation type called %s already exists.");
        List<FieldChange> changes = new ArrayList<>();
        if (!name.equals(t.name())) changes.add(new FieldChange("Name", t.name(), name));
        if (fee != before) changes.add(new FieldChange("Fee", naira(before), naira(fee)));
        if (!Objects.equals(blank(description), blank(t.description())))
            changes.add(new FieldChange("Description", t.description(), description));
        if (changes.isEmpty()) return ConsultTypeView.of(t);
        ConsultType next = new ConsultType(t.id(), name, BigDecimal.valueOf(fee), description, t.archived());
        f.getConsultTypes().set(i, next);
        audit.record(f.getId(), "Consultation type updated", "Consultation type", id, changes);
        return ConsultTypeView.of(next);
    }

    public ConsultTypeView archiveConsultType(String id, ArchivedInput in) {
        currentUser.require(Module.SETTINGS, 2, "edit fees");
        boolean archived = archived(in);
        HospitalFees f = mine();
        int i = consultIndex(f, id);
        ConsultType t = f.getConsultTypes().get(i);
        if (t.archived() == archived) return ConsultTypeView.of(t);
        if (archived && f.getConsultTypes().stream().filter(x -> !x.archived()).count() <= 1)
            throw new ConflictException("Keep at least one active consultation type.");
        ConsultType next = new ConsultType(t.id(), t.name(), t.fee(), t.description(), archived);
        f.getConsultTypes().set(i, next);
        audit.record(f.getId(), archived ? "Consultation type archived" : "Consultation type restored",
                "Consultation type", id, List.of());
        return ConsultTypeView.of(next);
    }

    /* ---------- Lab tests ---------- */

    public LabTestView addLabTest(LabTestInput in) {
        currentUser.require(Module.SETTINGS, 2, "edit fees");
        HospitalFees f = mine();
        String name = name(in == null ? null : in.name(), 120);
        long price = money("price", in.price(), "Enter a price of at least ₦0.");
        uniqueName(f.getLabTests().stream().map(LabTestDef::name).toList(), name, null,
                "A lab test called %s already exists.");
        String id = newId(name, f.getLabTests().stream().map(LabTestDef::id).toList());
        LabTestDef t = new LabTestDef(id, name, BigDecimal.valueOf(price), text(in.unit(), 40), text(in.range(), 120),
                false);
        f.getLabTests().add(t);
        audit.record(f.getId(), "Lab test added", "Lab test", id, List.of(new FieldChange(name, null, naira(price))));
        return LabTestView.of(t);
    }

    public LabTestView updateLabTest(String id, LabTestInput in) {
        currentUser.require(Module.SETTINGS, 2, "edit fees");
        HospitalFees f = mine();
        int i = labIndex(f, id);
        LabTestDef t = f.getLabTests().get(i);
        String name = in.name() == null ? t.name() : name(in.name(), 120);
        long before = whole(t.price());
        long price = in.price() == null ? before : money("price", in.price(), "Enter a price of at least ₦0.");
        String unit = in.unit() == null ? t.unit() : text(in.unit(), 40);
        String range = in.range() == null ? t.range() : text(in.range(), 120);
        uniqueName(f.getLabTests().stream().map(LabTestDef::name).toList(), name, t.name(),
                "A lab test called %s already exists.");
        List<FieldChange> changes = new ArrayList<>();
        if (!name.equals(t.name())) changes.add(new FieldChange("Name", t.name(), name));
        if (price != before) changes.add(new FieldChange("Price", naira(before), naira(price)));
        if (!unit.equals(t.unit())) changes.add(new FieldChange("Unit", t.unit(), unit));
        if (!range.equals(t.range())) changes.add(new FieldChange("Range", t.range(), range));
        if (changes.isEmpty()) return LabTestView.of(t);
        LabTestDef next = new LabTestDef(t.id(), name, BigDecimal.valueOf(price), unit, range, t.archived());
        f.getLabTests().set(i, next);
        audit.record(f.getId(), "Lab test updated", "Lab test", id, changes);
        return LabTestView.of(next);
    }

    public LabTestView archiveLabTest(String id, ArchivedInput in) {
        currentUser.require(Module.SETTINGS, 2, "edit fees");
        boolean archived = archived(in);
        HospitalFees f = mine();
        int i = labIndex(f, id);
        LabTestDef t = f.getLabTests().get(i);
        if (t.archived() == archived) return LabTestView.of(t);
        LabTestDef next = new LabTestDef(t.id(), t.name(), t.price(), t.unit(), t.range(), archived);
        f.getLabTests().set(i, next);
        audit.record(f.getId(), archived ? "Lab test archived" : "Lab test restored", "Lab test", id, List.of());
        return LabTestView.of(next);
    }

    /* ---------- Helpers ---------- */

    private HospitalFees mine() {
        String id = currentUser.hospitalId();
        return fees.findById(id).orElseThrow(() -> new ResourceNotFoundException("Price list", id));
    }

    private static int consultIndex(HospitalFees f, String id) {
        return IntStream.range(0, f.getConsultTypes().size())
                .filter(i -> f.getConsultTypes().get(i).id().equals(id)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Consultation type", id));
    }

    private static int labIndex(HospitalFees f, String id) {
        return IntStream.range(0, f.getLabTests().size())
                .filter(i -> f.getLabTests().get(i).id().equals(id)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Lab test", id));
    }

    private static String name(String value, int max) {
        if (value == null || value.isBlank()) throw FieldErrorsException.of("name", "Enter a name.");
        String v = value.trim().replaceAll("\\s+", " ");
        if (v.length() > max) throw FieldErrorsException.of("name", "Use a shorter name.");
        return v;
    }

    private static long money(String field, Long value, String message) {
        if (value == null || value < 0) throw FieldErrorsException.of(field, message);
        if (value > MAX) throw FieldErrorsException.of(field, "Use an amount up to " + naira(MAX) + ".");
        return value;
    }

    private static String text(String value, int max) {
        String v = value == null ? "" : value.trim();
        if (v.length() > max) throw new com.turontechnologies.tmedicals.common.exception.BadRequestException(
                "Use at most " + max + " characters.");
        return v;
    }

    private static boolean archived(ArchivedInput in) {
        if (in == null || in.archived() == null) throw FieldErrorsException.of("archived", "Choose true or false.");
        return in.archived();
    }

    /** Names are unique whatever the case, archived ones included, so a restore can't clash. */
    private static void uniqueName(List<String> names, String name, String current, String message) {
        boolean taken = names.stream().filter(n -> current == null || !n.equals(current))
                .anyMatch(n -> n.equalsIgnoreCase(name));
        if (taken) throw new ConflictException(message.formatted(name));
    }

    /** A short lower-case code from the name, like the built-in ones ("general", "fbc"). */
    private static String newId(String name, List<String> taken) {
        String base = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (base.isEmpty()) base = "item";
        if (base.length() > 30) base = base.substring(0, 30);
        String id = base;
        for (int n = 2; taken.contains(id); n++) id = base + n;
        return id;
    }

    private static long whole(BigDecimal v) {
        return v.setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    private static String blank(String s) {
        return s == null ? "" : s;
    }
}
