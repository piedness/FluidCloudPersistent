package dev.lsposed.fluidcloud;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.FrameLayout;

/**
 * The lockscreen capsule face: the persistent capsule (rounded cover and bar waveform)
 * published inside a self-drawn pill. The pill carries no native chrome here because the
 * lockscreen tree has no capsule container of its own.
 *
 * <p>Nothing on this view animates. Visibility and dimming are instantaneous, so a state
 * flip can never look like a replaying entry animation.
 */
final class LockscreenCapsuleView extends FrameLayout {
    private final HookEntry module;
    private final PersistentCapsuleView content;
    private PersistentCapsuleOptions options = PersistentCapsuleOptions.OFF;
    private int widthPx, heightPx;
    private boolean shown, dim;

    LockscreenCapsuleView(Context context, HookEntry module, CapsuleCoverImage cover) {
        super(context);
        this.module = module;
        content = new PersistentCapsuleView(context, module, null, cover);
        content.lightBars(true);
        addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        setVisibility(GONE);
    }

    void face(PersistentCapsuleOptions next) {
        options = next;
        content.configure(next);
    }

    void invalidateContent() {
        content.invalidate();
    }

    void resize(int width, int height) {
        if (width == widthPx && height == heightPx) return;
        widthPx = width;
        heightPx = height;
        refreshChrome();
        content.requestLayout();
    }

    /** Rebuilt on size or corner-style changes. */
    void refreshChrome() {
        setBackground(chrome());
    }

    private Drawable chrome() {
        float density = getResources().getDisplayMetrics().density;
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(0xFF000000);
        CloudCorners.Style style = module.config.corners().capsule();
        float radius = style.enabled() ? style.requested(density) : Math.min(widthPx, heightPx) / 2f;
        CapsuleChromeDrawable chrome = new CapsuleChromeDrawable(fill, radius, style.enabled() && style.continuous());
        // A white hairline keeps the black pill defined over a dark wallpaper.
        chrome.setStroke(Math.max(1, Math.round(density)), 0x33FFFFFF);
        return chrome;
    }

    /** Shown and hidden without a transition; the lockscreen must not animate its own capsule. */
    void setShownNow(boolean show) {
        if (show == shown) return;
        shown = show;
        setVisibility(show ? VISIBLE : GONE);
    }

    /**
     * AOD: the pill stays, at reduced opacity and with a still waveform. Motion at 30 fps on
     * an OLED panel spends power and burns the shape in, which is the opposite of what AOD
     * wants; the last bar heights simply stay on screen.
     */
    void setDim(boolean value) {
        if (dim == value) return;
        dim = value;
        setAlpha(dim ? LockscreenCapsule.AOD_ALPHA : 1f);
        content.frozen(dim);
    }
}
