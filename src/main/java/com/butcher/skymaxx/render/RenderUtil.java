package com.butcher.skymaxx.render;

/** Small colour and easing helpers shared by the overlay classes. */
public final class RenderUtil {

    private RenderUtil() {
    }

    public static int argb(int a, int r, int g, int b) {
        return (clamp255(a) << 24) | (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(b);
    }

    /** Scales the alpha channel, leaving RGB alone. */
    public static int withAlpha(int argb, float mul) {
        int a = (int) (((argb >>> 24) & 0xFF) * mul);
        return (clamp255(a) << 24) | (argb & 0x00FFFFFF);
    }

    /** Multiplies RGB, leaving alpha alone. The cheap directional lighting on the masks. */
    public static int shade(int argb, float mul) {
        int a = (argb >>> 24) & 0xFF;
        return argb(a,
                (int) (((argb >> 16) & 0xFF) * mul),
                (int) (((argb >> 8) & 0xFF) * mul),
                (int) ((argb & 0xFF) * mul));
    }

    public static int lerpColor(int a, int b, float t) {
        t = clamp01(t);
        return argb(
                (int) (((a >>> 24) & 0xFF) + (((b >>> 24) & 0xFF) - ((a >>> 24) & 0xFF)) * t),
                (int) (((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * t),
                (int) (((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * t),
                (int) ((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t));
    }

    private static int clamp255(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    public static float easeOutCubic(float t) {
        float u = 1.0F - clamp01(t);
        return 1.0F - u * u * u;
    }

    public static float easeInOutCubic(float t) {
        t = clamp01(t);
        return t < 0.5F ? 4.0F * t * t * t : 1.0F - (float) Math.pow(-2.0F * t + 2.0F, 3) / 2.0F;
    }

    public static float easeInCubic(float t) {
        t = clamp01(t);
        return t * t * t;
    }

    public static float clamp01(float v) {
        return v < 0.0F ? 0.0F : (v > 1.0F ? 1.0F : v);
    }

    public static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
