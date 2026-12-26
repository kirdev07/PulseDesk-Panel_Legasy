package com.kirdev.pulsedeckpanel.legacy;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

final class LegacyAlertMonitor {
    static final long HOLD_MILLIS = 10_000;
    private static final double HYSTERESIS = 5;

    private final Map<String, Long> since = new HashMap<>();
    private final Set<String> active = new HashSet<>();

    Status update(String key, double value, int limit, boolean over, boolean enabled, long now) {
        boolean known = value >= 0 && !Double.isNaN(value) && !Double.isInfinite(value);
        boolean bad = enabled && known && (over ? value >= limit : value <= limit);
        boolean fine = !known || (over ? value < limit - HYSTERESIS : value > limit + HYSTERESIS);
        boolean wasActive = active.contains(key);

        if (!bad) since.remove(key);
        else if (!since.containsKey(key)) since.put(key, now);

        if (wasActive && (fine || !enabled)) active.remove(key);
        boolean newlyActive = !active.contains(key) && bad
                && now - since.get(key) >= HOLD_MILLIS;
        if (newlyActive) active.add(key);
        return new Status(active.contains(key), newlyActive);
    }

    void reset() {
        since.clear();
        active.clear();
    }

    static final class Status {
        final boolean active;
        final boolean newlyActive;

        Status(boolean active, boolean newlyActive) {
            this.active = active;
            this.newlyActive = newlyActive;
        }
    }
}
