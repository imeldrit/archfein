package com.eldrit.archfein.gui;

/** Frame-rate independent easing for hover glows, page slides and scrolling. */
public final class Anim {
    private Anim() {
    }

    /** Seconds since the last call for this owner; clamp avoids jumps after a stall. */
    public static final class Clock {
        private long last = System.nanoTime();

        public float tick() {
            long now = System.nanoTime();
            float dt = (now - last) / 1_000_000_000f;
            last = now;
            return Math.clamp(dt, 0f, 0.1f);
        }
    }

    /** Moves {@code current} toward {@code target}, covering most of the gap in about 1/speed seconds. */
    public static float approach(float current, float target, float speed, float dt) {
        float k = 1f - (float) Math.exp(-speed * dt);
        float next = current + (target - current) * k;
        return Math.abs(target - next) < 0.001f ? target : next;
    }

    public static float easeOutCubic(float t) {
        t = Math.clamp(t, 0f, 1f);
        float u = 1 - t;
        return 1 - u * u * u;
    }

    public static float easeOutBack(float t) {
        t = Math.clamp(t, 0f, 1f);
        float c1 = 1.4f;
        float c3 = c1 + 1;
        float u = t - 1;
        return 1 + c3 * u * u * u + c1 * u * u;
    }
}
