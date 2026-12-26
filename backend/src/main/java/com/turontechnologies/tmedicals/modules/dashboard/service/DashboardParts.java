package com.turontechnologies.tmedicals.modules.dashboard.service;

import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse.Attention;
import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse.Link;
import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse.OnDuty;
import com.turontechnologies.tmedicals.modules.dashboard.dto.DashboardResponse.Tile;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** What the sources add, put in the prototype's order whatever order the sources run in. */
public final class DashboardParts {

    /** Tile order on screen. */
    public enum TileSlot { REGISTERED, QUEUE, SEEN, DISPENSE, LAB, COLLECTED }

    /** "Needs your attention" order on screen. */
    public enum AttentionSlot { SUBSTITUTION, RESULTS, STOCK, REFUND, UNPAID }

    private final Map<TileSlot, Tile> tiles = new EnumMap<>(TileSlot.class);
    private final List<Map.Entry<AttentionSlot, Attention>> attention = new ArrayList<>();
    private List<?> queue;
    private OnDuty onDuty;

    public void tile(TileSlot slot, Tile tile) {
        tiles.put(slot, tile);
    }

    public void attention(AttentionSlot slot, String tone, String text, Link link) {
        attention.add(Map.entry(slot, new Attention(tone, text, link)));
    }

    public void queue(List<?> rows) {
        this.queue = rows;
    }

    public void onDuty(OnDuty onDuty) {
        this.onDuty = onDuty;
    }

    List<Tile> tiles() {
        return List.copyOf(tiles.values());
    }

    List<Attention> attention(int max) {
        return attention.stream().sorted(Comparator.comparing(Map.Entry::getKey)).limit(max)
                .map(Map.Entry::getValue).toList();
    }

    List<?> queue() {
        return queue;
    }

    OnDuty onDuty() {
        return onDuty == null ? new OnDuty(0, List.of()) : onDuty;
    }

    /** "1 payment", "3 payments"; with {@code many} for irregular words. */
    public static String plural(long n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }

    public static String plural(long n, String one) {
        return plural(n, one, one + "s");
    }
}
