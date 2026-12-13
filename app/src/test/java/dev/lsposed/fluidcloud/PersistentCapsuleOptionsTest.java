package dev.lsposed.fluidcloud;

import org.junit.Test;
import java.util.Map;
import static org.junit.Assert.*;

public class PersistentCapsuleOptionsTest {
    @Test public void enablingPersistenceOverridesSavedSkipWithoutChangingIt() {
        var values = Map.of("enabled", true, "skip_empty_capsule", true, PersistentCapsuleOptions.ENABLED, true);
        var config = CloudConfig.from(values);
        assertTrue(config.extras().skipEmpty());
        assertFalse(config.skipEmptyCapsule());
        assertTrue(config.persistentCapsule().showsIn(false));
        assertFalse(config.persistentCapsule().showsIn(true));
        assertEquals(config.persistentCapsule(), config.forOrientation(true).withCapsuleOnTop(true).persistentCapsule());
        assertTrue(CloudConfig.from(Map.of("enabled", true, "skip_empty_capsule", true)).skipEmptyCapsule());
    }

    @Test public void widthUsesDensityAndFitsTheCameraAndAvailableSpace() {
        var options = PersistentCapsuleOptions.from(Map.of(PersistentCapsuleOptions.ENABLED, true,
                PersistentCapsuleOptions.LANDSCAPE, true, PersistentCapsuleOptions.WIDTH, 80));
        assertTrue(options.showsIn(true));
        assertEquals(160, options.widthPx(2f, 105, 350));
        assertEquals(190, options.widthPx(2f, 190, 350));
        assertEquals(135, options.widthPx(2f, 105, 135));
        assertEquals(86, PersistentCapsuleOptions.OFF.widthDp());
        assertEquals(240, PersistentCapsuleOptions.from(Map.of(PersistentCapsuleOptions.WIDTH, 400)).widthDp());
        assertFalse(CloudConfig.from(Map.of(PersistentCapsuleOptions.ENABLED, true))
                .persistentCapsule().showsIn(false));
        assertFalse(PersistentCapsuleOptions.OFF.wave());
        assertTrue(PersistentCapsuleOptions.from(Map.of(PersistentCapsuleOptions.ENABLED, true,
                PersistentCapsuleOptions.WAVE, true)).wave());
        assertTrue(CloudConfig.from(Map.of("enabled", true, PersistentCapsuleOptions.ENABLED, true,
                PersistentCapsuleOptions.WAVE, true)).persistentCapsule().wave());
        assertFalse(CloudConfig.from(Map.of("enabled", false, PersistentCapsuleOptions.ENABLED, true,
                PersistentCapsuleOptions.WAVE, true)).persistentCapsule().wave());
    }

    @Test public void waveSpreadAndOffsetAreClampedAndUseTheTunedDefaults() {
        var defaults = PersistentCapsuleOptions.from(Map.of(PersistentCapsuleOptions.ENABLED, true,
                PersistentCapsuleOptions.WAVE, true));
        assertEquals(73, defaults.waveWidthPercent());
        assertEquals(22, defaults.waveOffsetDp());
        assertEquals(0.73f, defaults.spread(), 0.0001f);
        var wide = PersistentCapsuleOptions.from(Map.of(PersistentCapsuleOptions.WAVE_WIDTH, 200,
                PersistentCapsuleOptions.WAVE_OFFSET, -40));
        assertEquals(200, wide.waveWidthPercent());
        assertEquals(2f, wide.spread(), 0f);
        assertEquals(-40, wide.waveOffsetDp());
        assertEquals(200, PersistentCapsuleOptions.from(Map.of(PersistentCapsuleOptions.WAVE_WIDTH, 900))
                .waveWidthPercent());
        assertEquals(40, PersistentCapsuleOptions.from(Map.of(PersistentCapsuleOptions.WAVE_WIDTH, 1))
                .waveWidthPercent());
        assertEquals(-40, PersistentCapsuleOptions.from(Map.of(PersistentCapsuleOptions.WAVE_OFFSET, -900))
                .waveOffsetDp());
        assertEquals(40, PersistentCapsuleOptions.from(Map.of(PersistentCapsuleOptions.WAVE_OFFSET, 900))
                .waveOffsetDp());
        var config = CloudConfig.from(Map.of("enabled", true, PersistentCapsuleOptions.ENABLED, true,
                PersistentCapsuleOptions.WAVE, true, PersistentCapsuleOptions.WAVE_WIDTH, 140,
                PersistentCapsuleOptions.WAVE_OFFSET, 12));
        assertEquals(140, config.persistentCapsule().waveWidthPercent());
        assertEquals(12, config.persistentCapsule().waveOffsetDp());
    }

    @Test public void uploadedCoverRevisionIsSharedWithTheModule() {
        assertEquals(0, PersistentCapsuleOptions.OFF.coverRevision());
        var uploaded = PersistentCapsuleOptions.from(Map.of(PersistentCapsuleOptions.ENABLED, true,
                PersistentCapsuleOptions.WAVE, true, PersistentCapsuleOptions.COVER, 1700000000));
        assertEquals(1700000000, uploaded.coverRevision());
        assertEquals(1700000000, CloudConfig.from(Map.of("enabled", true,
                PersistentCapsuleOptions.COVER, 1700000000)).persistentCapsule().coverRevision());
        assertEquals(0, PersistentCapsuleOptions.from(Map.of(PersistentCapsuleOptions.COVER, -5)).coverRevision());
    }

    @Test public void aClearedCoverIsSharedWithTheModuleAndKeepsTheUploadedRevision() {
        assertFalse(PersistentCapsuleOptions.OFF.coverCleared());
        assertFalse(PersistentCapsuleOptions.from(Map.of(PersistentCapsuleOptions.ENABLED, true,
                PersistentCapsuleOptions.WAVE, true)).coverCleared());
        var cleared = PersistentCapsuleOptions.from(Map.of(PersistentCapsuleOptions.ENABLED, true,
                PersistentCapsuleOptions.WAVE, true, PersistentCapsuleOptions.COVER, 1700000000,
                PersistentCapsuleOptions.COVER_CLEARED, true));
        assertTrue(cleared.coverCleared());
        assertEquals(1700000000, cleared.coverRevision());
        assertTrue(CloudConfig.from(Map.of("enabled", true, PersistentCapsuleOptions.ENABLED, true,
                PersistentCapsuleOptions.WAVE, true, PersistentCapsuleOptions.COVER_CLEARED, true))
                .persistentCapsule().coverCleared());
        assertFalse(CloudConfig.from(Map.of("enabled", false, PersistentCapsuleOptions.ENABLED, true,
                PersistentCapsuleOptions.WAVE, true, PersistentCapsuleOptions.COVER_CLEARED, true))
                .persistentCapsule().coverCleared());
    }

}
