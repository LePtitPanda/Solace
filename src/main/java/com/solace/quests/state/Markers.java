package com.solace.quests.state;

import com.solace.quests.content.Dialogue.NpcBinding;
import com.solace.quests.content.Marker;
import com.solace.quests.content.Quest;
import com.solace.quests.content.Quest.Objective;
import com.solace.quests.content.Quest.Phase;
import com.solace.quests.network.QuestNetwork;
import com.solace.quests.network.Views.MarkerView;
import com.solace.quests.state.PlayerQuestData.QuestState;
import com.solace.quests.state.PlayerQuestData.Status;
import com.solace.world.gates.StructureGates;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Works out where a player's quest markers are and tells the client when the list changes.
 * Markers are plain data here; drawing them (Atlas waypoints, compass, beam) is the client's job.
 */
public final class Markers {
    private static final int LOCATE_RADIUS_CHUNKS = 64;
    private static final Map<UUID, List<MarkerView>> SENT = new HashMap<>();

    private Markers() {
    }

    public static void forget(UUID player) {
        SENT.remove(player);
    }

    /** Recomputes the player's markers and sends them if they differ from what the client has. */
    public static void sync(ServerCtx ctx) {
        List<MarkerView> markers = compute(ctx);
        if (!markers.equals(SENT.put(ctx.player.getUUID(), markers))) {
            QuestNetwork.markers(ctx.player, markers);
        }
    }

    private static List<MarkerView> compute(ServerCtx ctx) {
        List<MarkerView> out = new ArrayList<>();
        // One structure search per pass at most: locating can be slow, so never queue several.
        boolean[] mayLocate = {true};
        // Only tracked quests show markers.
        List<ResourceLocation> tracked = ctx.data().tracked;
        for (int slot = 0; slot < tracked.size(); slot++) {
            ResourceLocation id = tracked.get(slot);
            QuestState state = ctx.data().quests.get(id);
            Quest quest = ctx.content().quests.get(id);
            Phase phase = quest == null || state == null || state.status != Status.ACTIVE ? null : quest.phase(state.phase);
            if (phase == null) {
                continue;
            }
            int index = 0;
            for (Marker marker : quest.markers()) {
                add(out, ctx, id + "#" + index++, marker, quest.title(), phase, state, mayLocate);
            }
            for (Marker marker : phase.markers()) {
                add(out, ctx, id + "#" + phase.id() + "#" + index++, marker, quest.title(), phase, state, mayLocate);
            }
        }
        for (ResourceLocation id : ctx.data().markers) {
            Marker marker = ctx.content().markers.get(id);
            if (marker != null) {
                add(out, ctx, id.toString(), marker, Component.literal(id.getPath()), null, null, mayLocate);
            }
        }
        return out;
    }

    private static void add(List<MarkerView> out, ServerCtx ctx, String key, Marker marker, Component fallbackLabel,
                            Phase phase, QuestState state, boolean[] mayLocate) {
        if (marker.ref() != null) {
            marker = ctx.content().markers.get(marker.ref());
            if (marker == null) {
                return;
            }
        }
        Component label = marker.label() != null ? marker.label() : fallbackLabel;
        int before = out.size();
        addKind(out, ctx, key, marker, label, phase, state, mayLocate);
        // The author's own colour wins; the default "gold" becomes the colour of the marker's kind.
        String colour = "gold".equals(marker.color()) ? defaultColour(marker.kind(), marker.npc()) : marker.color();
        for (int i = before; i < out.size(); i++) {
            MarkerView view = out.get(i);
            out.set(i, new MarkerView(view.id(), view.dimension(), view.x(), view.y(), view.z(), view.label(), colour,
                    view.kind(), view.beam()));
        }
    }

    /** Waypoint colour per marker kind. Among people, the Guildmaster and the guards stand out from the rest. */
    static String defaultColour(String kind, ResourceLocation npc) {
        return switch (kind) {
            case "npc" -> switch (npc.getPath()) {
                case "guildmaster" -> "blue";
                case "guard" -> "red";
                default -> "white";
            };
            case "building" -> "aqua";
            case "structure" -> "purple";
            case "position", "objective" -> "green";
            case "entity" -> "red";
            default -> "gold";
        };
    }

    private static void addKind(List<MarkerView> out, ServerCtx ctx, String key, Marker marker, Component label,
                                Phase phase, QuestState state, boolean[] mayLocate) {
        ServerPlayer player = ctx.player;
        switch (marker.kind()) {
            case "position" -> out.add(new MarkerView(key, marker.dimension().toString(), marker.x(), marker.y(),
                    marker.z(), label, marker.color(), marker.kind(), marker.beam()));
            case "objective" -> {
                // Follows a reach_location objective and disappears once it is done.
                Objective objective = phase == null ? null : phase.objective(marker.objective());
                if (objective != null && objective.type().equals("solace:reach_location")
                        && state.progress.getOrDefault(objective.id(), 0) < objective.count()) {
                    out.add(new MarkerView(key, objective.ref().toString(), objective.x(), objective.y(),
                            objective.z(), label, marker.color(), marker.kind(), marker.beam()));
                }
            }
            case "structure" -> {
                String cacheKey = "structure:" + marker.structure() + "@" + ctx.dimension();
                String cached = ctx.data().positions.get(cacheKey);
                // "none" remembers the gate version it was searched under: a gate change makes it searchable again.
                if (cached != null && cached.startsWith("none") && !cached.equals("none " + StructureGates.version())) {
                    cached = null;
                }
                if (cached == null && mayLocate[0]) {
                    mayLocate[0] = false;
                    BlockPos found = StructureGates.find(player.serverLevel(), marker.structure().toString(),
                            player.blockPosition(), LOCATE_RADIUS_CHUNKS, false);
                    cached = found == null ? "none " + StructureGates.version()
                            : ctx.dimension() + " " + found.getX() + " 0 " + found.getZ();
                    ctx.data().positions.put(cacheKey, cached);
                    ctx.changed();
                }
                if (cached != null && !cached.startsWith("none")) {
                    String[] parts = cached.split(" ");
                    out.add(new MarkerView(key, parts[0], Integer.parseInt(parts[1]), MarkerView.NO_Y,
                            Integer.parseInt(parts[3]), label, marker.color(), marker.kind(), marker.beam()));
                }
            }
            case "building" -> {
                // A building of the home village, found once and remembered.
                String cacheKey = "building:" + marker.building();
                String cached = ctx.data().positions.get(cacheKey);
                if (cached == null && mayLocate[0]) {
                    mayLocate[0] = false;
                    net.minecraft.server.level.ServerLevel overworld = player.server.overworld();
                    BlockPos home = com.solace.world.HomeVillage.homeVillage(overworld);
                    var box = home == null ? null : com.solace.world.VillageBuildingLocator.find(overworld, home, marker.building());
                    if (box != null) {
                        BlockPos c = box.getCenter();
                        cached = "minecraft:overworld " + c.getX() + " " + c.getY() + " " + c.getZ();
                        ctx.data().positions.put(cacheKey, cached);
                        ctx.changed();
                    }
                }
                if (cached != null) {
                    String[] parts = cached.split(" ");
                    out.add(new MarkerView(key, parts[0], Integer.parseInt(parts[1]), Integer.parseInt(parts[2]),
                            Integer.parseInt(parts[3]), label, marker.color(), marker.kind(), marker.beam()));
                }
            }
            case "npc" -> {
                NpcBinding binding = ctx.content().npcs.get(marker.npc());
                if (binding == null) {
                    return;
                }
                // A bound first_met NPC is followed wherever it is loaded (it may wander out of the area);
                // otherwise the nearest loaded match, otherwise where it was last seen or talked to.
                // An unbound first_met binding (its NPC died) shows no stale spot: only a new candidate.
                com.solace.quests.npc.NpcRegistry registry = com.solace.quests.npc.NpcRegistry.get(player.server);
                boolean bound = binding.firstMet() && registry.bound(binding.id()) != null;
                Entity nearest = bound ? registry.entity(player.server, binding.id()) : null;
                if (nearest != null) {
                    registry.seen(binding.id().toString(), nearest);
                } else {
                    nearest = com.solace.quests.npc.NpcRegistry.nearest(ctx, binding, binding.firstMet() && !bound ? 128 : 64);
                }
                if (nearest != null) {
                    out.add(new MarkerView(key, nearest.level().dimension().location().toString(), nearest.getBlockX(),
                            nearest.getBlockY(), nearest.getBlockZ(), label, marker.color(), marker.kind(), marker.beam()));
                } else if (!binding.firstMet() || bound) {
                    String seen = bound ? registry.lastSeen(binding.id()) : null;
                    seen = seen != null ? seen : ctx.data().positions.get("npc:" + marker.npc());
                    if (seen != null) {
                        String[] parts = seen.split(" ");
                        out.add(new MarkerView(key, parts[0], Integer.parseInt(parts[1]), Integer.parseInt(parts[2]),
                                Integer.parseInt(parts[3]), label, marker.color(), marker.kind(), marker.beam()));
                    }
                }
            }
            case "entity" -> {
                // Where an entity with the tag was first found (nearest loaded one); the spot stays put after that.
                String cacheKey = "tag:" + marker.tag();
                String seen = ctx.data().positions.get(cacheKey);
                if (seen == null) {
                    Entity found = null;
                    for (Entity e : player.serverLevel().getEntitiesOfClass(Entity.class, player.getBoundingBox().inflate(ENTITY_RADIUS),
                            e -> e.isAlive() && e.getTags().contains(marker.tag()))) {
                        if (found == null || e.distanceToSqr(player) < found.distanceToSqr(player)) {
                            found = e;
                        }
                    }
                    if (found != null) {
                        seen = ctx.dimension() + " " + found.getBlockX() + " " + found.getBlockY() + " " + found.getBlockZ();
                        ctx.data().positions.put(cacheKey, seen);
                        ctx.changed();
                    }
                }
                if (seen != null) {
                    String[] parts = seen.split(" ");
                    out.add(new MarkerView(key, parts[0], Integer.parseInt(parts[1]), Integer.parseInt(parts[2]),
                            Integer.parseInt(parts[3]), label, marker.color(), marker.kind(), marker.beam()));
                }
            }
            default -> {
            }
        }
    }

    private static final double ENTITY_RADIUS = 192;
}
