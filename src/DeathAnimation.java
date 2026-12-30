import static java.lang.Math.*;

/** Camera-space choreography. All cues use the same impact time, independent of tick rate. */
final class DeathAnimation {
    static final double IMPACT = .55;
    private static final double TAU = 2 * PI;

    record Frame(double x, double height, double scale, double propX, double propY, double propScale) {}

    @FunctionalInterface
    interface Trail {
        void dot(double x, double y, int rgb);
    }

    // Actors update every two ticks. Sample contact and the final pose even for odd durations.
    static double time(int age, int duration) {
        if (duration < 8) return DeathScene.progress(age, duration);
        int last = (duration - 1) / 2 * 2;
        int hit = 2 * (int) round(duration * IMPACT / 2);
        if (age <= hit) return IMPACT * DeathScene.progress(age, hit);
        return IMPACT + (1 - IMPACT) * DeathScene.progress(age - hit, last - hit);
    }

    static Frame frame(DeathScene scene, double t) {
        double approach = min(1, t / IMPACT);
        double after = max(0, (t - IMPACT) / (1 - IMPACT));
        double arc = sin(PI * after);
        double x = .35, height = 0, scale = 1;
        double propX = .35, propY = -.875, propScale = 1;
        switch (scene) {
            case FALL, STALAGMITE -> {
                height = .9 * (1 - approach * approach);
                if (scene == DeathScene.STALAGMITE) propY += .2 * approach;
            }
            case FALLING_BLOCK, FALLING_STALACTITE -> {
                propY = .95 - 1.23 * approach * approach - .3 * after;
                scale -= .72 * after;
            }
            case SUFFOCATION -> {
                propY = -.2;
                propScale = .05 + 1.52 * approach;
                scale -= .9 * after;
            }
            case CRAMMING -> {
                propX = -.65;
                propY = -.2;
                x += .15 * SceneGeometry.attackProgress(t);
                scale -= .5 * after;
            }
            case WORLD_BORDER -> {
                propX = 1.55 - .8 * approach - .5 * after;
                propY = -.25;
                x -= .5 * after;
            }
            case FLY_INTO_WALL -> {
                x = -.4 + .9 * approach * approach - .52 * after;
                height = .33 * sin(PI * approach) - .22 * after;
                propX = .85;
                propY = -.25;
            }
            case VOID -> {
                height = -1.1 * t * t;
                scale -= .95 * t * t;
                propScale = 1 - .98 * approach;
            }
            case DROWNING -> {
                x += .09 * sin(TAU * t);
                height = -.55 * t;
            }
            case MELTING -> {
                height = -.35 * t;
                scale -= .96 * t * t;
                propScale -= .9 * t;
            }
            case LAVA -> {
                height = .13 * sin(PI * approach) - .42 * after;
                scale -= .86 * after;
                propScale += .4 * approach;
            }
            case CAMPFIRE, HOT_FLOOR -> {
                double jumps = scene == DeathScene.CAMPFIRE ? 2 : 4;
                height = .28 * abs(sin(PI * jumps * approach)) * (1 - .5 * approach);
                x += .12 * sin(TAU * approach);
            }
            case ENTITY_EXPLOSION, BLOCK_EXPLOSION, SONIC_BOOM -> {
                height = .35 * arc;
                x += .58 * after;
                if (scene != DeathScene.SONIC_BOOM)
                    propScale = t < IMPACT ? 1 + .25 * approach * abs(sin(20 * t)) : .01;
            }
            case MAGIC, DRAGON_BREATH -> {
                height = .43 * sin(PI * t);
                x += .15 * sin(TAU * t);
                scale -= .9 * after;
            }
            case FREEZE -> {
                x += .045 * sin(58 * t) * (1 - approach);
                propScale += .5 * approach;
            }
            case FIRE, FIRE_TICK, WITHER, DRYOUT -> {
                scale -= .93 * after;
                height = scene == DeathScene.FIRE_TICK ? .25 * after : 0;
            }
            case ENTITY_ATTACK, ENTITY_SWEEP_ATTACK, PROJECTILE -> {
                x += (scene == DeathScene.ENTITY_SWEEP_ATTACK ? .42 : .23) * min(1, after * 3);
                height = .15 * arc;
            }
            case CONTACT, SWEET_BERRY_BUSH, THORNS -> {
                propY += .26 * approach;
                height = .23 * arc;
            }
            case POISON, STARVATION -> {
                x += .08 * sin(3 * TAU * t) * (1 - after);
                scale -= .58 * after;
            }
            case LIGHTNING -> height = .14 * abs(sin(3 * PI * after)) * (1 - after);
            case KILL, SUICIDE, CUSTOM, UNKNOWN -> scale -= .98 * after;
        }
        return new Frame(x, height, scale, propX, propY, propScale);
    }

    /** Twelve samples per frame, relative to the victim or the travelling sonic wave. */
    static void particles(DeathScene scene, double t, Trail trail) {
        double approach = min(1, t / IMPACT);
        double after = max(0, (t - IMPACT) / (1 - IMPACT));
        double radius = .08 + .63 * after;
        for (int i = 0; i < 12; i++) {
            double u = i / 11.0;
            double a = TAU * i / 12;
            double side = i % 2 == 0 ? 1 : -1;
            double rise = (u + t * 1.6) % 1;
            double spin = a + TAU * t;
            switch (scene) {
                case FIRE -> trail.dot(.26 * sin(3 * spin) * (1 - rise), rise - .42,
                    rise < .5 ? 0xffcc39 : 0xff4c12);
                case FIRE_TICK -> trail.dot(.26 * cos(2 * spin), rise - .4, i % 3 == 0 ? 0xffdd75 : 0xe93513);
                case CAMPFIRE -> trail.dot(.13 * sin(9 * rise + t * 8) + side * .07, rise * 1.2 - .45,
                    rise < .36 ? 0xff9a29 : 0xb0a59b);
                case HOT_FLOOR -> trail.dot(u - .5, -.4 + .24 * abs(sin(3 * spin)), 0xff843c);
                case LAVA -> trail.dot(side * (.13 + .48 * rise), -.38 + 2.6 * rise * (1 - rise),
                    i % 3 == 0 ? 0xff6222 : 0xffce40);
                case DROWNING -> trail.dot(.31 * sin(2 * a + rise * 4), 1.28 * rise - .4,
                    i % 2 == 0 ? 0x48cafa : 0xd1faff);
                case MELTING -> trail.dot(.43 * cos(a) * t, -.45 * rise, 0x86e7ff);
                case FREEZE -> {
                    double branch = PI * (i / 2) / 3;
                    double ice = (.55 - .29 * approach + .42 * after) * (side > 0 ? 1 : .52);
                    trail.dot(ice * cos(branch), ice * sin(branch), side > 0 ? 0x71caff : 0xf1ffff);
                }
                case VOID -> {
                    double r = (.65 - .5 * t) * (1 - u * .7);
                    trail.dot(r * cos(2 * spin), .48 * r * sin(2 * spin), 0x9845ed);
                }
                case LIGHTNING -> trail.dot(i == 11 ? 0 : side * .12 * sin(47 * t + i),
                    1.18 * (1 - u) * approach, after > 0 ? 0xfff6ae : 0x8bf5ff);
                case SONIC_BOOM -> trail.dot((.16 + .55 * after) * cos(a), (.16 + .55 * after) * sin(a), 0x43fff4);
                case BLOCK_EXPLOSION -> trail.dot(radius * cos(a), radius * sin(a) - .22 * after * after,
                    side > 0 ? 0xff712e : 0xffde81);
                case ENTITY_EXPLOSION -> {
                    double r = after > 0 ? radius * (1 + .26 * side) : .52 - .46 * approach;
                    trail.dot(r * cos(spin), r * sin(spin), after > 0 ? 0xffd467 : 0x85eb56);
                }
                case FALL -> trail.dot(side * (.17 + (.3 + .35 * u) * after),
                    after > 0 ? -.4 + .21 * sin(a) : .65 * rise, 0xe3dacf);
                case STALAGMITE -> trail.dot(side * .32 * u, -.4 + (1 - u) * .65 * approach, 0xd68c62);
                case FALLING_STALACTITE -> trail.dot(side * .23 * u, .92 - .9 * approach + u * .45, 0xe4bf92);
                case FALLING_BLOCK -> trail.dot(side * (.3 + .25 * after), .85 - approach + .42 * u, 0xaeaeb7);
                case SUFFOCATION -> {
                    double r = .7 - .5 * approach;
                    double edge = r / max(abs(cos(a)), abs(sin(a)));
                    trail.dot(edge * cos(a), edge * sin(a), 0xa29788);
                }
                case CRAMMING -> trail.dot(side * (.62 - .45 * approach), u - .5, 0xe8b453);
                case WORLD_BORDER -> trail.dot(.42 + .07 * side, 1.15 * rise - .55, 0xf34452);
                case FLY_INTO_WALL -> trail.dot(-.85 * u, .14 * side - .38 * after * u, 0xc6e7ff);
                case ENTITY_ATTACK -> trail.dot(-.82 * (1 - approach) + .44 * (u - .5), .35 - .7 * u, 0xff6255);
                case ENTITY_SWEEP_ATTACK -> trail.dot(.72 * cos(PI * u + 2 * approach),
                    .35 * sin(PI * u + 2 * approach), 0xf4ffff);
                case PROJECTILE -> trail.dot((.52 - .46 * approach + .34 * after) * cos(a),
                    (.52 - .46 * approach + .34 * after) * sin(a), 0xffbb63);
                case CONTACT -> trail.dot(.42 * cos(a), -.38 + .35 * approach * abs(sin(2 * a)), 0x74c968);
                case SWEET_BERRY_BUSH -> trail.dot(.25 * cos(2 * spin), -.45 + u * approach,
                    i % 3 == 0 ? 0xff374a : 0x76be4b);
                case THORNS -> trail.dot(radius * cos(spin), radius * sin(spin) * (1 + side * .35), 0x96e273);
                case POISON -> trail.dot(.28 * sin(2 * a + 10 * t), u - .5, side > 0 ? 0x8eef42 : 0x51a632);
                case MAGIC -> trail.dot(.43 * cos(spin), .43 * sin(spin) * side, 0xc58cff);
                case WITHER -> trail.dot(.34 * sin(a + 4 * rise), .45 - rise, side > 0 ? 0x554663 : 0x928699);
                case DRAGON_BREATH -> trail.dot((.15 + rise * .42) * cos(spin), rise * .75 - .35, 0xe450fb);
                case STARVATION -> trail.dot(.33 * cos(a) * (1 - t), .25 - rise * .86, 0xd69a52);
                case DRYOUT -> trail.dot(.85 * rise - .36, .22 * sin(a) - .35 * rise, 0xf9d682);
                case KILL -> trail.dot(side * (u - .5) * approach, u - .5, 0xff3048);
                case SUICIDE -> trail.dot(.5 * cos(spin) * (1 - t), .5 * sin(spin) * (1 - t), 0xe76e89);
                case CUSTOM -> trail.dot(.5 * sin(spin), .32 * sin(2 * spin), 0xff94eb);
                case UNKNOWN -> trail.dot(.34 * cos(a), .34 * sin(a) + .5 * after, 0xe2e7ff);
            }
        }
    }

    private DeathAnimation() {}
}
