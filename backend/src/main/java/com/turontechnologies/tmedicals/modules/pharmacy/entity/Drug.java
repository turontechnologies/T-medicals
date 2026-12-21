package com.turontechnologies.tmedicals.modules.pharmacy.entity;

import com.turontechnologies.tmedicals.common.entity.StringIdEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** {@code Drug} in domain.ts: a stocked item and its price. Stock only moves by restock or dispensing. */
@Entity
@Table(name = "drug")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Drug extends StringIdEntity {

    @Column(name = "hospital_id", nullable = false, updatable = false)
    private String hospitalId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String category;

    @Column(nullable = false)
    private String unit;

    @Column(nullable = false)
    private long price;

    @Column(nullable = false)
    private int qty;

    @Column(nullable = false)
    private int reorder;

    @Column(nullable = false)
    private LocalDate expiry;

    public Drug(
            String id, String hospitalId, String name, String category, String unit, long price, int qty, int reorder,
            LocalDate expiry) {
        setId(id);
        this.hospitalId = hospitalId;
        this.qty = qty;
        update(name, category, unit, price, reorder, expiry);
    }

    public void update(String name, String category, String unit, long price, int reorder, LocalDate expiry) {
        this.name = name;
        this.category = category;
        this.unit = unit;
        this.price = price;
        this.reorder = reorder;
        this.expiry = expiry;
    }

    public void receive(int qty, LocalDate expiry) {
        this.qty += qty;
        this.expiry = expiry;
    }

    /** The caller has checked there is enough. */
    public void take(int qty) {
        if (qty > this.qty) throw new IllegalStateException("Not enough stock");
        this.qty -= qty;
    }

    public boolean low() {
        return qty <= reorder;
    }

    public StockStatus stockStatus(LocalDate today) {
        return StockStatus.of(qty, reorder, expiry, today);
    }
}
