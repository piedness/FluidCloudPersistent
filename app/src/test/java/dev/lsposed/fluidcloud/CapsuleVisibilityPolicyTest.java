package dev.lsposed.fluidcloud;

import android.os.Looper;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, manifest = Config.NONE)
public class CapsuleVisibilityPolicyTest {
    private final List<String> events = new ArrayList<>();

    private CapsuleVisibilityPolicy policy() {
        return new CapsuleVisibilityPolicy((visible, dozing) -> events.add(visible + "/" + dozing));
    }

    private static void idle(long millis) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
    }

    @Test public void aCapsuleCreatedWhileUnlockedStaysHidden() {
        var policy = policy();
        policy.update(false, false);
        assertFalse(policy.shown());
        idle(CapsuleVisibilityPolicy.HIDE_DELAY_MS);
        assertTrue("a pill that was never shown must not emit a delayed hide", events.isEmpty());

        // The very first decision is immediate even when the AOD flag differs from the default.
        var aod = policy();
        aod.update(false, true);
        assertEquals(List.of("false/true"), events);
    }

    @Test public void leavingTheKeyguardWaitsForTheUnlockTransition() {
        var policy = policy();
        policy.update(true, false);
        assertEquals(List.of("true/false"), events);
        policy.update(false, false);
        idle(CapsuleVisibilityPolicy.HIDE_DELAY_MS - 1);
        assertTrue("the pill must outlive the transition", policy.shown());
        idle(1);
        assertFalse(policy.shown());
        assertEquals(List.of("true/false", "false/false"), events);
    }

    @Test public void aStateFlickerDuringTheDelayCancelsTheHide() {
        var policy = policy();
        policy.update(true, false);
        policy.update(false, false);
        idle(400);
        policy.update(true, false);
        idle(2000);
        assertTrue(policy.shown());
        // No hide/show cycle: the pill was never hidden, so only the first show was emitted.
        assertEquals(List.of("true/false"), events);
    }

    @Test public void aodDimsWithoutASecondShowAndWakesWithoutAFlash() {
        var policy = policy();
        policy.update(true, false);
        policy.update(true, true);
        assertEquals(List.of("true/false", "true/true"), events);
        policy.update(true, false);
        assertEquals(List.of("true/false", "true/true", "true/false"), events);
        policy.update(false, false);
        idle(CapsuleVisibilityPolicy.HIDE_DELAY_MS);
        assertFalse(policy.shown());
    }

    @Test public void switchingTheFeatureOffHidesAtOnce() {
        var policy = policy();
        policy.update(true, true);
        policy.hideNow();
        assertFalse(policy.shown());
        assertEquals(List.of("true/true", "false/true"), events);
    }

    @Test public void replayRestoresTheDecisionAfterReattaching() {
        var policy = policy();
        policy.update(true, false);
        policy.cancel();
        events.clear();
        policy.replay();
        assertEquals(List.of("true/false"), events);
    }
}
