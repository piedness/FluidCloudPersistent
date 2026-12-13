package dev.lsposed.fluidcloud;

/**
 * Visibility facts for the lockscreen capsule. The reference route keys on the status-bar
 * state plus the dozing flag; the fallback route reduces the keyguard callback to the same
 * states. Pure logic so the rule stays testable off-device.
 *
 * <p>The keyguard, the bouncer (still {@code KEYGUARD} on ColorOS) and the locked shade all
 * keep the pill. Dozing is the AOD: the pill stays, dimmed, because the screen is already
 * showing the clock there. Only the unlocked states hide it, and the caller delays that
 * hide so the pill outlives the unlock transition.
 */
final class LockscreenCapsuleState {
    /** StatusBarState.SHADE — unlocked, shade collapsed or expanded. */
    static final int STATE_SHADE = 0;
    /** StatusBarState.KEYGUARD — lockscreen and its bouncer. */
    static final int STATE_KEYGUARD = 1;
    /** StatusBarState.SHADE_LOCKED — the shade pulled down over the lockscreen. */
    static final int STATE_SHADE_LOCKED = 2;
    /** No state callback has arrived yet. */
    static final int UNKNOWN = -1;

    /** Written from state callbacks, read from the main thread when visibility is applied. */
    private volatile int statusBarState = UNKNOWN;
    private volatile boolean dozing;

    void statusBarState(int state) { statusBarState = state; }

    /** The fallback route folds the keyguard callback into the same state slot. */
    void keyguardShowing(boolean showing) { statusBarState = showing ? STATE_KEYGUARD : STATE_SHADE; }

    void dozing(boolean value) { dozing = value; }

    boolean dozing() { return dozing; }

    /** Before the first callback the public keyguard API seeds the state, once. */
    void initializeFromKeyguard(boolean locked) {
        if (statusBarState == UNKNOWN) statusBarState = locked ? STATE_KEYGUARD : STATE_SHADE;
    }

    /**
     * AOD, lockscreen, bouncer and the locked shade all want the pill. Dozing decides on its
     * own: during AOD the status-bar state can still be settling after a screen-off.
     */
    boolean wantsVisible(boolean enabled, boolean showOnAod) {
        if (!enabled) return false;
        if (dozing) return showOnAod;
        return statusBarState == STATE_KEYGUARD || statusBarState == STATE_SHADE_LOCKED;
    }
}
