package com.turontechnologies.tmedicals.modules.dashboard.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.turontechnologies.tmedicals.common.api.ActorRef;
import java.time.Instant;
import java.util.List;

/**
 * The hospital home screen (contract §4.1). Parts the caller's role can't see are left out: a missing
 * tile, a null {@code queue}. {@code attention}, {@code recentActivity} and {@code onDuty} are always there.
 */
public record DashboardResponse(
        String greetingName,
        String hospitalName,
        List<Tile> tiles,
        List<?> queue,
        List<Attention> attention,
        List<Activity> recentActivity,
        OnDuty onDuty) {

    /** {@code money} is only sent (as true) for amounts in naira. */
    public record Tile(String key, String label, long value, Boolean money, String sub, String href) {
        public static Tile count(String key, String label, long value, String sub, String href) {
            return new Tile(key, label, value, null, sub, href);
        }
    }

    public record Attention(String tone, String text, Link link) {}

    /** {@code type}: patient, consultation, pharmacyTask, labTask, bill, inventory, transactions, roster or staff. */
    public record Link(String type, String id) {
        public static Link to(String type) {
            return new Link(type, null);
        }
    }

    public record Activity(String id, Instant at, String action, String entity, String entityId, ActorRef by,
            PatientName patient) {}

    public record PatientName(String id, String name) {}

    public record OnDuty(int count, List<Band> bands) {}

    /** Only bands with someone on them, in the order Morning, Afternoon, Night. */
    public record Band(String band, String label, List<Person> people) {}

    public record Person(StaffBrief staff, String start, String end, String label) {}

    public record StaffBrief(String id, String name, String title,
            @JsonInclude(JsonInclude.Include.NON_EMPTY) String photo) {}
}
