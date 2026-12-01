package com.solace.compat;

import com.solace.quests.api.QuestApi;
import net.minecraft.server.level.ServerPlayer;

/**
 * Ways back to the villagers' trust after crimes, so a player is never stuck below the Order Board: each order or
 * sale earns a little standing (up to Accepted), and standing drifts up each day on its own (up to Neutral).
 */
public final class VillagerStanding {
    private static final String FACTION = "astralis:villagers";
    private static final int PER_ORDER = 2;
    private static final int CAP = 30; // Accepted

    private static final int PER_DAY = 10;
    private static final int DRIFT_CAP = -59; // Neutral
    private static final String DAY_VAR = "standing.day";

    private VillagerStanding() {
    }

    /** Called about once a second per player: one drift step per new in-game day. */
    public static void daily(ServerPlayer player) {
        int day = (int) (player.level().getDayTime() / 24000L) + 1; // + 1: 0 means "never seen"
        int last = QuestApi.getVariable(player, DAY_VAR);
        if (day == last) {
            return;
        }
        QuestApi.setVariable(player, DAY_VAR, day);
        int now = QuestApi.getReputation(player, FACTION);
        if (last != 0 && day > last && now < DRIFT_CAP) {
            QuestApi.addReputation(player, FACTION, Math.min(PER_DAY * (day - last), DRIFT_CAP - now));
        }
    }

    public static void award(ServerPlayer player) {
        int now = QuestApi.getReputation(player, FACTION);
        if (now < CAP) {
            QuestApi.addReputation(player, FACTION, Math.min(PER_ORDER, CAP - now));
        }
    }
}
