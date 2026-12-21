package com.turontechnologies.tmedicals.modules.pharmacy.entity;

/**
 * {@code PrescriptionItem} in domain.ts. {@code qty} is what the doctor prescribed and never
 * changes; {@code billQty} is what the patient pays for (fewer if they already have some).
 */
public record PrescriptionItem(
        String drugId, String name, String dose, String freq, String duration, int qty, int billQty, int dispensed,
        Substitution sub) {

    public int left() {
        return billQty - dispensed;
    }

    public boolean subPending() {
        return sub != null && sub.pending();
    }

    public PrescriptionItem withBillQty(int billQty) {
        return new PrescriptionItem(drugId, name, dose, freq, duration, qty, billQty, dispensed, sub);
    }

    public PrescriptionItem withDispensed(int more) {
        return new PrescriptionItem(drugId, name, dose, freq, duration, qty, billQty, dispensed + more, sub);
    }

    public PrescriptionItem withSub(Substitution sub) {
        return new PrescriptionItem(drugId, name, dose, freq, duration, qty, billQty, dispensed, sub);
    }

    /** An approved substitution: the item now names the new drug. */
    public PrescriptionItem swappedTo(String drugId, String name, Substitution sub) {
        return new PrescriptionItem(drugId, name, dose, freq, duration, qty, billQty, dispensed, sub);
    }
}
