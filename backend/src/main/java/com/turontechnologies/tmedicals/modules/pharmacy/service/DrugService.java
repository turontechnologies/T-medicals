package com.turontechnologies.tmedicals.modules.pharmacy.service;

import com.turontechnologies.tmedicals.common.api.FieldChange;
import com.turontechnologies.tmedicals.common.api.PageResponse;
import com.turontechnologies.tmedicals.common.exception.ConflictException;
import com.turontechnologies.tmedicals.common.exception.ResourceNotFoundException;
import com.turontechnologies.tmedicals.common.id.IdGenerator;
import com.turontechnologies.tmedicals.common.id.IdSequence;
import com.turontechnologies.tmedicals.common.persistence.Specs;
import com.turontechnologies.tmedicals.common.time.HospitalCalendar;
import com.turontechnologies.tmedicals.modules.audit.service.AuditService;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.DrugInput;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.DrugResponse;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.DrugSummary;
import com.turontechnologies.tmedicals.modules.pharmacy.dto.RestockInput;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.Drug;
import com.turontechnologies.tmedicals.modules.pharmacy.entity.StockStatus;
import com.turontechnologies.tmedicals.modules.pharmacy.repository.DrugRepository;
import com.turontechnologies.tmedicals.modules.pharmacy.repository.DrugSpecs;
import com.turontechnologies.tmedicals.security.AuthenticatedUser;
import com.turontechnologies.tmedicals.security.CurrentUser;
import com.turontechnologies.tmedicals.security.Module;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The drug list and its stock (contract §7.9–7.12). */
@Service
@RequiredArgsConstructor
@Transactional
public class DrugService {

    private static final String ENTITY = "Drug";
    private static final Sort BY_NAME = Sort.by(Sort.Order.asc("name"), Sort.Order.asc("id"));

    private final DrugRepository drugs;
    private final IdGenerator ids;
    private final AuditService audit;
    private final CurrentUser currentUser;
    private final HospitalCalendar calendar;

    /** Pharmacy staff, and doctors choosing drugs for a prescription. */
    @Transactional(readOnly = true)
    public PageResponse<DrugResponse> list(
            String q, String category, StockStatus stock, boolean inStockOnly, int page, int size) {
        requireView();
        LocalDate today = calendar.today();
        var spec = Specs.all(DrugSpecs.inHospital(currentUser.hospitalId()), DrugSpecs.named(q),
                DrugSpecs.category(category), DrugSpecs.stock(stock, today),
                inStockOnly ? DrugSpecs.available(today) : null);
        var result = drugs.findAll(spec, PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100), BY_NAME));
        return PageResponse.from(result.map(d -> DrugResponse.from(d, today)));
    }

    @Transactional(readOnly = true)
    public DrugSummary summary() {
        currentUser.require(Module.PHARMACY, 1, "view the drug list");
        String hospitalId = currentUser.hospitalId();
        LocalDate today = calendar.today();
        var mine = DrugSpecs.inHospital(hospitalId);
        return new DrugSummary(
                drugs.count(mine),
                drugs.count(Specs.all(mine, DrugSpecs.stock(StockStatus.LOW_STOCK, today))),
                drugs.count(Specs.all(mine, DrugSpecs.stock(StockStatus.OUT_OF_STOCK, today))),
                drugs.count(Specs.all(mine, DrugSpecs.stock(StockStatus.EXPIRING_SOON, today))),
                drugs.count(Specs.all(mine, DrugSpecs.stock(StockStatus.EXPIRED, today))),
                drugs.stockValue(hospitalId, today),
                drugs.categories(hospitalId));
    }

    @Transactional(readOnly = true)
    public DrugResponse get(String id) {
        requireView();
        return DrugResponse.from(find(currentUser.hospitalId(), id), calendar.today());
    }

    public DrugResponse create(DrugInput in) {
        currentUser.require(Module.PHARMACY, 3, "manage stock and prices");
        String hospitalId = currentUser.hospitalId();
        String name = in.name().trim();
        if (drugs.nameTaken(hospitalId, name, "")) throw taken(name);
        Drug d = drugs.save(new Drug(ids.next(IdSequence.DRUG), hospitalId, name, in.category().trim(),
                in.unit().trim(), in.price(), in.qty() == null ? 0 : in.qty(), in.reorder(), in.expiry()));
        audit.record(hospitalId, "Drug added", ENTITY, d.getId(), List.of(new FieldChange("Stock", null, d.getQty())));
        return DrugResponse.from(d, calendar.today());
    }

    /** Edits everything but the stock, which only moves by restock or dispensing. */
    public DrugResponse update(String id, DrugInput in) {
        currentUser.require(Module.PHARMACY, 3, "manage stock and prices");
        String hospitalId = currentUser.hospitalId();
        Drug d = find(hospitalId, id);
        String name = in.name().trim();
        if (drugs.nameTaken(hospitalId, name, d.getId())) throw taken(name);
        List<FieldChange> changes = new ArrayList<>();
        diff(changes, "Name", d.getName(), name);
        diff(changes, "Category", d.getCategory(), in.category().trim());
        diff(changes, "Unit", d.getUnit(), in.unit().trim());
        diff(changes, "Price", d.getPrice(), in.price());
        diff(changes, "Reorder level", d.getReorder(), in.reorder());
        diff(changes, "Expiry", d.getExpiry(), in.expiry());
        d.update(name, in.category().trim(), in.unit().trim(), in.price(), in.reorder(), in.expiry());
        if (!changes.isEmpty()) audit.record(hospitalId, "Drug updated", ENTITY, d.getId(), changes);
        return DrugResponse.from(d, calendar.today());
    }

    /** The receive-stock dialog (story PH-03). The new batch's expiry becomes the drug's. */
    public DrugResponse restock(String id, RestockInput in) {
        currentUser.require(Module.PHARMACY, 3, "update stock");
        String hospitalId = currentUser.hospitalId();
        Drug d = drugs.lock(hospitalId, List.of(id)).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(ENTITY, id));
        int before = d.getQty();
        d.receive(in.qty(), in.expiry());
        List<FieldChange> changes = new ArrayList<>(List.of(new FieldChange("Quantity", before, d.getQty())));
        if (in.batch() != null && !in.batch().isBlank()) changes.add(new FieldChange("Batch", null, in.batch().trim()));
        changes.add(new FieldChange("Expiry", null, in.expiry()));
        audit.record(hospitalId, "Stock received", ENTITY, d.getId(), changes);
        return DrugResponse.from(d, calendar.today());
    }

    /* ---------- For prescriptions and dispensing ---------- */

    Drug find(String hospitalId, String id) {
        return drugs.findByIdAndHospitalId(id, hospitalId).orElseThrow(() -> new ResourceNotFoundException(ENTITY, id));
    }

    private void requireView() {
        AuthenticatedUser me = currentUser.get();
        if (me.level(Module.PHARMACY.label()) < 1 && me.level(Module.CONSULTATION.label()) < 3) {
            currentUser.require(Module.PHARMACY, 1, "view the drug list");
        }
    }

    private static ConflictException taken(String name) {
        return new ConflictException("A drug called %s already exists.".formatted(name));
    }

    private static void diff(List<FieldChange> changes, String field, Object before, Object after) {
        if (!Objects.equals(before, after)) changes.add(new FieldChange(field, before, after));
    }
}
