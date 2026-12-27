package com.turontechnologies.tmedicals.common.id;

/** Global id sequences. Each one is created in a Flyway migration. */
public enum IdSequence {
    HOSPITAL("seq_hospital", "H", 3),
    SUPER_ADMIN("seq_super_admin", "SA", 3),
    AUDIT("seq_audit", "AU", 6),
    EMAIL("seq_email", "EM", 6),
    BILL("seq_bill", "BL", 5),
    TRANSACTION("seq_transaction", "TX", 5),
    CONSULTATION("seq_consultation", "CN", 5),
    DRUG("seq_drug", "DR", 5),
    PHARMACY_TASK("seq_pharmacy_task", "RX", 5),
    LAB_TASK("seq_lab_task", "LB", 5),
    LAB_FILE("seq_lab_file", "LF", 6),
    NOTIFICATION("seq_notification", "NT", 6),
    SHIFT("seq_shift", "SF", 7),
    ROLE("seq_role", "RL", 3),
    PLATFORM_ROLE("seq_platform_role", "PR", 2);

    private final String dbName;
    private final String prefix;
    private final int width;

    IdSequence(String dbName, String prefix, int width) {
        this.dbName = dbName;
        this.prefix = prefix;
        this.width = width;
    }

    public String dbName() {
        return dbName;
    }

    public String prefix() {
        return prefix;
    }

    public int width() {
        return width;
    }
}
