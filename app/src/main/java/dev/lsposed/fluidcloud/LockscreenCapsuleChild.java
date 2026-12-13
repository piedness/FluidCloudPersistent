package dev.lsposed.fluidcloud;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;

/**
 * Fallback route: the pill as a child of the lockscreen window root, before
 * {@code scrim_in_front} so the screen-off gradient still covers it.
 *
 * <p>Used when the firmware refuses every elevated window type. The pill is then exposed to
 * the lockscreen's own transitions again, but the visibility policy still keeps it from
 * blinking; only the position follows the root.
 */
final class LockscreenCapsuleChild implements LockscreenCapsuleHost {
    private final FrameLayout root;
    private final View pill;
    private final View.OnApplyWindowInsetsListener insets;
    private int insetTop;

    static LockscreenCapsuleChild attach(FrameLayout root, View pill) {
        LockscreenCapsuleChild host = new LockscreenCapsuleChild(root, pill);
        if (pill.getParent() instanceof ViewGroup parent) parent.removeView(pill);
        root.addView(pill, insertIndex(root), host.params());
        pill.setOnApplyWindowInsetsListener(host.insets);
        pill.post(pill::requestApplyInsets);
        return host;
    }

    private LockscreenCapsuleChild(FrameLayout root, View pill) {
        this.root = root;
        this.pill = pill;
        insetTop = statusBarHeight(root.getContext());
        // The listener lives on the pill, never on the root: the root keeps SystemUI's own insets.
        insets = (view, values) -> {
            int bar = values.getInsets(WindowInsets.Type.statusBars()).top;
            if (bar > 0) insetTop = bar;
            return values;
        };
    }

    @Override public void layout(int x, int y, int width, int height) {
        if (!(pill.getLayoutParams() instanceof FrameLayout.LayoutParams params)) return;
        params.width = width;
        params.height = height;
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.topMargin = y;
        pill.setLayoutParams(params);
        pill.setTranslationX(x);
    }

    @Override public int topInset() { return insetTop; }

    @Override public void remove() {
        pill.setOnApplyWindowInsetsListener(null);
        try { root.removeView(pill); }
        catch (RuntimeException | LinkageError ignored) { }
    }

    private FrameLayout.LayoutParams params() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
    }

    /** Insert before the scrim when the window has one, so screen-off gradients cover the pill. */
    private static int insertIndex(ViewGroup root) {
        int id = root.getResources().getIdentifier("scrim_in_front", "id", "com.android.systemui");
        if (id != 0) for (int i = 0; i < root.getChildCount(); i++)
            if (root.getChildAt(i).getId() == id) return i;
        return -1;
    }

    private static int statusBarHeight(Context context) {
        int id = context.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? context.getResources().getDimensionPixelSize(id)
                : Math.round(24 * context.getResources().getDisplayMetrics().density);
    }
}
