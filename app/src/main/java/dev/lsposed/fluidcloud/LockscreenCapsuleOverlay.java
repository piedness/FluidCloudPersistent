package dev.lsposed.fluidcloud;

import android.content.Context;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;

/**
 * The pill's own SystemUI window.
 *
 * <p>The previous version added the pill to the lockscreen view tree, so every fade, alpha
 * change and translation the lockscreen applied to its own views also moved the pill; on
 * ColorOS 17 the lockscreen transition flips states often enough that the pill appeared to
 * replay an entry animation. A sibling window is not part of that tree, so only
 * {@link CapsuleVisibilityPolicy} can show or hide it.
 *
 * <p>The window is never touchable: the pill is display-only, and a lockscreen gesture must
 * keep reaching the view underneath.
 */
final class LockscreenCapsuleOverlay implements LockscreenCapsuleHost {
    private static final String TITLE = "ColorOSEnhance-LockCapsule";

    private final WindowManager manager;
    private final WindowManager.LayoutParams params;
    private final View pill;
    private final int fallbackInset;

    static LockscreenCapsuleOverlay attach(ViewGroup root, View pill, int type)
            throws ReflectiveOperationException {
        return new LockscreenCapsuleOverlay(root, pill, type);
    }

    private LockscreenCapsuleOverlay(ViewGroup root, View pill, int type)
            throws ReflectiveOperationException {
        Context context = root.getContext().createWindowContext(root.getDisplay(), type, null);
        WindowManager windows = context.getSystemService(WindowManager.class);
        if (windows == null) throw new IllegalStateException("No window manager for the lock capsule");
        manager = windows;
        this.pill = pill;
        fallbackInset = statusBarHeight(context);
        params = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Math.max(1, fallbackInset), type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.setTitle(TITLE);
        params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        // The pill must not resize the status bar or consume insets of its own.
        params.setFitInsetsTypes(0);
        if (pill.getParent() instanceof ViewGroup parent) parent.removeView(pill);
        manager.addView(pill, params);
    }

    @Override public void layout(int x, int y, int width, int height) {
        int safeWidth = Math.max(1, width);
        int safeHeight = Math.max(1, height);
        if (params.x == x && params.y == y && params.width == safeWidth && params.height == safeHeight) return;
        params.x = x;
        params.y = y;
        params.width = safeWidth;
        params.height = safeHeight;
        try { manager.updateViewLayout(pill, params); }
        catch (RuntimeException | LinkageError ignored) { }
    }

    /**
     * Read from the window metrics instead of the pill's own insets: the window fits no
     * insets, so it would always report zero and the pill would sit at the very top edge.
     */
    @Override public int topInset() {
        try {
            WindowMetrics metrics = manager.getCurrentWindowMetrics();
            WindowInsets insets = metrics.getWindowInsets();
            int bar = insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top;
            return bar > 0 ? bar : fallbackInset;
        } catch (RuntimeException | LinkageError unavailable) {
            return fallbackInset;
        }
    }

    @Override public void remove() {
        try { manager.removeViewImmediate(pill); }
        catch (RuntimeException | LinkageError ignored) { }
    }

    private static int statusBarHeight(Context context) {
        int id = context.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? context.getResources().getDimensionPixelSize(id)
                : Math.round(24 * context.getResources().getDisplayMetrics().density);
    }
}
