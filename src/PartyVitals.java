/** Fold actual post-armour changes once, without dealing synthetic damage to teammates. */
final class PartyVitals {
    record Food(int level, float saturation, float exhaustion) {
        Food {
            level = Math.clamp(level, 0, 20);
            saturation = Math.clamp(saturation, 0, level);
            exhaustion = Math.clamp(exhaustion, 0, 40);
        }
    }

    static final class Changes {
        private double damage, healing;
        private int food, lostFood;
        private float saturation, exhaustion, lostSaturation, spent;

        void health(double before, double now) {
            damage += Math.max(0, before - now);
            // Simultaneous natural regeneration must not multiply with the party size.
            healing = Math.max(healing, now - before);
        }

        double result(double before, double max) {
            return Math.clamp(before + healing - damage, 0, max);
        }

        void hunger(Food before, Food now) {
            // Vanilla processes the same 4-point exhaustion threshold on every client.
            // Charge that shared threshold once, while accumulating new activity independently.
            food += Math.max(0, now.level - before.level);
            lostFood = Math.max(lostFood, before.level - now.level);
            saturation += Math.max(0, now.saturation - before.saturation);
            lostSaturation = Math.max(lostSaturation, before.saturation - now.saturation);
            float delta = now.exhaustion - before.exhaustion;
            if (before.exhaustion > 4 && delta < 0) {
                spent = 4;
                delta += 4;
            }
            exhaustion += delta;
        }

        Food result(Food before) {
            return new Food(before.level + food - lostFood, before.saturation + saturation - lostSaturation,
                before.exhaustion + exhaustion - spent);
        }
    }
}
