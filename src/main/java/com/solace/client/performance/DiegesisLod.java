package com.solace.client.performance;

/** Render-thread state shared by the diegesis station mixins: whether the station being drawn is far away. */
public final class DiegesisLod {
    /** Set per station while SceneRenderer draws stations, false outside that loop. */
    public static boolean far;
    /** Surface point count from the last LiquidRenderer.surfacePoints call (the same render call reads it). */
    public static int cuts;

    private DiegesisLod() {
    }
}
