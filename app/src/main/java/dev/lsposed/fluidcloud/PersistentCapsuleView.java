package dev.lsposed.fluidcloud;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/**
 * The persistent capsule face: a rounded cover slot and a bar waveform, published in the native
 * status-bar slot.
 *
 * <p>Geometry is delegated to {@link Metrics} when the view lives inside the native capsule
 * container. Without metrics it sizes from its layout params.
 */
final class PersistentCapsuleView extends View {
    interface Metrics {
        int blankWidth();
        int desiredHeight();
        int hostHeight();
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint coverPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Runnable tick = this::frame;
    private final HookEntry module;
    private final NativeCapsuleAppearance appearance;
    private final CapsuleCoverImage customCover;

    private Metrics metrics;
    private PersistentCapsuleOptions options = PersistentCapsuleOptions.OFF;
    private CapsuleWave.Row row;
    private float[] shown = new float[0];
    private Bitmap cover, shaderSource;
    private BitmapShader coverShader;
    private float shaderSide;
    private int planSpread = -1, planWidth = -1, planHeight = -1;
    private float planOffset = Float.NaN;
    private int tint = Color.WHITE;
    private long tintCheckedAt = Long.MIN_VALUE;
    private long elapsed, lastFrame;
    private boolean wave, frozen, styleResolved, scheduled, lightBars;

    private MediaWaveStyle style;

    PersistentCapsuleView(Context context, HookEntry module, NativeCapsuleAppearance appearance,
                          CapsuleCoverImage customCover) {
        super(context);
        this.module = module;
        this.appearance = appearance;
        this.customCover = customCover;
        setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void metrics(Metrics value) { metrics = value; }

    /** A black host pill needs light bars in either theme. */
    void lightBars(boolean light) {
        if (lightBars == light) return;
        lightBars = light;
        tintCheckedAt = Long.MIN_VALUE;
        invalidate();
    }

    /**
     * Keeps the last frame on screen but stops the 30 fps loop. The lockscreen pill uses this
     * on AOD, where a moving waveform would spend power and burn the shape in.
     */
    void frozen(boolean value) {
        if (frozen == value) return;
        frozen = value;
        syncAnimation();
        invalidate();
    }

    void configure(PersistentCapsuleOptions next) {
        boolean show = next.wave();
        if (wave != show) {
            wave = show;
            styleResolved = false;
            elapsed = 0;
            lastFrame = 0;
        }
        options = next;
        // A cleared cover never reaches the capsule, so the uploaded picture is not even read.
        if (customCover != null) customCover.update(next.coverCleared() ? 0 : next.coverRevision());
        row = null;
        syncAnimation();
        invalidate();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        Metrics source = metrics;
        if (source == null) {
            super.onMeasure(widthSpec, heightSpec);
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        int available = getResources().getDisplayMetrics().widthPixels;
        int width = module.config.persistentCapsule().widthPx(density, source.blankWidth(), available);
        int nativeHeight = source.desiredHeight();
        int height = module.config.capsuleSize().heightPx(nativeHeight, density, Math.max(nativeHeight, source.hostHeight()));
        setMeasuredDimension(resolveSize(width, widthSpec), resolveSize(height, heightSpec));
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        row = null;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!wave) return;
        CapsuleWave.Row current = row();
        if (current == null) return;
        cover = coverBitmap();
        refreshTint();
        drawCover(canvas, current);
        drawBars(canvas, current);
    }

    private void drawCover(Canvas canvas, CapsuleWave.Row current) {
        if (!current.hasCover()) return;
        float radius = CapsuleWave.coverRadius(current.coverSide());
        float right = current.coverLeft() + current.coverSide();
        float bottom = current.coverTop() + current.coverSide();
        Bitmap source = cover;
        if (source == null || source.isRecycled()) {
            coverPaint.setShader(null);
            coverPaint.setColorFilter(null);
            coverPaint.setColor(CapsuleWave.coverPlaceholder(tint));
            canvas.drawRoundRect(current.coverLeft(), current.coverTop(), right, bottom,
                    radius, radius, coverPaint);
            drawCoverEdge(canvas, current.coverLeft(), current.coverTop(), right, bottom, radius);
            return;
        }
        if (coverShader == null || shaderSource != source || shaderSide != current.coverSide()) {
            coverShader = new BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            coverShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            var matrix = new Matrix();
            matrix.setScale(current.coverSide() / source.getWidth(), current.coverSide() / source.getHeight());
            matrix.postTranslate(current.coverLeft(), current.coverTop());
            coverShader.setLocalMatrix(matrix);
            shaderSource = source;
            shaderSide = current.coverSide();
        }
        coverPaint.setShader(coverShader);
        coverPaint.setAlpha(255);
        coverPaint.setColorFilter(null);
        canvas.drawRoundRect(current.coverLeft(), current.coverTop(), right, bottom,
                radius, radius, coverPaint);
    }

    /** A hairline drawn inside the slot, so an empty block keeps a defined edge. */
    private void drawCoverEdge(Canvas canvas, float left, float top, float right, float bottom, float radius) {
        float width = Math.max(1f, getResources().getDisplayMetrics().density);
        float inset = width / 2f;
        edgePaint.setStyle(Paint.Style.STROKE);
        edgePaint.setStrokeWidth(width);
        edgePaint.setColor(CapsuleWave.coverPlaceholderEdge(tint));
        canvas.drawRoundRect(left + inset, top + inset, right - inset, bottom - inset,
                Math.max(0f, radius - inset), Math.max(0f, radius - inset), edgePaint);
    }

    private void drawBars(Canvas canvas, CapsuleWave.Row current) {
        paint.setShader(null);
        paint.setColorFilter(null);
        paint.setColor(tint);
        CapsuleWave.Plan bars = current.bars();
        float centerY = getHeight() / 2f;
        for (int i = 0; i < bars.count(); i++) {
            var bar = bars.bars().get(i);
            float level = i < shown.length ? shown[i] : 0f;
            float barHeight = bar.min() + (bar.max() - bar.min()) * Math.min(1f, Math.max(0f, level));
            float barWidth = bar.width();
            float left = current.barsCenter() + bar.center() - barWidth / 2f;
            float top = centerY - barHeight / 2f;
            paint.setAlpha(bar.opacity());
            canvas.drawRoundRect(left, top, left + barWidth, top + barHeight,
                    Math.min(barWidth, barHeight) / 2f, Math.min(barWidth, barHeight) / 2f, paint);
        }
    }

    private CapsuleWave.Row row() {
        int width = getWidth(), height = getHeight();
        float density = getResources().getDisplayMetrics().density;
        int spread = options.waveWidthPercent();
        float offset = options.waveOffsetDp() * density;
        if (row != null && width == planWidth && height == planHeight
                && spread == planSpread && offset == planOffset) return row;
        row = CapsuleWave.row(nativeStyle(), width, height, density, true, spread, offset);
        planWidth = width;
        planHeight = height;
        planSpread = spread;
        planOffset = offset;
        if (row != null && shown.length != row.bars().count()) {
            shown = new float[row.bars().count()];
            for (int i = 0; i < shown.length; i++) shown[i] = CapsuleWave.idle(i, shown.length, 0);
        }
        return row;
    }

    private Bitmap coverBitmap() {
        if (options.coverCleared()) return null;
        Bitmap uploaded = customCover == null ? null : customCover.cover();
        if (uploaded != null) return uploaded;
        MediaWaveFeature waves = module == null ? null : module.mediaWaves;
        Bitmap current = waves == null ? null : waves.cover();
        return current == null || current.isRecycled() ? null : current;
    }

    /** Reads the OEM voice-print canvas, exactly like the media capsule does. */
    private MediaWaveStyle nativeStyle() {
        if (styleResolved) return style;
        styleResolved = true;
        try {
            int id = getResources().getIdentifier("voice_print_dark", "raw", "com.oplus.systemui.plugins");
            if (id != 0) try (var input = getResources().openRawResource(id)) {
                byte[] bytes = input.readNBytes(262145);
                if (bytes.length <= 262144)
                    style = MediaWaveStyle.from(new JSONObject(new String(bytes, StandardCharsets.UTF_8)));
            }
        } catch (Exception | LinkageError ignored) {
            // An OEM asset mismatch only costs the exact proportions.
        }
        return style;
    }

    private void refreshTint() {
        long now = SystemClock.uptimeMillis();
        if (tintCheckedAt != Long.MIN_VALUE && now - tintCheckedAt < 1000) return;
        tintCheckedAt = now;
        tint = resolveTint();
    }

    private int resolveTint() {
        if (lightBars) return Color.WHITE;
        int contrast = 0, pill = 0;
        for (View view = this; view != null; ) {
            // The native slot finds the contrast colour the capsule uses for its own icons.
            if (appearance != null) {
                int color = appearance.contrast(view);
                if (Color.alpha(color) >= 100) { contrast = color; break; }
            }
            if (!(view.getParent() instanceof View parent)) break;
            view = parent;
        }
        if (contrast != 0) return contrast;
        boolean night = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        return night ? Color.WHITE : 0xFF141414;
    }

    private void syncAnimation() {
        boolean run = wave && !frozen && isAttachedToWindow() && isShown();
        if (run) {
            if (scheduled) return;
            scheduled = true;
            lastFrame = 0;
            postDelayed(tick, CapsuleWave.FRAME_MS);
        } else if (scheduled) {
            scheduled = false;
            removeCallbacks(tick);
        }
    }

    private void frame() {
        scheduled = false;
        if (!wave || frozen || !isAttachedToWindow() || !isShown()) return;
        long now = SystemClock.uptimeMillis();
        if (lastFrame != 0) elapsed += Math.min(120, now - lastFrame);
        lastFrame = now;
        step();
        invalidate();
        scheduled = true;
        postDelayed(tick, CapsuleWave.FRAME_MS);
    }

    private void step() {
        CapsuleWave.Row current = row();
        if (current == null || shown.length != current.bars().count()) return;
        MediaWaveFeature waves = module == null ? null : module.mediaWaves;
        boolean live = waves != null && module.config.realtimeMediaWave() && waves.resumeOem();
        int sources = live ? waves.appearance().count() : 0;
        for (int i = 0; i < shown.length; i++) {
            float target;
            if (sources > 0) {
                int index = Math.min(sources - 1, (int) ((long) i * sources / shown.length));
                target = Math.clamp(waves.level(index), 0f, 1f);
            } else {
                target = CapsuleWave.idle(i, shown.length, elapsed);
            }
            shown[i] = CapsuleWave.approach(shown[i], target);
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        syncAnimation();
    }

    @Override protected void onDetachedFromWindow() {
        scheduled = false;
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        syncAnimation();
    }

    @Override protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        syncAnimation();
    }
}
