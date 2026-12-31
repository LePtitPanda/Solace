package com.solace.client.quests;

import com.solace.quests.network.Views.MarkerView;
import dev.tysontheember.embersatlas.api.AtlasClientApi;
import dev.tysontheember.embersatlas.client.AtlasClient;
import dev.tysontheember.embersatlas.client.MinimapRenderer;
import dev.tysontheember.embersatlas.marker.Marker;
import dev.tysontheember.embersatlas.marker.MarkerImport;
import net.minecraft.ChatFormatting;

import java.lang.reflect.Field;
import java.util.List;

/**
 * Quest markers as Ember's Atlas waypoints in a group of their own, so the player's waypoints are not touched.
 * Atlas saves them, so every update replaces the whole group. Only loaded when Atlas is installed.
 */
final class AtlasMarkerCompat {
    private static final String GROUP = "Solace Quests";
    // Atlas has no API for where its minimap is. BOUNDS is what it last drew, info text included: left, top, right, bottom.
    private static Field bounds;
    private static Field placed;

    private AtlasMarkerCompat() {
    }

    /**
     * Where the shown minimap is, in GUI units: {gap between its right edge and the window's, its bottom},
     * or null when no minimap is shown or there is no room under it.
     */
    static int[] minimapAnchor(int screenWidth, int screenHeight) throws ReflectiveOperationException {
        if (bounds == null) {
            placed = MinimapRenderer.class.getDeclaredField("placed");
            placed.setAccessible(true);
            Field field = MinimapRenderer.class.getDeclaredField("BOUNDS");
            field.setAccessible(true);
            bounds = field;
        }
        int[] box = (int[]) bounds.get(null);
        return !placed.getBoolean(null) || box[3] > screenHeight / 2 ? null : new int[] {screenWidth - box[2], box[3]};
    }

    static void update(List<MarkerView> markers) {
        if (!AtlasClientApi.available()) {
            return;
        }
        AtlasClientApi.clearGroup(GROUP);
        for (MarkerView view : markers) {
            // What AtlasClientApi.addWaypoint does, plus the icon it has no parameter for.
            Marker marker = new Marker();
            marker.group = GROUP;
            marker.color = color(view.color());
            marker.icon = icon(view.kind());
            marker.dimension = view.dimension();
            marker.x = view.x();
            marker.y = view.y() == MarkerView.NO_Y ? 64 : view.y();
            marker.z = view.z();
            marker.name = view.label().getString();
            marker.tracked = true;
            marker.repair();
            MarkerImport.merge(AtlasClient.markers(), List.of(marker));
        }
    }

    /** Atlas names the structures it discovers after their id ("Village Plains"). Bellhaven is the only village. */
    static void nameVillage() {
        if (!AtlasClientApi.available()) {
            return;
        }
        for (Marker marker : AtlasClient.markers().all()) {
            if (marker.source == Marker.Source.STRUCTURE && marker.name.startsWith("Village ")) {
                marker.name = "Bellhaven";
                marker.icon = "embersatlas:home";
                marker.color = 0xFFFFFFFF;
                AtlasClient.markers().changed();
            }
        }
    }

    private static String icon(String kind) {
        return "embersatlas:" + switch (kind) {
            case "npc" -> "villager";
            case "building" -> "house";
            case "structure" -> "flag";
            case "objective" -> "goal";
            case "entity" -> "eye";
            default -> "pin";
        };
    }

    private static int color(String name) {
        if (name.equals("blue")) {
            return 0xFF4D94FF; // Chat blue is too dark on the map.
        }
        ChatFormatting format = ChatFormatting.getByName(name.equals("purple") ? "light_purple" : name);
        return 0xFF000000 | (format == null || !format.isColor() ? ChatFormatting.GOLD : format).getColor();
    }
}
