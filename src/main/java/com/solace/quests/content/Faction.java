package com.solace.quests.content;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * {@code gossip}: one stored world-wide standing that also moves with first-hand vanilla villager gossip.
 * {@code defendersAttackAt}: a rank id (or null); village defenders attack players at this rank or below.
 * {@code golemsAttackAt}: the same for golems (iron, clay); defaults to {@code defendersAttackAt}.
 * {@code defenderKillStanding}: standing after being killed by a defender (null = start of the rank above).
 */
public record Faction(ResourceLocation id, Component name, int color, String icon, int def, int min, int max,
                      List<Rank> ranks, List<Relation> relations, boolean gossip, int radius,
                      String defendersAttackAt, String golemsAttackAt, Integer defenderKillStanding) {
    /** Applies from {@code at} upward; ranks are sorted by {@code at}. */
    public record Rank(String id, Component name, int at) {
    }

    public record Relation(ResourceLocation faction, double factor) {
    }

    /** Index into {@link #ranks} for a standing value. */
    public int rankIndex(int value) {
        int index = 0;
        for (int i = 0; i < ranks.size(); i++) {
            if (value >= ranks.get(i).at()) {
                index = i;
            }
        }
        return index;
    }

    public int rankIndex(String rankId) {
        for (int i = 0; i < ranks.size(); i++) {
            if (ranks.get(i).id().equals(rankId)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * What a rank objective shows as "standing / needed", or null when the rank needs no positive standing.
     * A finished objective stays full, and an unfinished one never looks full.
     */
    public int[] rankProgress(String rankId, int standing, boolean done) {
        int index = rankIndex(rankId);
        int needed = index < 0 ? 0 : ranks.get(index).at();
        return needed <= 1 ? null : new int[]{done ? needed : Math.min(standing, needed - 1), needed};
    }

    /** The lowest standing defenders leave alone: the start of the rank above {@code defendersAttackAt}. */
    public int defendersSafeFrom() {
        return safeFrom(defendersAttackAt);
    }

    /** The same for golems (iron and clay), from {@code golemsAttackAt}. */
    public int golemsSafeFrom() {
        return safeFrom(golemsAttackAt);
    }

    /** Standing a player killed by any defender is raised to (if below); defaults to {@link #defendersSafeFrom}. */
    public int killStanding() {
        return defenderKillStanding != null ? defenderKillStanding : defendersSafeFrom();
    }

    private int safeFrom(String rank) {
        int index = rankIndex(rank);
        return index + 1 < ranks.size() ? ranks.get(index + 1).at() : max + 1;
    }
}
