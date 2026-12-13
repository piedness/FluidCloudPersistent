package dev.lsposed.fluidcloud;

import java.util.Map;

/** Appearance of the empty slot in the native capsule carousel. */
public record PersistentCapsuleOptions(boolean enabled, int widthDp, boolean landscape, boolean wave,
                                       int waveWidthPercent, int waveOffsetDp, int coverRevision,
                                       boolean coverCleared) {
    public static final String ENABLED = "persistent_empty_capsule";
    public static final String WIDTH = "persistent_capsule_width_dp";
    public static final String LANDSCAPE = "persistent_capsule_landscape";
    public static final String WAVE = "persistent_capsule_wave";
    public static final String WAVE_WIDTH = "persistent_capsule_wave_width";
    public static final String WAVE_OFFSET = "persistent_capsule_wave_offset";
    /** Bumped by the settings app whenever the user-uploaded cover changes; 0 means none. */
    public static final String COVER = "persistent_capsule_cover";
    /**
     * Set by the settings app when the user clears the cover. The slot then stays an empty
     * bordered rounded block, whatever cover would otherwise be shown.
     */
    public static final String COVER_CLEARED = "persistent_capsule_cover_cleared";
    public static final int MIN_WIDTH = 48;
    public static final int MAX_WIDTH = 240;
    public static final int DEFAULT_WIDTH = 86;
    public static final int MIN_WAVE_WIDTH = 40;
    public static final int MAX_WAVE_WIDTH = 200;
    public static final int DEFAULT_WAVE_WIDTH = 73;
    public static final int MIN_WAVE_OFFSET = -40;
    public static final int MAX_WAVE_OFFSET = 40;
    public static final int DEFAULT_WAVE_OFFSET = 22;
    static final PersistentCapsuleOptions OFF = new PersistentCapsuleOptions(false, DEFAULT_WIDTH, false, false,
            DEFAULT_WAVE_WIDTH, DEFAULT_WAVE_OFFSET, 0, false);

    public PersistentCapsuleOptions {
        widthDp = Math.clamp(widthDp, MIN_WIDTH, MAX_WIDTH);
        waveWidthPercent = Math.clamp(waveWidthPercent, MIN_WAVE_WIDTH, MAX_WAVE_WIDTH);
        waveOffsetDp = Math.clamp(waveOffsetDp, MIN_WAVE_OFFSET, MAX_WAVE_OFFSET);
        coverRevision = Math.max(0, coverRevision);
    }

    static PersistentCapsuleOptions from(Map<String, ?> values) {
        return new PersistentCapsuleOptions(Boolean.TRUE.equals(values.get(ENABLED)),
                values.get(WIDTH) instanceof Integer width ? width : DEFAULT_WIDTH,
                Boolean.TRUE.equals(values.get(LANDSCAPE)),
                Boolean.TRUE.equals(values.get(WAVE)),
                values.get(WAVE_WIDTH) instanceof Integer spread ? spread : DEFAULT_WAVE_WIDTH,
                values.get(WAVE_OFFSET) instanceof Integer offset ? offset : DEFAULT_WAVE_OFFSET,
                values.get(COVER) instanceof Integer cover ? cover : 0,
                Boolean.TRUE.equals(values.get(COVER_CLEARED)));
    }

    /** Only used while the music face is on; clamping keeps a stale value harmless. */
    float spread() { return waveWidthPercent / 100f; }

    boolean showsIn(boolean isLandscape) {
        return enabled && (!isLandscape || landscape);
    }

    int widthPx(float density, int cameraWidth, int availableWidth) {
        return Math.min(availableWidth, Math.max(cameraWidth, Math.round(widthDp * density)));
    }
}
