package com.solace.world;

import com.solace.world.ChestVisits.Result;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChestVisitsTest {
    private final ChestVisits<String> visits = new ChestVisits<>();

    @Test
    void firstSeenOpeningOnlyWarnsEvenWithTheButtonHeld() {
        for (int tick = 100; tick <= 160; tick += 4) assertEquals(Result.WARN, visits.click("a", true, tick));
        assertEquals(Result.CRIME, visits.click("a", true, 160 + ChestVisits.SAME_CLICK));
        assertEquals(Result.WARN, visits.click("b", true, 200), "every container warns once");
    }

    @Test
    void reopeningIsFreeUntilTenSecondsAfterClosing() {
        visits.click("a", true, 0);
        assertEquals(Result.CRIME, visits.click("a", true, 20));
        visits.opened(20);
        visits.closed(1000);
        assertEquals(Result.FREE, visits.click("a", true, 1000 + ChestVisits.GRACE));
        visits.opened(1200);
        visits.closed(1210);
        assertEquals(Result.CRIME, visits.click("a", true, 1211 + ChestVisits.GRACE));
    }

    @Test
    void unseenOpeningIsFreeAndAlsoStartsTheGrace() {
        assertEquals(Result.FREE, visits.click("a", false, 0));
        visits.opened(0);
        visits.closed(50);
        assertEquals(Result.FREE, visits.click("a", true, 60));
        assertEquals(Result.WARN, visits.click("a", true, 261));
    }

    @Test
    void closingAnotherMenuDoesNotExtendTheGrace() {
        visits.click("a", false, 0); // blocked chest: no menu opened
        visits.opened(150);
        visits.closed(190);
        assertEquals(Result.WARN, visits.click("a", true, 201));
    }

    @Test
    void witnessesDoNotSeeBehindTheirBack() {
        // Yaw 0 looks to +z, 90 to -x.
        assertTrue(Crimes.Sight.faces(0, 0, 5));
        assertTrue(Crimes.Sight.faces(90, -5, 0));
        assertTrue(Crimes.Sight.faces(0, 5, 2));
        assertFalse(Crimes.Sight.faces(0, 5, 0));
        assertFalse(Crimes.Sight.faces(0, 0, -5));
        assertFalse(Crimes.Sight.faces(450, 5, 0));
    }
}
