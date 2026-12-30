import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class DeathAnimationTest {
    private record Point(long x, long y) {}

    private Set<Point> pattern(DeathScene scene, double time) {
        Set<Point> points = new HashSet<>();
        int[] count = {0};
        DeathAnimation.particles(scene, time, (x, y, rgb) -> {
            assertTrue(Math.abs(x) <= 1.5 && Math.abs(y) <= 1.5, scene.name());
            assertTrue(rgb >= 0 && rgb <= 0xffffff);
            points.add(new Point(Math.round(x * 100), Math.round(y * 100)));
            count[0]++;
        });
        assertEquals(12, count[0], scene.name());
        return points;
    }

    @Test void eachCauseHasADistinctMovingTrailEvenWithOneConfiguredColor() {
        Map<List<Set<Point>>, DeathScene> known = new HashMap<>();
        for (DeathScene scene : DeathScene.values()) {
            var trail = List.of(0., .23, .4, .55, .73, .91, 1.).stream().map(t -> pattern(scene, t)).toList();
            assertTrue(new HashSet<>(trail).size() >= 3, scene.name());
            assertNull(known.put(trail, scene), scene.name());
        }
    }

    @Test void everySupportedDurationShowsExactImpactAndFinalPose() {
        for (int duration = 40; duration <= 120; duration++) {
            int hits = 0;
            double previous = -1;
            for (int tick = 0; tick < duration; tick += 2) {
                double t = DeathAnimation.time(tick, duration);
                assertTrue(t > previous && t <= 1);
                if (tick == 0) assertEquals(0, t);
                if (t == DeathAnimation.IMPACT) hits++;
                previous = t;
                for (DeathScene scene : DeathScene.values()) {
                    var frame = DeathAnimation.frame(scene, t);
                    assertTrue(Math.abs(frame.x()) < 1 && Math.abs(frame.height()) <= 1.1, scene.name());
                    assertTrue(Math.abs(frame.propX()) < 1.6 && Math.abs(frame.propY()) < 1, scene.name());
                    assertTrue(frame.scale() > 0 && frame.scale() <= 1, scene.name());
                    assertTrue(frame.propScale() > 0 && frame.propScale() < 2, scene.name());
                }
            }
            assertEquals(1, hits, "duration " + duration);
            assertEquals(1, previous);
        }
    }

    @Test void sameFamilyPreservesCauseAndOverrideChangesTheEntireMovement() {
        for (DeathScene scene : DeathScene.values()) {
            assertSame(scene, scene.choreography(null));
            assertSame(scene, scene.choreography("bad-motion"));
            assertSame(scene, scene.choreography(scene.motion.name()));
            for (var motion : DeathScene.Motion.values())
                assertSame(motion, scene.choreography(motion.name()).motion);
        }
        assertEquals(0, DeathScene.FALL.choreography(" burn ").victimHeight(0));
        assertEquals(-1.1, DeathScene.FIRE.choreography("void").victimHeight(1));
    }

    @Test void cancellingOneCauseOnlyRemovesItsOwnDelay() {
        var config = new YamlConfiguration();
        String lava = "death-screen.causes.lava";
        assertEquals(80, DeathScreen.miniatureTicks(config, true, lava));
        assertEquals(0, DeathScreen.miniatureTicks(config, false, lava));
        config.set(lava + ".miniature", false);
        assertEquals(0, DeathScreen.miniatureTicks(config, true, lava));
        String fall = "death-screen.causes.fall";
        config.set("death-screen.miniature.duration-ticks", 1);
        assertEquals(40, DeathScreen.miniatureTicks(config, true, fall));
        config.set("death-screen.miniature.duration-ticks", 999);
        assertEquals(120, DeathScreen.miniatureTicks(config, true, fall));
        config.set("death-screen.miniature.enabled", false);
        assertEquals(0, DeathScreen.miniatureTicks(config, true, fall));
        config.set("death-screen.miniature.enabled", true);
        config.set("death-screen.enabled", false);
        assertEquals(0, DeathScreen.miniatureTicks(config, true, fall));
    }
}
