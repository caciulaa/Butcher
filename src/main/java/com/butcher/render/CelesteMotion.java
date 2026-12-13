package com.butcher.render;

import java.util.ArrayList;
import java.util.List;

/**
 * Motion for the Celeste Dye's fight: paths through keys that keep their speed through every key (Catmull-Rom on the
 * clock, so nothing stops and starts at a key unless told to), true parabolic leaps, dead stops for a hit, and the
 * curves an animator reaches for. Pure functions of time - the preview and the game draw the same frame at the same
 * millisecond, and a frame can be asked for out of order.
 */
final class CelesteMotion {
    private CelesteMotion() {}

    /** A key's flags. HOLD: stay put until the next key (a hit's dead stop). STOP: arrive and leave at rest. ARC: a leap. */
    static final int HOLD = 1, STOP = 2, ARC = 4;

    /**
     * A path: keys {t, x, y, z, flags, height}. Between keys it runs Catmull-Rom on the clock - each key's speed is the
     * average of the speed into it and out of it, so a path through several keys flows. A HOLD key's segment stays put,
     * and the speed into and out of a hold is the segment's own (it arrives at full speed and stops dead). An ARC
     * segment is a leap: straight across the ground, a parabola up and down, {@code height} above the line between.
     */
    static final class Track {
        final float[][] k;

        Track(List<float[]> keys) {
            k = keys.toArray(new float[0][]);
        }

        int seg(float t) {
            if (t <= k[0][0]) return -1;
            int lo = 0, hi = k.length - 1;
            if (t >= k[hi][0]) return hi;
            while (hi - lo > 1) {
                int mid = (lo + hi) >>> 1;
                if (k[mid][0] <= t) lo = mid;
                else hi = mid;
            }
            return lo;
        }

        boolean flag(int i, int f) {
            return i >= 0 && i < k.length && ((int) k[i][4] & f) != 0;
        }

        /** The speed at key i (units a ms): zero at a STOP; the next segment's own after a hold, the last's before one. */
        float tangent(int i, int axis) {
            if (flag(i, STOP)) return 0f;
            int n = k.length;
            boolean holdIn = i > 0 && flag(i - 1, HOLD), holdOut = flag(i, HOLD);
            boolean arcIn = i > 0 && flag(i - 1, ARC), arcOut = flag(i, ARC);
            if ((holdIn || arcIn || i == 0) && i + 1 < n && !holdOut) return slope(i, i + 1, axis);
            if ((holdOut || arcOut || i == n - 1) && i > 0 && !holdIn) return slope(i - 1, i, axis);
            if (i == 0 || i == n - 1 || holdIn || holdOut) return 0f;
            return (k[i + 1][axis] - k[i - 1][axis]) / Math.max(1f, k[i + 1][0] - k[i - 1][0]);
        }

        float slope(int a, int b, int axis) {
            return (k[b][axis] - k[a][axis]) / Math.max(1f, k[b][0] - k[a][0]);
        }

        float[] at(float t) {
            float[] out = new float[3];
            eval(t, out, null);
            return out;
        }

        /** Units a millisecond. */
        float[] vel(float t) {
            float[] v = new float[3];
            eval(t, null, v);
            return v;
        }

        void eval(float t, float[] pos, float[] vel) {
            int i = seg(t);
            if (i < 0 || i >= k.length - 1) {
                float[] e = i < 0 ? k[0] : k[k.length - 1];
                if (pos != null) {
                    pos[0] = e[1];
                    pos[1] = e[2];
                    pos[2] = e[3];
                }
                if (vel != null) vel[0] = vel[1] = vel[2] = 0f;
                return;
            }
            float[] a = k[i], b = k[i + 1];
            float dt = Math.max(1f, b[0] - a[0]);
            float u = (t - a[0]) / dt;
            if (flag(i, HOLD)) {
                if (pos != null) {
                    pos[0] = a[1];
                    pos[1] = a[2];
                    pos[2] = a[3];
                }
                if (vel != null) vel[0] = vel[1] = vel[2] = 0f;
                return;
            }
            if (flag(i, ARC)) {
                float hgt = a.length > 5 ? a[5] : 0f;
                for (int ax = 0; ax < 3; ax++) {
                    float p = a[ax + 1] + (b[ax + 1] - a[ax + 1]) * u;
                    float v = (b[ax + 1] - a[ax + 1]) / dt;
                    if (ax == 1) {
                        p += 4f * hgt * u * (1f - u);
                        v += 4f * hgt * (1f - 2f * u) / dt;
                    }
                    if (pos != null) pos[ax] = p;
                    if (vel != null) vel[ax] = v;
                }
                return;
            }
            float u2 = u * u, u3 = u2 * u;
            float h00 = 2 * u3 - 3 * u2 + 1, h10 = u3 - 2 * u2 + u, h01 = -2 * u3 + 3 * u2, h11 = u3 - u2;
            float d00 = 6 * u2 - 6 * u, d10 = 3 * u2 - 4 * u + 1, d01 = -6 * u2 + 6 * u, d11 = 3 * u2 - 2 * u;
            for (int ax = 0; ax < 3; ax++) {
                float p0 = a[ax + 1], p1 = b[ax + 1], m0 = tangent(i, ax + 1) * dt, m1 = tangent(i + 1, ax + 1) * dt;
                if (pos != null) pos[ax] = h00 * p0 + h10 * m0 + h01 * p1 + h11 * m1;
                if (vel != null) vel[ax] = (d00 * p0 + d10 * m0 + d01 * p1 + d11 * m1) / dt;
            }
        }

        float start() {
            return k[0][0];
        }

        float end() {
            return k[k.length - 1][0];
        }

        /** How far it has gone along the ground from {@code from} to {@code t} (for the feet: no sliding). */
        float ground(float from, float t) {
            if (t <= from) return 0f;
            int n = Math.max(4, Math.min(60, (int) ((t - from) / 12f)));
            float sum = 0f, dt = (t - from) / n;
            float[] v = new float[3];
            for (int j = 0; j < n; j++) {
                eval(from + (j + 0.5f) * dt, null, v);
                sum += (float) Math.sqrt(v[0] * v[0] + v[2] * v[2]) * dt;
            }
            return sum;
        }
    }

    /** Builds a Track key by key. Times are the fight's world clock (ms after the reveal). */
    static final class Path {
        final List<float[]> keys = new ArrayList<>();

        float[] last() {
            return keys.get(keys.size() - 1);
        }

        float lastT() {
            return last()[0];
        }

        /** A key the path flows through. */
        Path to(float t, float x, float y, float z) {
            keys.add(new float[]{t, x, y, z, 0f, 0f});
            return this;
        }

        Path to(float t, float[] p) {
            return to(t, p[0], p[1], p[2]);
        }

        /** A key it arrives at, and leaves, at rest. */
        Path stop(float t, float x, float y, float z) {
            keys.add(new float[]{t, x, y, z, STOP, 0f});
            return this;
        }

        Path stop(float t, float[] p) {
            return stop(t, p[0], p[1], p[2]);
        }

        /** Stays where it is until {@code t} - a hit's dead stop, arrived at and left at full speed. */
        Path hold(float t) {
            float[] l = last();
            l[4] = (int) l[4] | HOLD;
            keys.add(new float[]{t, l[1], l[2], l[3], 0f, 0f});
            return this;
        }

        /** Arrives at full speed (a landing, a crash), stays until {@code t}, and leaves from rest. */
        Path settle(float t) {
            hold(t);
            last()[4] = STOP;
            return this;
        }

        /** Waits at rest until {@code t}. */
        Path rest(float t) {
            float[] l = last();
            l[4] = (int) l[4] | STOP | HOLD;
            keys.add(new float[]{t, l[1], l[2], l[3], STOP, 0f});
            return this;
        }

        /** A leap from where it is to (x, y, z) by {@code t}, {@code height} over the straight line at its top. */
        Path arc(float t, float x, float y, float z, float height) {
            float[] l = last();
            l[4] = (int) l[4] | ARC;
            l[5] = height;
            keys.add(new float[]{t, x, y, z, 0f, 0f});
            return this;
        }

        Path arc(float t, float[] p, float height) {
            return arc(t, p[0], p[1], p[2], height);
        }

        /** Keys sampled off a curve from {@code t0} to {@code t1}, every {@code step} ms. */
        Path curve(float t0, float t1, float step, java.util.function.Function<Float, float[]> f) {
            int n = Math.max(2, Math.round((t1 - t0) / step));
            for (int i = 0; i <= n; i++) {
                float t = t0 + (t1 - t0) * i / n;
                if (!keys.isEmpty() && t <= lastT()) continue;
                to(t, f.apply(t));
            }
            return this;
        }

        Track build() {
            return new Track(keys);
        }
    }

    // ================================================================== curves

    static float clamp01(float v) {
        return v < 0f ? 0f : Math.min(1f, v);
    }

    static float smooth(float u) {
        u = clamp01(u);
        return u * u * (3f - 2f * u);
    }

    static float smoother(float u) {
        u = clamp01(u);
        return u * u * u * (u * (u * 6f - 15f) + 10f);
    }

    static float expoOut(float u) {
        u = clamp01(u);
        return u >= 1f ? 1f : 1f - (float) Math.pow(2, -10 * u);
    }

    static float expoIn(float u) {
        u = clamp01(u);
        return u <= 0f ? 0f : (float) Math.pow(2, 10 * (u - 1));
    }

    static float cubicOut(float u) {
        u = 1f - clamp01(u);
        return 1f - u * u * u;
    }

    static float cubicIn(float u) {
        u = clamp01(u);
        return u * u * u;
    }

    /** Past 1 and back: a thing arriving with weight. */
    static float backOut(float u, float s) {
        u = clamp01(u) - 1f;
        return u * u * ((s + 1f) * u + s) + 1f;
    }

    /** A spring let go: past the mark and back, dying away. */
    static float elasticOut(float u, float wobbles, float decay) {
        u = clamp01(u);
        if (u <= 0f || u >= 1f) return u;
        return 1f - (float) (Math.exp(-decay * u) * Math.cos(wobbles * Math.PI * u));
    }

    /**
     * A flip's turn: quick off the mark, a hang at the top (the moment it is upside down), quick again to land - the
     * anime flip, not a wheel turning at one speed.
     */
    static float hang(float u) {
        u = clamp01(u);
        float x = 2f * u - 1f;
        float sq = 0.5f + 0.5f * Math.signum(x) * (float) Math.pow(Math.abs(x), 0.42);
        return 0.55f * sq + 0.45f * smoother(u);
    }

    /** 0 outside, rising to 1 over {@code in}, holding, falling to 0 over {@code out} before {@code t1}. */
    static float window(float t, float t0, float t1, float in, float out) {
        if (t <= t0 || t >= t1) return 0f;
        return Math.min(smooth((t - t0) / Math.max(1f, in)), smooth((t1 - t) / Math.max(1f, out)));
    }

    /** How far through [from, to] {@code t} is, 0..1. */
    static float span(float t, float from, float to) {
        return clamp01((t - from) / Math.max(1e-3f, to - from));
    }

    static float lerp(float a, float b, float k) {
        return a + (b - a) * k;
    }

    static float[] lerp3(float[] a, float[] b, float k) {
        return new float[]{lerp(a[0], b[0], k), lerp(a[1], b[1], k), lerp(a[2], b[2], k)};
    }

    /** The shortest turn from angle a to b, radians. */
    static float angleTo(float a, float b) {
        float d = (float) ((b - a) % (2 * Math.PI));
        if (d > Math.PI) d -= (float) (2 * Math.PI);
        if (d < -Math.PI) d += (float) (2 * Math.PI);
        return d;
    }

    static float lerpAngle(float a, float b, float k) {
        return a + angleTo(a, b) * k;
    }

    // ================================================================== noise

    private static float hash(int i, long seed) {
        long h = i * 0x9E3779B97F4A7C15L ^ seed * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 29;
        return ((h >>> 40) & 0xFFFFFF) / (float) 0xFFFFFF * 2f - 1f;
    }

    /** Smooth noise, -1..1: a camera's handheld drift, a flame's flicker - never the beat of a sine. */
    static float noise(float x, long seed) {
        int i = (int) Math.floor(x);
        float f = x - i;
        float a = hash(i, seed), b = hash(i + 1, seed);
        float s = f * f * (3f - 2f * f);
        return a + (b - a) * s;
    }

    /** Two octaves of it. */
    static float fbm(float x, long seed) {
        return 0.65f * noise(x, seed) + 0.35f * noise(x * 2.3f + 17.1f, seed + 7);
    }
}
