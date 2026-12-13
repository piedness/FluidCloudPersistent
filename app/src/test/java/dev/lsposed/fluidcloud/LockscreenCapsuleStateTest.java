package dev.lsposed.fluidcloud;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, manifest = Config.NONE)
public class LockscreenCapsuleStateTest {
    @Test public void capsuleStaysThroughTheKeyguardBouncerAndLockedShade() {
        var state = new LockscreenCapsuleState();
        state.initializeFromKeyguard(true);
        assertTrue(state.wantsVisible(true, true));
        state.statusBarState(LockscreenCapsuleState.STATE_SHADE_LOCKED);
        assertTrue(state.wantsVisible(true, true));
        // The bouncer never leaves KEYGUARD.
        state.statusBarState(LockscreenCapsuleState.STATE_KEYGUARD);
        assertTrue(state.wantsVisible(true, true));
        state.statusBarState(LockscreenCapsuleState.STATE_SHADE);
        assertFalse(state.wantsVisible(true, true));
        assertFalse(state.wantsVisible(false, true));
    }

    @Test public void aodKeepsTheCapsuleUnlessTheOptionIsOff() {
        var state = new LockscreenCapsuleState();
        state.statusBarState(LockscreenCapsuleState.STATE_KEYGUARD);
        state.dozing(true);
        assertTrue(state.wantsVisible(true, true));
        assertTrue(state.dozing());
        assertFalse(state.wantsVisible(true, false));
        state.dozing(false);
        assertTrue(state.wantsVisible(true, false));
    }

    @Test public void keyguardApiSeedsOnlyUntilTheFirstStateCallback() {
        var stale = new LockscreenCapsuleState();
        stale.statusBarState(LockscreenCapsuleState.STATE_SHADE);
        stale.initializeFromKeyguard(true);
        assertFalse(stale.wantsVisible(true, true));
        var fresh = new LockscreenCapsuleState();
        fresh.initializeFromKeyguard(false);
        fresh.statusBarState(LockscreenCapsuleState.STATE_KEYGUARD);
        assertTrue(fresh.wantsVisible(true, true));
    }

    @Test public void fallbackKeyguardCallbackDrivesTheSameRule() {
        var state = new LockscreenCapsuleState();
        state.keyguardShowing(true);
        assertTrue(state.wantsVisible(true, true));
        state.dozing(true);
        assertTrue(state.wantsVisible(true, true));
        state.dozing(false);
        state.keyguardShowing(false);
        assertFalse(state.wantsVisible(true, true));
    }
}
