package com.turontechnologies.tmedicals.common.id;

import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Issues human-readable ids from the database, so two servers can never hand out the same one. */
@Component
@RequiredArgsConstructor
public class IdGenerator {

    private final JdbcTemplate jdbc;

    /** Next id from a global sequence, e.g. {@code AU-000001}. */
    public String next(IdSequence sequence) {
        // The name comes from an enum, never from input. A sequence name can't be a bind parameter.
        Long value = jdbc.queryForObject("SELECT NEXT VALUE FOR " + sequence.dbName(), Long.class);
        return format(sequence.prefix(), value, sequence.width());
    }

    /** Next staff id for a hospital, e.g. {@code HSH-ST001}. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String nextStaffId(String hospitalId, String hospitalCode) {
        return hospitalCode + "-ST" + pad(increment("S-" + hospitalId), 3);
    }

    /** Next patient id for a hospital, e.g. {@code HSH-000042}. Numbers have no gaps. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String nextPatientId(String hospitalId, String hospitalCode) {
        return hospitalCode + "-" + pad(increment("P-" + hospitalId), 6);
    }

    /** Holds a row lock until the surrounding transaction ends, so numbers have no gaps. */
    private long increment(String counter) {
        if (bump(counter) == 0) {
            try {
                jdbc.update("INSERT INTO id_counter (name, seq_value) VALUES (?, 1)", counter);
                return 1;
            } catch (DuplicateKeyException raced) {
                bump(counter);
            }
        }
        Long value = jdbc.queryForObject("SELECT seq_value FROM id_counter WHERE name = ?", Long.class, counter);
        return value == null ? 0 : value;
    }

    private int bump(String counter) {
        return jdbc.update("UPDATE id_counter SET seq_value = seq_value + 1 WHERE name = ?", counter);
    }

    private static String format(String prefix, Long value, int width) {
        return prefix + "-" + pad(value, width);
    }

    private static String pad(long value, int width) {
        return String.format(Locale.ROOT, "%0" + width + "d", value);
    }
}
