package com.solace.quests.state;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MarkersTest {
    @Test
    void guildmasterAndGuardsStandOutFromOtherVillagers() {
        assertEquals("blue", npc("guildmaster"));
        assertEquals("red", npc("guard"));
        assertEquals("white", npc("cleric"));
        assertEquals("aqua", Markers.defaultColour("building", null));
    }

    private static String npc(String id) {
        return Markers.defaultColour("npc", new ResourceLocation("astralis", id));
    }
}
