package dev.lsposed.fluidcloud;

import java.util.ArrayList;
import java.util.List;

/**
 * The music capsule face for the persistent empty capsule.
 *
 * <p>Geometry comes from the OEM voice-print Lottie canvas, so the bars keep the native
 * proportions of the playing-music capsule. When that asset is unavailable the same
 * proportions are used directly. The idle motion is generated here; real audio levels are
 * supplied by {@link MediaWaveFeature} while a player is running.
 */
final class CapsuleWave {
    static final int FRAME_MS = 33;
    private static final float CANVAS = 72f;
    /** Fallback bar geometry, in voice-print canvas units. */
    private static final float BAR_WIDTH = 6f, BAR_GAP = 4f, BAR_SHORT = 6f, BAR_TALL = 43f;
    private static final int OPACITY = 204;
    private static final float MIN_LEVEL = .12f, MAX_LEVEL = .82f;

    record Bar(float center, float width, float min, float max, int opacity) { }

    record Plan(List<Bar> bars) {
        int count() { return bars.size(); }
        /** Total horizontal footprint of the cluster, including both outer half bars. */
        float width() {
            return bars.isEmpty() ? 0f : bars.getLast().center() - bars.getFirst().center() + bars.getFirst().width();
        }
    }

    /** One row of the media template: the cover slot on the left, the wave on the right. */
    record Row(Plan bars, float barsCenter, float coverLeft, float coverTop, float coverSide) {
        boolean hasCover() { return coverSide > 0; }
    }

    private CapsuleWave() { }

    /** Bars are centred inside the given content box; heights never exceed it. */
    static Plan plan(MediaWaveStyle style, float width, float height, float density) {
        return plan(style, width, height, density, 1f);
    }

    /**
     * @param spread horizontal scale of the cluster: bar widths and gaps grow or shrink together.
     *               A cluster that no longer fits is fitted back into the box.
     */
    static Plan plan(MediaWaveStyle style, float width, float height, float density, float spread) {
        if (!(width > 0) || !(height > 0) || !Float.isFinite(width) || !Float.isFinite(height)) return null;
        if (!(spread > 0) || !Float.isFinite(spread)) spread = 1f;
        List<MediaWaveStyle.Bar> source = style == null ? null : style.bars();
        if (source != null && source.isEmpty()) source = null;
        int count = source == null ? MediaWaveLevels.COUNT : source.size();
        float scale = height / (style == null ? CANVAS : style.height());
        float barWidth = source == null ? BAR_WIDTH * scale : source.get(0).width() * scale;
        float gap = gap(source, count, scale, barWidth);
        float[] min = new float[count], max = new float[count];
        int[] opacity = new int[count];
        for (int i = 0; i < count; i++) {
            if (source == null) {
                min[i] = BAR_SHORT * scale;
                max[i] = BAR_TALL * scale;
                opacity[i] = OPACITY;
            } else {
                var bar = source.get(i);
                min[i] = bar.min() * scale;
                max[i] = bar.max() * scale;
                opacity[i] = (bar.color() >>> 24) & 0xff;
            }
        }
        barWidth *= spread;
        gap *= spread;
        float margin = Math.max(1f, density);
        float available = Math.max(1f, width - 2 * margin);
        float total = count * barWidth + (count - 1) * gap;
        if (total > available) {
            float fit = available / total;
            barWidth = Math.max(1f, barWidth * fit);
            gap *= fit;
        }
        float highest = maxOf(max);
        float shrink = highest > height ? height / highest : 1f;
        for (int i = 0; i < count; i++) {
            max[i] *= shrink;
            min[i] = Math.min(min[i] * shrink, max[i]);
        }
        float step = barWidth + Math.max(0f, gap);
        var bars = new ArrayList<Bar>(count);
        float first = -(count - 1) * step / 2f;
        for (int i = 0; i < count; i++) bars.add(new Bar(first + i * step, barWidth, min[i], max[i], opacity[i]));
        return new Plan(List.copyOf(bars));
    }

    private static float gap(List<MediaWaveStyle.Bar> source, int count, float scale, float barWidth) {
        if (source == null) return BAR_GAP * scale;
        if (count < 2) return Math.max(1f, barWidth * .5f);
        float spacing = (source.get(count - 1).x() - source.get(0).x()) * scale / (count - 1);
        float gap = spacing - barWidth;
        // A canvas that overlaps its own bars keeps the native look at half a bar.
        return gap > 0 ? gap : Math.max(1f, barWidth * .5f);
    }

    private static float maxOf(float[] values) {
        float highest = 0;
        for (float value : values) highest = Math.max(highest, value);
        return highest;
    }

    /**
     * Places the cover slot and the bars inside the capsule content box. Without a cover the
     * bars stay centred, which is the shape of the blank persistent capsule.
     */
    static Row row(MediaWaveStyle style, float width, float height, float density, boolean cover) {
        return row(style, width, height, density, cover, 100, 0f);
    }

    /**
     * @param widthPercent horizontal size of the wave cluster, 100 % is the stock spread.
     * @param offset       pixels to shift the cluster; it stays inside the pill and never
     *                     overlaps the cover slot.
     */
    static Row row(MediaWaveStyle style, float width, float height, float density, boolean cover,
                   int widthPercent, float offset) {
        if (!(width > 0) || !(height > 0) || !Float.isFinite(width) || !Float.isFinite(height)) return null;
        // The pill's rounded ends would clip content drawn right against them.
        float inset = Math.min(height * .25f, width * .12f);
        float left = inset, right = width - inset;
        float side = 0f, gap = 0f;
        if (cover) {
            side = Math.min(height * .70f, (right - left) * .45f);
            gap = Math.max(density, width * .05f);
            left += side + gap;
        }
        float region = Math.max(1f, right - left);
        Plan plan = plan(style, region, height, density, Math.clamp(widthPercent, 10, 400) / 100f);
        if (plan == null) return null;
        float cluster = plan.width();
        float center = (left + right) / 2f + (Float.isFinite(offset) ? offset : 0f);
        if (cluster < region) center = Math.clamp(center, left + cluster / 2f, right - cluster / 2f);
        else center = (left + right) / 2f;
        float coverLeft = cover ? inset : 0f, coverTop = cover ? (height - side) / 2f : 0f;
        return new Row(plan, center, coverLeft, coverTop, side);
    }

    static float coverRadius(float side) { return side * .30f; }

    /**
     * The empty cover slot: the capsule's own contrast colour at a low opacity, so the block
     * reads as a quiet placeholder on both the light and the dark pill.
     */
    static int coverPlaceholder(int tint) { return tinted(tint, 18, 12); }

    /**
     * The hairline around the empty slot. The same colour one step stronger, which keeps the
     * edge light grey on a dark pill and grey on a light one without leaving the capsule palette.
     */
    static int coverPlaceholderEdge(int tint) { return tinted(tint, 42, 28); }

    private static int tinted(int tint, int percent, int floor) {
        int alpha = (tint >>> 24) & 0xff;
        if (alpha == 0) alpha = 255;
        return (Math.max(floor, alpha * percent / 100) << 24) | (tint & 0x00ffffff);
    }

    /**
     * Deterministic idle motion: neighbouring bars drift out of phase and the whole group
     * breathes, so the capsule reads as a paused player instead of a loading spinner.
     */
    static float idle(int index, int count, long timeMs) {
        if (count <= 0) return 0f;
        double seconds = timeMs / 1000d;
        double phase = index * 2.399963229728653d;
        double fast = Math.sin(seconds * (1.05d + .09d * (index % 4)) + phase);
        double slow = Math.sin(seconds * .53d + phase * 1.7d);
        double breath = .74d + .26d * Math.sin(seconds * .31d + phase * .3d);
        double value = (.55d + .27d * fast + .18d * slow) * breath;
        return (float) Math.clamp(value, MIN_LEVEL, MAX_LEVEL);
    }

    /** Linear blend used by the view so audio handoffs never jump. */
    static float approach(float shown, float target) {
        return shown + (target - shown) * .32f;
    }
}
