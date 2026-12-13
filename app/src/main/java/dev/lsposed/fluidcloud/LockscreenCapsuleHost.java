package dev.lsposed.fluidcloud;

/**
 * Where the lockscreen pill is mounted. The reference route uses its own window; the
 * view-tree route stays available because some firmware refuses the elevated window.
 * Both are positioned from the screen centre so the caller only speaks in screen pixels.
 */
interface LockscreenCapsuleHost {
    /**
     * @param x      horizontal offset from the screen centre, in pixels
     * @param y      top edge of the pill, measured from the top of the screen
     * @param width  pill width in pixels
     * @param height pill height in pixels
     */
    void layout(int x, int y, int width, int height);

    /** Status-bar band height, used to centre the pill exactly like the native capsule. */
    int topInset();

    void remove();
}
