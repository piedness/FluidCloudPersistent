package dev.lsposed.fluidcloud;

import android.os.Handler;
import android.os.Looper;

/**
 * Turns the raw lockscreen facts into one show/hide decision, with no animation.
 *
 * <p>A state that wants the pill shows it at once. Leaving those states only schedules a
 * hide {@link #HIDE_DELAY_MS} later, and any return cancels it. That single rule covers two
 * problems the previous version had: the pill stays on screen for the whole unlock
 * transition instead of vanishing on the first state change, and the frequent
 * {@code KEYGUARD -> SHADE_LOCKED -> KEYGUARD} flips ColorOS emits while unlocking can no
 * longer produce a hide/show cycle (which used to look like a replaying entry animation).
 *
 * <p>All decisions and callbacks run on the main thread; callers may post from anywhere.
 */
final class CapsuleVisibilityPolicy {
    interface Sink {
        /** @param dozing the pill belongs to AOD and must be dimmed. */
        void visibility(boolean visible, boolean dozing);
    }

    /** Long enough to cover the unlock transition, short enough not to linger over the launcher. */
    static final long HIDE_DELAY_MS = 700L;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Sink sink;
    private final Runnable hide = () -> commit(false);

    private boolean visible;
    private boolean decided;
    private boolean dozing;
    private boolean appliedDozing;

    CapsuleVisibilityPolicy(Sink sink) { this.sink = sink; }

    boolean shown() { return visible; }

    boolean dozing() { return dozing; }

    /** Re-applies the current decision, e.g. after the pill has just been attached. */
    void replay() {
        if (decided) sink.visibility(visible, dozing);
    }

    void update(boolean wantVisible, boolean dozing) {
        runOnMain(() -> {
            this.dozing = dozing;
            if (wantVisible) {
                main.removeCallbacks(hide);
                commit(true);
            } else if (!decided) {
                // The first decision is immediate: a capsule created while unlocked must not
                // appear for the length of the hide delay.
                commit(false);
            } else if (visible && !main.hasCallbacks(hide)) {
                main.postDelayed(hide, HIDE_DELAY_MS);
            }
        });
    }

    /** The feature was switched off: hide at once instead of waiting out the unlock delay. */
    void hideNow() {
        runOnMain(() -> {
            main.removeCallbacks(hide);
            commit(false);
        });
    }

    /** Detaches without changing the decision; a later replay restores it. */
    void cancel() {
        runOnMain(() -> main.removeCallbacks(hide));
    }

    private void commit(boolean next) {
        decided = true;
        if (visible == next && appliedDozing == dozing) return;
        visible = next;
        appliedDozing = dozing;
        sink.visibility(next, dozing);
    }

    private void runOnMain(Runnable action) {
        if (Looper.myLooper() == main.getLooper()) action.run();
        else main.post(action);
    }
}
