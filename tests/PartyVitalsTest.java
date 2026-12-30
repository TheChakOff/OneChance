import org.junit.jupiter.api.Test;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;

class PartyVitalsTest {
    @Test void updateLeavesExistingPartiesIndependent() {
        var defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(
            getClass().getResourceAsStream("/config.yml"), StandardCharsets.UTF_8));
        for (String key : new String[]{"health", "hunger", "inventory"}) {
            assertTrue(defaults.isBoolean("shared." + key));
            assertFalse(defaults.getBoolean("shared." + key));
        }
        assertTrue(defaults.getBoolean("shared.knockback"));
    }

    @Test void actualHitsStackWithoutRecursivelyDamagingOtherPlayers() {
        var changes = new PartyVitals.Changes();
        changes.health(20, 17.5);
        changes.health(20, 16);
        changes.health(20, 20);
        assertEquals(13.5, changes.result(20, 20));
        var next = new PartyVitals.Changes();
        next.health(13.5, 13.5);
        next.health(13.5, 13.5);
        assertEquals(13.5, next.result(13.5, 20));
        assertEquals(0, changes.result(6, 20));
    }

    @Test void simultaneousRegenerationDoesNotMultiplyAndRespectsCap() {
        var changes = new PartyVitals.Changes();
        changes.health(12, 13);
        changes.health(12, 13);
        assertEquals(13, changes.result(12, 20));
        assertEquals(10, changes.result(12, 10));
    }

    @Test void sharedFoodCombinesActivityButSpendsTheSameThresholdOnlyOnce() {
        var before = new PartyVitals.Food(18, 2, 4.25f);
        var changes = new PartyVitals.Changes();
        changes.hunger(before, new PartyVitals.Food(18, 1, .5f));
        changes.hunger(before, new PartyVitals.Food(18, 1, .75f));
        assertEquals(new PartyVitals.Food(18, 1, 1), changes.result(before));
        before = new PartyVitals.Food(18, 0, 4.25f);
        changes = new PartyVitals.Changes();
        changes.hunger(before, new PartyVitals.Food(17, 0, .25f));
        changes.hunger(before, new PartyVitals.Food(17, 0, .25f));
        assertEquals(new PartyVitals.Food(17, 0, .25f), changes.result(before));
    }

    @Test void eatingRestoresThePoolWithinVanillaBounds() {
        var before = new PartyVitals.Food(15, 2, 1);
        var changes = new PartyVitals.Changes();
        changes.hunger(before, new PartyVitals.Food(20, 16, 1));
        changes.hunger(before, new PartyVitals.Food(19, 10, 1));
        assertEquals(new PartyVitals.Food(20, 20, 1), changes.result(before));
    }
}
