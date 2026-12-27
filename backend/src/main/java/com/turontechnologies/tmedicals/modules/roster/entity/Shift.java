package com.turontechnologies.tmedicals.modules.roster.entity;

import com.turontechnologies.tmedicals.common.entity.StringIdEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** One person's shift on one day. An end at or before the start ends the next day. */
@Entity
@Table(name = "roster_shift")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Shift extends StringIdEntity {

    @Column(name = "hospital_id", nullable = false, updatable = false)
    private String hospitalId;

    @Column(name = "staff_id", nullable = false, updatable = false)
    private String staffId;

    @Column(name = "shift_date", nullable = false, updatable = false)
    private LocalDate day;

    @Column(name = "start_time", nullable = false, length = 5)
    private String start;

    @Column(name = "end_time", nullable = false, length = 5)
    private String end;

    public Shift(String id, String hospitalId, String staffId, LocalDate day, String start, String end) {
        setId(id);
        this.hospitalId = hospitalId;
        this.staffId = staffId;
        this.day = day;
        set(start, end);
    }

    public void set(String start, String end) {
        this.start = start;
        this.end = end;
    }

    public ShiftTimes times() {
        return ShiftTimes.of(start, end);
    }
}
