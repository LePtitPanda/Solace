package com.solace.world;

import java.util.HashMap;
import java.util.Map;

/**
 * One player's recent openings of village containers, in server ticks. {@code K} is the container.
 * The first opening that is seen only warns. After an opening, the container stays free until
 * {@link #GRACE} ticks after it was closed. Kept in memory: leaving the game forgets it.
 */
final class ChestVisits<K> {
    enum Result { FREE, WARN, CRIME }

    /** 10 seconds. */
    static final int GRACE = 200;
    /** Clicks closer together than this after a warning are the same click (a held button or a double click). */
    static final int SAME_CLICK = 10;

    private final Map<K, Integer> freeUntil = new HashMap<>();
    private final Map<K, Integer> warned = new HashMap<>();
    private K clicked;
    private int clickedAt;
    private K open;

    Result click(K container, boolean seen, int now) {
        if (now > freeUntil.getOrDefault(container, Integer.MIN_VALUE) && seen) {
            Integer last = warned.get(container);
            if (last == null || now - last < SAME_CLICK) {
                warned.put(container, now);
                return Result.WARN;
            }
            allow(container, now);
            return Result.CRIME;
        }
        allow(container, now);
        return Result.FREE;
    }

    private void allow(K container, int now) {
        freeUntil.put(container, now + GRACE);
        clicked = container;
        clickedAt = now;
    }

    /** A menu opened: the clicked container's, if it was clicked in this tick. */
    void opened(int now) {
        open = clicked != null && clickedAt == now ? clicked : null;
    }

    void closed(int now) {
        if (open != null) freeUntil.put(open, now + GRACE);
        open = null;
    }
}
