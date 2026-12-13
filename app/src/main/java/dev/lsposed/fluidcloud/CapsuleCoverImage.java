package dev.lsposed.fluidcloud;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.SystemClock;
import java.io.InputStream;
import java.util.function.Consumer;

/** Loads the user-uploaded cover from the settings app, off the UI thread, once per revision. */
final class CapsuleCoverImage {
    private static final String AUTHORITY = dev.howard.colorosenhance.BuildConfig.PUBLIC_APPLICATION_ID + ".cover";
    /** A failed read is retried, so a provider that starts late cannot hide the cover for good. */
    private static final long RETRY_MS = 4000;
    private static final int MAX_ATTEMPTS = 5;
    private final Context context;
    private final Handler main;
    private final Runnable changed;
    private final Consumer<String> log;
    private Bitmap cover;
    private int applied = -1, pending = -1, attempts;
    private boolean loading;
    private volatile String reported;
    private final Runnable retry = this::retryLoad;

    /**
     * @param context any context that can resolve the settings provider. Plugin view contexts
     *                often have no attached {@code Application}, so callers must not pass
     *                {@code getApplicationContext()} blindly.
     * @param changed invoked on the main thread whenever {@link #cover()} may have changed.
     */
    CapsuleCoverImage(Context context, Handler main, Runnable changed, Consumer<String> log) {
        this.context = context;
        this.main = main;
        this.changed = changed;
        this.log = log;
    }

    Bitmap cover() {
        return cover == null || cover.isRecycled() ? null : cover;
    }

    /** 0 removes the uploaded cover and falls back to the playing album artwork. */
    void update(int next) {
        if (next != pending) {
            pending = next;
            attempts = 0;
        }
        if (next <= 0) {
            main.removeCallbacks(retry);
            boolean had = cover != null;
            applied = 0;
            cover = null;
            if (had) changed.run();
            return;
        }
        if (loading || next == applied) return;
        start(next);
    }

    private void retryLoad() {
        if (!loading && pending > 0 && pending != applied) start(pending);
    }

    private void start(int requested) {
        loading = true;
        new Thread(() -> {
            Bitmap loaded = read();
            main.post(() -> {
                loading = false;
                if (pending != requested) {
                    if (pending > 0) start(pending);
                    else {
                        cover = null;
                        applied = 0;
                        changed.run();
                    }
                    return;
                }
                if (loaded == null) {
                    // Keep the previous picture (if any) and try again shortly; a provider that
                    // is still starting must not turn into a permanently empty slot.
                    if (++attempts < MAX_ATTEMPTS) main.postDelayed(retry, RETRY_MS);
                    return;
                }
                cover = loaded;
                applied = requested;
                attempts = 0;
                changed.run();
            });
        }, "ColorOS-CapsuleCover").start();
    }

    private Bitmap read() {
        Context source = context;
        if (source == null) return null;
        try {
            Uri uri = Uri.parse("content://" + AUTHORITY + "/cover");
            try (InputStream input = source.getContentResolver().openInputStream(uri)) {
                Bitmap decoded = input == null ? null : BitmapFactory.decodeStream(input);
                if (decoded == null) return null;
                Bitmap thumbnail = MediaWaveArtwork.thumbnail(decoded);
                if (thumbnail != decoded) decoded.recycle();
                return thumbnail;
            }
        } catch (Exception | LinkageError unavailable) {
            // A missing or unreadable cover leaves the album artwork in place.
            report(unavailable);
            return null;
        }
    }

    /** One line per distinct failure, so a denied provider is visible in the module log. */
    private void report(Throwable failure) {
        String reason = failure.getClass().getSimpleName()
                + (failure.getMessage() == null ? "" : ": " + failure.getMessage());
        if (reason.equals(reported)) return;
        reported = reason;
        log.accept("Uploaded capsule cover unavailable (" + reason + ")");
    }
}
